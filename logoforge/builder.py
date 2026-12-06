"""高层文档与安全构建逻辑。"""

from __future__ import annotations

import os
from dataclasses import dataclass
from typing import Dict, List, Optional, Tuple

from PIL import Image

from . import auth
from .container import (Segment, assert_only_payload_changed, parse_container,
                        patch_payload, relayout_container)
from .imaging import (encode_image, fit_to_budget,
                      make_solid_frame, make_test_frame)
from .logopayload import LogoPayload


@dataclass
class ImageInfo:
    seg_index: int
    img_index: int
    width: int
    height: int
    compressed: int
    span: int
    budget: int


@dataclass
class BuildReport:
    segment: str
    image_index: int
    final_size: int
    budget: int
    colors: Optional[int]
    strategy: int
    changed_ranges: List[Tuple[int, int]]


class LogoDocument:
    def __init__(self, data: bytes,
                 screen_size: Optional[Tuple[int, int]] = None):
        self.data = data
        self.screen_size = screen_size
        self.segments: List[Segment] = parse_container(data)
        self.payloads: Dict[int, LogoPayload] = {}
        for seg in self.segments:
            if seg.is_logo():
                self.payloads[seg.index] = LogoPayload.parse(seg.payload, screen_size)

    @classmethod
    def open(cls, path: str,
             screen_size: Optional[Tuple[int, int]] = None) -> "LogoDocument":
        with open(path, "rb") as f:
            return cls(f.read(), screen_size)

    def logo_segments(self) -> List[Segment]:
        return [s for s in self.segments if s.is_logo()]

    def payload_for(self, seg_index: int) -> LogoPayload:
        if seg_index not in self.payloads:
            raise ValueError(f"段 {seg_index} 不是 logo 图像段")
        return self.payloads[seg_index]

    def image_info(self, seg_index: int, img_index: int) -> ImageInfo:
        p = self.payload_for(seg_index)
        entry = p.entries()[img_index]
        raw, (w, h) = p.decode(img_index)
        return ImageInfo(seg_index, img_index, w, h, entry.size, entry.size, p.budget_for(img_index))

    def decode_image(self, seg_index: int, img_index: int) -> Tuple[Image.Image, Tuple[int, int]]:
        p = self.payload_for(seg_index)
        raw, (w, h) = p.decode(img_index)
        return Image.frombytes("RGBA", (w, h), raw, "raw", "BGRA"), (w, h)

    def build_replacement(self, seg_index: int, img_index: int,
                          img: Image.Image, auto_fit: bool = True,
                          denoise: bool = False,
                          free_space: bool = False) -> Tuple[bytes, BuildReport]:
        seg = self.segments[seg_index]
        payload = self.payload_for(seg_index)
        _, expected = payload.decode(img_index)
        entry = payload.entries()[img_index]

        if img.size != expected:
            raise ValueError(f"图像尺寸必须是 {expected[0]}x{expected[1]}，当前是 {img.size[0]}x{img.size[1]}")

        replacements: Dict[int, bytes] = {}
        if free_space:
            if payload.count > 8:
                raise ValueError("该段图片太多，不能用‘纯黑其它帧’腾空间，避免破坏充电动画")
            for i in range(payload.count):
                if i == img_index:
                    continue
                _, (w, h) = payload.decode(i)
                replacements[i] = encode_image(make_solid_frame((w, h)))[0]
            others = sum(len(v) for v in replacements.values())
            budget = payload.total - payload.data_offset - others
        else:
            budget = entry.size

        data, strategy = encode_image(img)
        colors = None
        if len(data) > budget:
            if not auto_fit:
                raise ValueError(f"压缩后 {len(data)} 字节，超过预算 {budget} 字节")
            img, data, colors, strategy = fit_to_budget(img, budget, denoise=denoise)

        if free_space:
            replacements[img_index] = data
            new_payload = payload.rebuild(replacements)
        else:
            new_payload = payload.rebuild_inplace(img_index, data)
        built = patch_payload(self.data, seg, new_payload)
        ranges = assert_only_payload_changed(self.data, built, seg)
        report = BuildReport(seg.name, img_index, len(data), budget, colors, strategy, ranges)
        return built, report

    def build_relayout(self, seg_index: int, img_index: int,
                       img: Image.Image, new_total: int,
                       auto_fit: bool = True, denoise: bool = False,
                       free_space: bool = True) -> Tuple[bytes, BuildReport]:
        """Unsafe 模式：允许目标段变长，整体重排后续段。

        只改目标段的 dsize；cert 段原样复制，因此 cert2 里的头部/镜像摘要必然失配。
        """
        seg = self.segments[seg_index]
        payload = self.payload_for(seg_index)
        _, expected = payload.decode(img_index)
        if img.size != expected:
            raise ValueError(f"图像尺寸必须是 {expected[0]}x{expected[1]}，当前是 {img.size[0]}x{img.size[1]}")
        if seg.name != "logo1":
            raise ValueError("扩容模式目前只验证了 logo1 段")
        if new_total < seg.dsize:
            raise ValueError(f"扩容模式只允许变大：new_total={new_total} 不能小于原 dsize={seg.dsize}")
        if new_total > 16 * 1024 * 1024:
            raise ValueError("new_total 超过 LK 对 logo1 的 16 MB 上限")

        replacements: Dict[int, bytes] = {}
        if free_space:
            if payload.count > 8:
                raise ValueError("该段图片太多，不能用‘纯黑其它帧’腾空间")
            for i in range(payload.count):
                if i == img_index:
                    continue
                _, (w, h) = payload.decode(i)
                replacements[i] = encode_image(make_solid_frame((w, h)))[0]
            others = sum(len(v) for v in replacements.values())
        else:
            # 没腾空间时，其它帧仍要占地方，预算必须扣除它们的原始压缩长度
            others = sum(len(s) for i, s in enumerate(payload.streams) if i != img_index)

        budget = new_total - payload.data_offset - others
        if budget <= 0:
            raise ValueError(f"new_total={new_total} 太小，扣除内部表和其它帧后没有预算")

        data, strategy = encode_image(img)
        colors = None
        if len(data) > budget:
            if not auto_fit:
                raise ValueError(f"压缩后 {len(data)} 字节，超过扩容预算 {budget} 字节")
            img, data, colors, strategy = fit_to_budget(img, budget, denoise=denoise)

        replacements[img_index] = data
        new_payload = payload.rebuild_resized(replacements, new_total)
        built = relayout_container(self.data, self.segments, {seg_index: new_payload})
        report = BuildReport(seg.name, img_index, len(data), budget, colors, strategy, [])
        return built, report

    def build_edits(self, edits: Dict[Tuple[int, int], Image.Image],
                    auto_fit: bool = True, denoise: bool = False,
                    free_space: bool = False) -> Tuple[bytes, List[BuildReport]]:
        """一次构建所有已修改的图片；free_space 只允许配合单张替换使用。"""
        by_seg: Dict[int, Dict[int, Image.Image]] = {}
        for (seg_index, img_index), img in edits.items():
            by_seg.setdefault(seg_index, {})[img_index] = img
        if free_space and any(len(v) != 1 for v in by_seg.values()):
            raise ValueError("“纯黑其它帧”模式一次只能替换一张图")

        built = self.data
        reports: List[BuildReport] = []
        edited_segments: List[Segment] = []
        for seg_index, items in by_seg.items():
            seg = self.segments[seg_index]
            payload = self.payload_for(seg_index)
            edited_segments.append(seg)

            if free_space:
                if payload.count > 8:
                    raise ValueError("该段图片太多，不能用“纯黑其它帧”腾空间，避免破坏充电动画")
                img_index, img = next(iter(items.items()))
                replacements: Dict[int, bytes] = {}
                for i in range(payload.count):
                    if i == img_index:
                        continue
                    _, (w, h) = payload.decode(i)
                    replacements[i] = encode_image(make_solid_frame((w, h)))[0]
                budget = payload.total - payload.data_offset - sum(len(v) for v in replacements.values())
                _, expected = payload.decode(img_index)
                if img.size != expected:
                    raise ValueError(f"图像尺寸必须是 {expected[0]}x{expected[1]}")
                data, strategy = encode_image(img)
                colors = None
                if len(data) > budget:
                    if not auto_fit:
                        raise ValueError(f"压缩后 {len(data)} 字节，超过预算 {budget} 字节")
                    img, data, colors, strategy = fit_to_budget(img, budget, denoise=denoise)
                replacements[img_index] = data
                new_payload = payload.rebuild(replacements)
                built = patch_payload(built, seg, new_payload)
                reports.append(BuildReport(seg.name, img_index, len(data), budget, colors, strategy, []))
                continue

            cur = payload
            for img_index, img in items.items():
                entry = cur.entries()[img_index]
                _, expected = cur.decode(img_index)
                if img.size != expected:
                    raise ValueError(f"图像尺寸必须是 {expected[0]}x{expected[1]}")
                budget = entry.size
                data, strategy = encode_image(img)
                colors = None
                if len(data) > budget:
                    if not auto_fit:
                        raise ValueError(f"压缩后 {len(data)} 字节，超过预算 {budget} 字节")
                    img, data, colors, strategy = fit_to_budget(img, budget, denoise=denoise)
                new_payload = cur.rebuild_inplace(img_index, data)
                cur = LogoPayload.parse(new_payload, self.screen_size)
                reports.append(BuildReport(seg.name, img_index, len(data), budget, colors, strategy, []))
            built = patch_payload(built, seg, cur.raw)

        # 统一审计：任何改动都必须落在被编辑段的 payload 内
        from .container import changed_ranges
        ranges = changed_ranges(self.data, built)
        bad = []
        for s, e in ranges:
            if not any(seg.data_offset <= s and e <= seg.data_end for seg in edited_segments):
                bad.append((s, e))
        if bad:
            raise ValueError(f"检测到 payload 之外的字节被改动: {bad[:5]}")
        for rep in reports:
            rep.changed_ranges = ranges
        return built, reports

    def cert_report(self, seg_index: int) -> Optional[auth.CertReport]:
        """检查某个 logo 段后面紧跟的 cert2。"""
        try:
            seg = self.segments[seg_index]
        except IndexError:
            return None
        cert2 = None
        for nxt in self.segments[seg_index + 1:]:
            if nxt.name == "cert2":
                cert2 = nxt.payload
                break
            if nxt.is_logo():
                break
        if cert2 is None:
            return None
        return auth.analyze(seg.raw_header, seg.payload, cert2)


def build_test_kit(data: bytes, out_dir: str,
                   screen_size: Optional[Tuple[int, int]] = None) -> List[str]:
    """生成分级验证镜像：01 原样、02 logo1 测试图、03 logo2 测试图。

    任何一步都保持外层 512 字节头 / dsize / 偏移完全不变，只改 payload。
    """
    doc = LogoDocument(data, screen_size)
    os.makedirs(out_dir, exist_ok=True)
    written: List[str] = []

    def save(name: str, blob: bytes) -> None:
        path = os.path.join(out_dir, name)
        with open(path, "wb") as f:
            f.write(blob)
        written.append(path)

    # 01：不带任何修改的重打包，用于确认刷写链路
    save("01_noop.img", bytes(doc.data))

    logo1 = next((s for s in doc.segments if s.name == "logo1" and s.img_type == 0), None)
    if logo1:
        w, h = doc.decode_image(logo1.index, 0)[1]
        img = make_test_frame((w, h), "TEST")
        built, _ = doc.build_replacement(logo1.index, 0, img)
        save("02_logo1_test.img", built)

        # 04：验证“腾空间”路径（同段其它帧压成纯色、内部偏移表重排）
        built_free, _ = doc.build_replacement(logo1.index, 0, img, free_space=True)
        save("04_logo1_free_test.img", built_free)

    logo2 = next((s for s in doc.segments if s.name == "logo2" and s.img_type == 0), None)
    if logo2:
        idx = 82 if doc.payload_for(logo2.index).count > 82 else 0
        w, h = doc.decode_image(logo2.index, idx)[1]
        img = make_test_frame((w, h), "TEST-L2")
        built, _ = doc.build_replacement(logo2.index, idx, img)
        save(f"03_logo2_{idx}_test.img", built)

    return written
