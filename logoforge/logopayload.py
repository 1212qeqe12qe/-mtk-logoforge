"""logo1 / logo2 段内部格式。

    +0x00 u32 count        图片数量
    +0x04 u32 total        整个 payload 长度（等于外层 dsize）
    +0x08 u32 data_offset  = 12 + (count-1)*4
    +0x0C u32 offsets[]    第 1..count-1 张图在 payload 内的绝对偏移
    数据区                 每张图是一段独立的 zlib 流，按顺序排列
第 0 张图从 data_offset 开始；第 i 张图的结束位置是第 i+1 个偏移（最后一张到 total）。
"""

from __future__ import annotations

import struct
import zlib
from dataclasses import dataclass
from typing import Dict, List, Optional, Tuple

from .imaging import dims_for_raw


class PayloadError(ValueError):
    pass


@dataclass
class ImageEntry:
    index: int
    start: int
    end: int
    stream: bytes

    @property
    def size(self) -> int:
        return self.end - self.start


class LogoPayload:
    def __init__(self, count: int, total: int, data_offset: int,
                 offsets: List[int], streams: List[bytes], raw: bytes,
                 screen_size: Optional[Tuple[int, int]] = None):
        self.count = count
        self.total = total
        self.data_offset = data_offset
        self.offsets = offsets
        self.streams = streams
        self.raw = raw
        self.screen_size = screen_size

    @classmethod
    def parse(cls, payload: bytes,
              screen_size: Optional[Tuple[int, int]] = None) -> "LogoPayload":
        if len(payload) < 12:
            raise PayloadError("payload 太短")
        count, total, data_offset = struct.unpack_from("<III", payload, 0)
        if count <= 0 or count > 4096:
            raise PayloadError(f"图片数量异常: {count}")
        if total != len(payload):
            raise PayloadError(f"内部 total={total} 与 dsize={len(payload)} 不一致")
        expect_off = 12 + (count - 1) * 4
        if data_offset != expect_off:
            raise PayloadError(f"data_offset={data_offset:#x}，预期 {expect_off:#x}")
        offsets = list(struct.unpack_from(f"<{count - 1}I", payload, 12)) if count > 1 else []
        starts = [data_offset] + offsets
        ends = offsets + [total]
        for i, (s, e) in enumerate(zip(starts, ends)):
            if s < data_offset or e > total or e <= s:
                raise PayloadError(f"第 {i} 张图区间非法: {s:#x}-{e:#x}")
        streams = [payload[s:e] for s, e in zip(starts, ends)]
        return cls(count, total, data_offset, offsets, streams, payload, screen_size)

    def entries(self) -> List[ImageEntry]:
        starts = [self.data_offset] + self.offsets
        ends = self.offsets + [self.total]
        return [ImageEntry(i, s, e, self.streams[i]) for i, (s, e) in enumerate(zip(starts, ends))]

    def decode(self, index: int) -> Tuple[bytes, Tuple[int, int]]:
        if not 0 <= index < self.count:
            raise IndexError(index)
        try:
            raw = zlib.decompress(self.streams[index])
        except zlib.error as exc:
            raise PayloadError(f"第 {index} 张图解压失败: {exc}") from exc
        return raw, dims_for_raw(len(raw), self.screen_size)

    def rebuild(self, replacements: Dict[int, bytes]) -> bytes:
        """替换若干张图，重算内部偏移，尾部补 0 到原 total。"""
        streams = list(self.streams)
        for idx, data in replacements.items():
            if not 0 <= idx < self.count:
                raise PayloadError(f"图片索引越界: {idx}")
            streams[idx] = data
        offsets: List[int] = []
        pos = self.data_offset
        for i in range(self.count - 1):
            pos += len(streams[i])
            offsets.append(pos)
        body = b"".join(streams)
        if pos + len(streams[-1]) > self.total:
            raise PayloadError(
                f"重建后内容 {pos + len(streams[-1])} 字节，超过段预算 {self.total} 字节"
            )
        header = struct.pack("<III", self.count, self.total, self.data_offset)
        if offsets:
            header += struct.pack(f"<{len(offsets)}I", *offsets)
        out = header + body
        out += b"\x00" * (self.total - len(out))
        assert len(out) == self.total
        return out

    def rebuild_resized(self, replacements: Dict[int, bytes], new_total: int) -> bytes:
        """替换若干张图，重算内部偏移，并把 total 改为 new_total（用于扩容）。"""
        streams = list(self.streams)
        for idx, data in replacements.items():
            if not 0 <= idx < self.count:
                raise PayloadError(f"图片索引越界: {idx}")
            streams[idx] = data
        offsets: List[int] = []
        pos = self.data_offset
        for i in range(self.count - 1):
            pos += len(streams[i])
            offsets.append(pos)
        body = b"".join(streams)
        content = self.data_offset + len(body)
        if content > new_total:
            raise PayloadError(f"重建后内容 {content} 字节，超过新总长 {new_total} 字节")
        header = struct.pack("<III", self.count, new_total, self.data_offset)
        if offsets:
            header += struct.pack(f"<{len(offsets)}I", *offsets)
        out = header + body
        out += b"\x00" * (new_total - len(out))
        assert len(out) == new_total
        return out

    def rebuild_inplace(self, index: int, data: bytes) -> bytes:
        """最严格模式：保持内部偏移表和其它图片字节完全不变。

        新流不足原 span 时在 span 尾部补 0；超过则抛错。
        """
        entries = self.entries()
        if not 0 <= index < self.count:
            raise PayloadError(f"图片索引越界: {index}")
        span = entries[index].size
        if len(data) > span:
            raise PayloadError(f"第 {index} 张图压缩后 {len(data)} 字节，超过原 span {span} 字节")
        streams = list(self.streams)
        streams[index] = data + b"\x00" * (span - len(data))
        out = self.raw[:self.data_offset] + b"".join(streams)
        assert len(out) == self.total
        return out

    def budget_for(self, index: int) -> int:
        """在保持段总长不变的前提下，第 index 张图可用的最大压缩后长度。"""
        others = sum(len(s) for i, s in enumerate(self.streams) if i != index)
        return self.total - self.data_offset - others

    def used(self) -> int:
        return self.data_offset + sum(len(s) for s in self.streams)
