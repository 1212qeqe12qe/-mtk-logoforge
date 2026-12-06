"""命令行入口：python -m logoforge.cli ..."""

from __future__ import annotations

import argparse
import os
import sys

from PIL import Image

from .builder import LogoDocument, build_test_kit


def _screen_size(args):
    raw = getattr(args, "resolution", None)
    if not raw:
        return None
    text = raw.lower().replace("×", "x").replace("*", "x")
    try:
        w, h = (int(v) for v in text.split("x", 1))
    except (ValueError, TypeError):
        raise SystemExit("--resolution 格式应为 宽x高，例如 1240x2772")
    if w <= 0 or h <= 0:
        raise SystemExit("--resolution 的宽高必须是正整数")
    return (w, h)


def _seg_index(doc: LogoDocument, name: str) -> int:
    for s in doc.segments:
        if s.name == name and s.img_type == 0:
            return s.index
    raise SystemExit(f"找不到 logo 段: {name}")


def cmd_info(args) -> None:
    doc = LogoDocument.open(args.image, _screen_size(args))
    print(f"文件: {args.image}  大小: {len(doc.data)} ({len(doc.data):#x})")
    print(f"{'idx':>3} {'offset':>10} {'dsize':>10} {'type':>10}  name")
    for s in doc.segments:
        print(f"{s.index:>3} {s.offset:>#10x} {s.dsize:>#10x} {s.img_type:>#10x}  {s.name}")
    for seg in doc.logo_segments():
        p = doc.payload_for(seg.index)
        print(f"\n[{seg.name}] 段预算 {seg.dsize} 字节，共 {p.count} 张图，已用 {p.used()} 字节")
        for i, e in enumerate(p.entries()):
            try:
                raw, (w, h) = p.decode(i)
                print(f"   [{i:>3}] {w}x{h}  压缩 {e.size:>8} B  预算 {p.budget_for(i):>8} B")
            except Exception:
                print(f"   [{i:>3}] 分辨率未知  压缩 {e.size:>8} B  （用 --resolution 指定宽高）")
        rep = doc.cert_report(seg.index)
        if rep:
            print("   --- cert2 ---")
            print("   " + rep.describe().replace("\n", "\n   "))


def cmd_extract(args) -> None:
    doc = LogoDocument.open(args.image, _screen_size(args))
    seg = _seg_index(doc, args.segment)
    img, size = doc.decode_image(seg, args.index)
    img.save(args.output, "PNG")
    print(f"已导出 {args.segment}[{args.index}] {size[0]}x{size[1]} -> {args.output}")


def cmd_replace(args) -> None:
    doc = LogoDocument.open(args.image, _screen_size(args))
    seg = _seg_index(doc, args.segment)
    img = Image.open(args.png).convert("RGBA")
    if args.relayout:
        built, rep = doc.build_relayout(
            seg, args.index, img, int(args.total_mb * 1024 * 1024),
            auto_fit=not args.no_fit, denoise=args.denoise,
            free_space=args.free_space,
        )
    else:
        built, rep = doc.build_replacement(seg, args.index, img,
                                           auto_fit=not args.no_fit,
                                           denoise=args.denoise)
    with open(args.output, "wb") as f:
        f.write(built)
    print(f"已生成 {args.output}")
    print(f"  {rep.segment}[{rep.image_index}] 压缩后 {rep.final_size} B / 预算 {rep.budget} B")
    if rep.colors:
        print(f"  为放进预算已降色到 {rep.colors} 色")
    if args.relayout:
        print(f"  扩容模式: logo1 新 dsize = {int(args.total_mb * 1024 * 1024)} B")
        print("  cert2 摘要已失配；必须用 fastboot 刷入，建议先在 b 槽验证。")
    else:
        print(f"  改动区间（均在 payload 内）: {rep.changed_ranges[:4]}")


def cmd_cert(args) -> None:
    doc = LogoDocument.open(args.image)
    seg = _seg_index(doc, args.segment)
    rep = doc.cert_report(seg)
    if not rep:
        print("未找到 cert2")
        return
    print(rep.describe())
    print("\n注意：只要头部不变，OID .2.4 仍匹配；payload 一旦修改，OID .2.1 无法重算。")
    print("若设备启用了 img_auth（LK 的 img_auth_required 返回 1），修改后的镜像会被拒绝。")


def cmd_testkit(args) -> None:
    with open(args.image, "rb") as f:
        data = f.read()
    files = build_test_kit(data, args.outdir, _screen_size(args))
    print("已生成分级测试镜像：")
    for p in files:
        print(f"  {p}  ({os.path.getsize(p)} B)")
    print("\n建议顺序：01 -> 02 -> 04 -> 03，每次只刷一个，失败立刻回刷原厂。")


def main(argv=None) -> int:
    ap = argparse.ArgumentParser(prog="logoforge", description="LogoForge — MTK logo 分区开机第一屏工具")
    sub = ap.add_subparsers(dest="cmd", required=True)

    res_help = "手动屏幕分辨率，如 1240x2772（未知机型；仅用于推断 BGRA 帧尺寸）"

    p = sub.add_parser("info", help="查看容器与图片信息")
    p.add_argument("image")
    p.add_argument("--resolution", help=res_help)
    p.set_defaults(func=cmd_info)

    p = sub.add_parser("extract", help="导出某张图为 PNG")
    p.add_argument("image")
    p.add_argument("segment", choices=["logo1", "logo2"])
    p.add_argument("index", type=int)
    p.add_argument("output")
    p.add_argument("--resolution", help=res_help)
    p.set_defaults(func=cmd_extract)

    p = sub.add_parser("replace", help="替换某张图并安全重打包")
    p.add_argument("image")
    p.add_argument("output")
    p.add_argument("segment", choices=["logo1", "logo2"])
    p.add_argument("index", type=int)
    p.add_argument("png")
    p.add_argument("--resolution", help=res_help)
    p.add_argument("--no-fit", action="store_true", help="超预算时直接报错，不自动降色")
    p.add_argument("--denoise", action="store_true", help="降色前做 3x3 中值去噪")
    p.add_argument("--relayout", action="store_true", help="扩容模式：允许 logo1 变长并重排后续段（实机已验证，高风险）")
    p.add_argument("--total-mb", type=float, default=1.0, help="扩容模式下 logo1 段的新总大小（MB）")
    p.add_argument("--free-space", action="store_true", help="扩容时把同段其它帧填纯色以腾出预算")
    p.set_defaults(func=cmd_replace)

    p = sub.add_parser("cert", help="检查 cert2 摘要是否匹配")
    p.add_argument("image")
    p.add_argument("segment", choices=["logo1", "logo2"], default="logo1", nargs="?")
    p.set_defaults(func=cmd_cert)

    p = sub.add_parser("testkit", help="生成分级验证镜像")
    p.add_argument("image")
    p.add_argument("outdir")
    p.add_argument("--resolution", help=res_help)
    p.set_defaults(func=cmd_testkit)

    args = ap.parse_args(argv)
    args.func(args)
    return 0


if __name__ == "__main__":
    sys.exit(main())
