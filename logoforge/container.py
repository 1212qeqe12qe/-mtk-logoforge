"""联发科 MKIMAGE 容器解析（logo / lk 等分区使用）。

外层格式（每段 0x200 字节头 + dsize 字节数据，段间按 align_size 对齐）：
    +0x00 u32 magic       = 0x58881688
    +0x04 u32 dsize       数据长度（不含头）
    +0x08 char name[32]   段名，如 logo1 / cert1 / logo2
    +0x28 u32 maddr       原样保留，不要重建
    +0x2C u32 mode        原样保留
    +0x30 u32 ext_magic   = 0x58891689
    +0x34 u32 hdr_size    = 0x200
    +0x38 u32             = 1
    +0x3C u32 img_type    0=普通图像, 0x2000000=根证书, 0x2000002=摘要证书
    +0x40 u32 img_list_end 最后一段为 1
    +0x44 u32 align_size  通常 16
其余字节原样保留（含 0xFF 填充）。
"""

from __future__ import annotations

import struct
from dataclasses import dataclass, field
from typing import Dict, Iterable, List, Optional, Tuple

MAGIC = 0x58881688
EXT_MAGIC = 0x58891689
HEADER_SIZE = 0x200

# 头部字段偏移
OFF_MAGIC = 0x00
OFF_DSIZE = 0x04
OFF_NAME = 0x08
OFF_EXT_MAGIC = 0x30
OFF_HDR_SIZE = 0x34
OFF_IMG_TYPE = 0x3C
OFF_LIST_END = 0x40
OFF_ALIGN = 0x44


class FormatError(ValueError):
    pass


@dataclass
class Segment:
    index: int
    offset: int
    dsize: int
    name: str
    img_type: int
    list_end: int
    align: int
    raw_header: bytes
    payload: bytes = field(repr=False)

    @property
    def data_offset(self) -> int:
        return self.offset + HEADER_SIZE

    @property
    def data_end(self) -> int:
        return self.data_offset + self.dsize

    def is_logo(self) -> bool:
        return self.name in ("logo1", "logo2") and self.img_type == 0


def _align_up(value: int, align: int) -> int:
    if align <= 1:
        return value
    return (value + align - 1) // align * align


def parse_container(data: bytes) -> List[Segment]:
    """解析完整分区镜像，返回段列表。严格校验，任何异常都抛 FormatError。"""
    segments: List[Segment] = []
    offset = 0
    total = len(data)
    index = 0
    while offset + HEADER_SIZE <= total:
        magic = struct.unpack_from("<I", data, offset + OFF_MAGIC)[0]
        if magic != MAGIC:
            break
        ext = struct.unpack_from("<I", data, offset + OFF_EXT_MAGIC)[0]
        if ext != EXT_MAGIC:
            raise FormatError(f"段 {index} @{offset:#x}: ext_magic={ext:#x} 不正确")
        hdr_size = struct.unpack_from("<I", data, offset + OFF_HDR_SIZE)[0]
        if hdr_size != HEADER_SIZE:
            raise FormatError(f"段 {index} @{offset:#x}: hdr_size={hdr_size:#x}")
        dsize = struct.unpack_from("<I", data, offset + OFF_DSIZE)[0]
        name = data[offset + OFF_NAME:offset + OFF_NAME + 32].split(b"\0")[0].decode("ascii", "replace")
        img_type = struct.unpack_from("<I", data, offset + OFF_IMG_TYPE)[0]
        list_end = struct.unpack_from("<I", data, offset + OFF_LIST_END)[0]
        align = struct.unpack_from("<I", data, offset + OFF_ALIGN)[0] or 16
        if align > 0x1000:
            raise FormatError(f"段 {index}: align_size={align} 异常")
        data_offset = offset + HEADER_SIZE
        if data_offset + dsize > total:
            raise FormatError(f"段 {index} {name}: 数据越界 {data_offset:#x}+{dsize:#x}")
        segments.append(Segment(
            index=index,
            offset=offset,
            dsize=dsize,
            name=name,
            img_type=img_type,
            list_end=list_end,
            align=align,
            raw_header=bytes(data[offset:offset + HEADER_SIZE]),
            payload=bytes(data[data_offset:data_offset + dsize]),
        ))
        if list_end:
            break
        offset = _align_up(data_offset + dsize, align)
        index += 1
    if not segments:
        raise FormatError("没有找到任何 MKIMAGE 段")
    if not segments[-1].list_end:
        raise FormatError("最后一段没有 img_list_end=1，容器不完整")
    return segments


def find_segment(segments: Iterable[Segment], name: str, occurrence: int = 0) -> Segment:
    hits = [s for s in segments if s.name == name]
    if len(hits) <= occurrence:
        raise FormatError(f"找不到第 {occurrence} 个 {name} 段")
    return hits[occurrence]


def patch_payload(factory: bytes, segment: Segment, new_payload: bytes) -> bytes:
    """Safe 模式：只替换某段的 payload，段尾补 0，其余字节保持原样。"""
    if len(new_payload) > segment.dsize:
        raise FormatError(
            f"{segment.name} 新 payload {len(new_payload)} 字节，超过原 dsize {segment.dsize} 字节"
        )
    buf = bytearray(factory)
    padded = new_payload + b"\x00" * (segment.dsize - len(new_payload))
    buf[segment.data_offset:segment.data_offset + segment.dsize] = padded
    return bytes(buf)


def relayout_container(factory: bytes, segments: List[Segment],
                       new_payloads: Dict[int, bytes],
                       partition_size: Optional[int] = None) -> bytes:
    """Unsafe 模式：按顺序重排所有段，允许目标段 dsize 变长。

    只改目标段的 dsize 字段；其它段的 512B 头与 payload 原样复制，整体后移。
    文件总长保持 partition_size，段间/尾部补 0。
    """
    size = partition_size if partition_size is not None else len(factory)
    out = bytearray(size)
    offset = 0
    for seg in segments:
        payload = new_payloads.get(seg.index, seg.payload)
        header = bytearray(seg.raw_header)
        struct.pack_into("<I", header, OFF_DSIZE, len(payload))
        if offset + HEADER_SIZE + len(payload) > size:
            raise FormatError(
                f"relayout 越界: {seg.name} @{offset:#x} + {len(payload)} > {size:#x}"
            )
        out[offset:offset + HEADER_SIZE] = header
        out[offset + HEADER_SIZE:offset + HEADER_SIZE + len(payload)] = payload
        offset = _align_up(offset + HEADER_SIZE + len(payload), seg.align)

    built = bytes(out)
    parsed = parse_container(built)
    if len(parsed) != len(segments):
        raise FormatError(f"relayout 后段数量变化: {len(parsed)} != {len(segments)}")
    for old, new in zip(segments, parsed):
        if old.name != new.name:
            raise FormatError(f"relayout 后段顺序变化: {old.name} != {new.name}")
        if old.index in new_payloads and new.dsize != len(new_payloads[old.index]):
            raise FormatError(f"{old.name} 的 dsize 没有正确更新")
    return built


def changed_ranges(factory: bytes, built: bytes) -> List[Tuple[int, int]]:
    """返回连续的不同字节区间，用于构建后审计。"""
    if len(factory) != len(built):
        raise FormatError(f"文件长度不一致: {len(factory)} != {len(built)}")
    ranges: List[Tuple[int, int]] = []
    start: Optional[int] = None
    for i, (a, b) in enumerate(zip(factory, built)):
        if a != b:
            if start is None:
                start = i
        elif start is not None:
            ranges.append((start, i))
            start = None
    if start is not None:
        ranges.append((start, len(factory)))
    return ranges


def assert_only_payload_changed(factory: bytes, built: bytes, segment: Segment) -> List[Tuple[int, int]]:
    ranges = changed_ranges(factory, built)
    lo, hi = segment.data_offset, segment.data_end
    bad = [(s, e) for s, e in ranges if s < lo or e > hi]
    if bad:
        raise FormatError(f"检测到 payload 之外的字节被改动: {bad[:5]}")
    return ranges
