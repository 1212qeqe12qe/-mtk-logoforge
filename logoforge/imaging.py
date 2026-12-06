"""BGRA8888 + zlib 图像编解码与预算压缩。"""

from __future__ import annotations

import zlib
from typing import Iterable, List, Optional, Tuple

from PIL import Image, ImageDraw, ImageFilter

# 已知的原始帧长度（宽*高*4），来自原厂 logo_a.img 实测
KNOWN_DIMS = {
    14246400: (1272, 2800),
    10419840: (1080, 2412),
    15984: (54, 74),
    7056: (42, 42),
}

STRATEGIES = (
    zlib.Z_DEFAULT_STRATEGY,
    zlib.Z_RLE,
    zlib.Z_FILTERED,
)


class ImageCodecError(ValueError):
    pass


def dims_for_raw(raw_len: int,
                 screen_size: Optional[Tuple[int, int]] = None) -> Tuple[int, int]:
    """根据解压后字节数推断分辨率。

    screen_size 是用户为未知机型手动指定的屏幕宽高；只有长度完全匹配时才采用。
    已知机型走 KNOWN_DIMS；其余情况直接报错，不再按宽度猜，避免把
    1240x2772 之类的帧误判成 720x4774。
    """
    if screen_size and raw_len == screen_size[0] * screen_size[1] * 4:
        return screen_size
    if raw_len in KNOWN_DIMS:
        return KNOWN_DIMS[raw_len]
    if raw_len % 4:
        raise ImageCodecError(f"原始数据长度 {raw_len} 不是 4 的倍数，不是 BGRA8888")
    raise ImageCodecError(
        f"无法推断分辨率（原始长度 {raw_len}，{raw_len // 4} 像素）。"
        f"如果这是未知机型，请在打开镜像时手动填写屏幕宽/高"
        f"（例如 1240x2772）；CLI 使用 --resolution 1240x2772。"
    )


def decode_stream(stream: bytes,
                  screen_size: Optional[Tuple[int, int]] = None
                  ) -> Tuple[Image.Image, Tuple[int, int], bytes]:
    try:
        raw = zlib.decompress(stream)
    except zlib.error as exc:
        raise ImageCodecError(f"zlib 解压失败: {exc}") from exc
    w, h = dims_for_raw(len(raw), screen_size)
    img = Image.frombytes("RGBA", (w, h), raw, "raw", "BGRA")
    return img, (w, h), raw


def image_to_raw(img: Image.Image) -> bytes:
    rgba = img.convert("RGBA")
    # 有透明区域时先合成到黑底，再把 Alpha 置 255。
    # LK 按 XRGB/BGRA 处理，Alpha=0 会变成透明/黑；直接 putalpha 会把透明像素下面的隐藏 RGB 暴露出来。
    if rgba.getchannel("A").getextrema() != (255, 255):
        bg = Image.new("RGBA", rgba.size, (0, 0, 0, 255))
        rgba = Image.alpha_composite(bg, rgba)
    return rgba.tobytes("raw", "BGRA")


def compress_raw(raw: bytes, strategy: int = zlib.Z_DEFAULT_STRATEGY, level: int = 9) -> bytes:
    # 原厂实测就是 zlib.compress(raw, 9)：level=9, wbits=15, memLevel=8
    co = zlib.compressobj(level, zlib.DEFLATED, 15, 8, strategy)
    return co.compress(raw) + co.flush()


def encode_image(img: Image.Image, strategies: Iterable[int] = STRATEGIES) -> Tuple[bytes, int]:
    """返回 (最小压缩流, 使用的 strategy)。"""
    raw = image_to_raw(img)
    best: Optional[Tuple[bytes, int]] = None
    for st in strategies:
        data = compress_raw(raw, st)
        if best is None or len(data) < len(best[0]):
            best = (data, st)
    assert best is not None
    return best


def fit_to_budget(img: Image.Image, budget: int, denoise: bool = False) -> Tuple[Image.Image, bytes, int, int]:
    """逐步降色，直到压缩后不超过 budget。返回 (量化后的图, 压缩流, 色数, strategy)。"""
    src = img.convert("RGB")
    if denoise:
        src = src.filter(ImageFilter.MedianFilter(3))
    best_size = None
    for colors in (256, 128, 96, 64, 48, 32, 24, 16, 12, 8, 6, 4, 3, 2):
        q = src.quantize(colors=colors, method=Image.Quantize.MEDIANCUT,
                         dither=Image.Dither.NONE).convert("RGB")
        data, strategy = encode_image(q)
        if best_size is None or len(data) < best_size:
            best_size = len(data)
        if len(data) <= budget:
            return q, data, colors, strategy
    raise ImageCodecError(
        f"降色到 2 色仍需 {best_size} 字节，超过预算 {budget} 字节；请换更简单的图（大块纯色/无渐变/无噪点）"
    )


def make_test_frame(size: Tuple[int, int], label: str = "TEST") -> Image.Image:
    """生成一张极易压缩的测试图：纯色底 + 色块 + 文字。"""
    w, h = size
    img = Image.new("RGB", (w, h), (16, 16, 16))
    draw = ImageDraw.Draw(img)
    bw, bh = int(w * 0.6), int(h * 0.16)
    x0, y0 = (w - bw) // 2, (h - bh) // 2
    draw.rectangle((x0, y0, x0 + bw, y0 + bh), fill=(0, 180, 90))
    draw.rectangle((x0 + 20, y0 + 20, x0 + bw - 20, y0 + bh - 20), outline=(255, 255, 255), width=8)
    draw.text((x0 + 40, y0 + bh // 2 - 10), label, fill=(255, 255, 255))
    return img


def make_solid_frame(size: Tuple[int, int], color=(16, 16, 16)) -> Image.Image:
    return Image.new("RGB", size, color)
