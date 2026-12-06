"""LogoForge（开屏锻造）图形化替换工具（Tkinter + Pillow）。

运行：py -3.11 app.py
"""

from __future__ import annotations

import os
import tkinter as tk
from tkinter import filedialog, messagebox, ttk
from typing import Dict, Optional, Tuple

from PIL import Image, ImageTk

from logoforge.builder import LogoDocument, build_test_kit

APP_TITLE = "LogoForge 开屏锻造  v1.0"


class App(tk.Tk):
    def __init__(self) -> None:
        super().__init__()
        self.title(APP_TITLE)
        self.geometry("1180x760")
        self.minsize(980, 640)

        self.doc: Optional[LogoDocument] = None
        self.image_path: Optional[str] = None
        self.current_seg: Optional[int] = None
        self.current_img: Optional[int] = None
        self.edits: Dict[Tuple[int, int], Image.Image] = {}
        self._preview_ref = None

        self.auto_fit = tk.BooleanVar(value=True)
        self.denoise = tk.BooleanVar(value=False)
        self.free_space = tk.BooleanVar(value=False)
        self.relayout = tk.BooleanVar(value=False)
        self.total_mb = tk.StringVar(value="1")
        self.manual_res = tk.BooleanVar(value=False)
        self.res_w = tk.StringVar(value="1272")
        self.res_h = tk.StringVar(value="2800")

        self._build_style()
        self._build_ui()
        self.after(120, self._auto_open)

    # ---------- UI ----------
    def _build_style(self) -> None:
        style = ttk.Style(self)
        try:
            style.theme_use("vista")
        except tk.TclError:
            pass
        style.configure(".", font=("Microsoft YaHei UI", 9))
        style.configure("Treeview", rowheight=24, font=("Microsoft YaHei UI", 9))
        style.configure("Tool.TButton", padding=6)

    def _build_ui(self) -> None:
        toolbar = ttk.Frame(self, padding=(10, 8))
        toolbar.pack(fill="x")
        ttk.Button(toolbar, text="打开镜像", style="Tool.TButton", command=self.on_open).pack(side="left", padx=(0, 6))
        ttk.Button(toolbar, text="导出所选 PNG", style="Tool.TButton", command=self.on_export).pack(side="left", padx=6)
        ttk.Button(toolbar, text="替换所选图片", style="Tool.TButton", command=self.on_replace).pack(side="left", padx=6)
        ttk.Button(toolbar, text="构建镜像", style="Tool.TButton", command=self.on_build).pack(side="left", padx=6)
        ttk.Button(toolbar, text="生成分级测试套件", style="Tool.TButton", command=self.on_testkit).pack(side="left", padx=6)
        ttk.Button(toolbar, text="证书检查", style="Tool.TButton", command=self.on_cert).pack(side="left", padx=6)
        ttk.Button(toolbar, text="原理与验证流程", style="Tool.TButton", command=self.on_help).pack(side="left", padx=6)

        opts = ttk.Frame(self, padding=(10, 0, 10, 6))
        opts.pack(fill="x")
        ttk.Checkbutton(opts, text="超预算时自动降色", variable=self.auto_fit).pack(side="left", padx=(0, 12))
        ttk.Checkbutton(opts, text="降色前去噪（适合照片）", variable=self.denoise).pack(side="left", padx=(0, 12))
        ttk.Checkbutton(opts, text="腾空间：同段其它帧填纯色（仅 logo1）", variable=self.free_space).pack(side="left")

        opts2 = ttk.Frame(self, padding=(10, 0, 10, 6))
        opts2.pack(fill="x")
        ttk.Checkbutton(opts2, text="扩容模式（危险：修改 dsize/偏移）", variable=self.relayout).pack(side="left", padx=(0, 12))
        ttk.Label(opts2, text="logo 段总大小 MB:").pack(side="left")
        ttk.Entry(opts2, textvariable=self.total_mb, width=6).pack(side="left", padx=(4, 12))
        ttk.Label(opts2, text="仅支持单图；刷入必须用 fastboot，先在 b 槽验证").pack(side="left")

        opts3 = ttk.Frame(self, padding=(10, 0, 10, 6))
        opts3.pack(fill="x")
        ttk.Checkbutton(opts3, text="手动分辨率（未知机型）",
                        variable=self.manual_res).pack(side="left", padx=(0, 8))
        ttk.Label(opts3, text="宽").pack(side="left")
        ttk.Entry(opts3, textvariable=self.res_w, width=6).pack(side="left", padx=(4, 2))
        ttk.Label(opts3, text="高").pack(side="left")
        ttk.Entry(opts3, textvariable=self.res_h, width=6).pack(side="left", padx=(4, 12))
        ttk.Label(opts3, text="默认 1272x2800；改完需重新打开镜像").pack(side="left")

        main = ttk.PanedWindow(self, orient="horizontal")
        main.pack(fill="both", expand=True, padx=10, pady=(0, 6))

        left = ttk.Frame(main)
        main.add(left, weight=1)
        ttk.Label(left, text="分区容器（MKIMAGE 段）").pack(anchor="w")
        self.seg_tree = ttk.Treeview(left, columns=("idx", "name", "dsize", "off"), show="headings", height=7)
        for col, text, width in (("idx", "#", 40), ("name", "段名", 90), ("dsize", "大小", 90), ("off", "偏移", 100)):
            self.seg_tree.heading(col, text=text)
            self.seg_tree.column(col, width=width, anchor="e" if col != "name" else "w")
        self.seg_tree.pack(fill="x", pady=(4, 8))
        self.seg_tree.bind("<<TreeviewSelect>>", self.on_seg_select)

        self.cert_text = tk.Text(left, height=12, wrap="word", relief="groove", borderwidth=1)
        self.cert_text.pack(fill="both", expand=True)
        self.cert_text.configure(state="disabled")

        right = ttk.PanedWindow(main, orient="vertical")
        main.add(right, weight=3)

        list_frame = ttk.Frame(right)
        right.add(list_frame, weight=2)
        ttk.Label(list_frame, text="段内图片（zlib + BGRA8888）").pack(anchor="w")
        self.img_tree = ttk.Treeview(list_frame, columns=("idx", "size", "comp", "budget", "state"),
                                     show="headings", height=12)
        for col, text, width in (("idx", "#", 50), ("size", "分辨率", 110), ("comp", "压缩大小", 110),
                                 ("budget", "可用预算", 110), ("state", "状态", 90)):
            self.img_tree.heading(col, text=text)
            self.img_tree.column(col, width=width, anchor="center")
        self.img_tree.pack(fill="both", expand=True, pady=(4, 0))
        self.img_tree.bind("<<TreeviewSelect>>", self.on_img_select)

        bottom = ttk.Frame(right)
        right.add(bottom, weight=3)
        self.preview = ttk.Label(bottom, anchor="center", relief="sunken")
        self.preview.pack(side="left", fill="both", expand=True)
        self.info = tk.Text(bottom, width=38, wrap="word", relief="groove")
        self.info.pack(side="right", fill="y", padx=(8, 0))
        self.info.configure(state="disabled")

        self.status = tk.StringVar(value="请先打开 logo_a.img")
        ttk.Label(self, textvariable=self.status, relief="sunken", anchor="w", padding=4).pack(fill="x", side="bottom")

    def set_status(self, text: str) -> None:
        self.status.set(text)
        self.update_idletasks()

    def _busy(self, func, *args, **kwargs):
        self.configure(cursor="watch")
        self.set_status("处理中，请稍候…")
        try:
            return func(*args, **kwargs)
        finally:
            self.configure(cursor="")

    def _set_info(self, text: str) -> None:
        self.info.configure(state="normal")
        self.info.delete("1.0", "end")
        self.info.insert("1.0", text)
        self.info.configure(state="disabled")

    def _set_cert_text(self, text: str) -> None:
        self.cert_text.configure(state="normal")
        self.cert_text.delete("1.0", "end")
        self.cert_text.insert("1.0", text)
        self.cert_text.configure(state="disabled")

    # ---------- 打开 ----------
    def _auto_open(self) -> None:
        default = os.path.join(os.path.dirname(os.path.abspath(__file__)), "logo_a.img")
        if os.path.exists(default):
            self.load_path(default)

    def on_open(self) -> None:
        path = filedialog.askopenfilename(
            title="选择 logo 分区镜像",
            filetypes=[("镜像文件", "*.img"), ("所有文件", "*.*")],
        )
        if path:
            self.load_path(path)

    def _screen_size(self):
        if not self.manual_res.get():
            return None
        try:
            w = int(self.res_w.get())
            h = int(self.res_h.get())
        except ValueError:
            raise ValueError("手动分辨率需要填写正整数宽/高，例如 1240 和 2772")
        if w <= 0 or h <= 0:
            raise ValueError("宽/高必须是正整数")
        return (w, h)

    def load_path(self, path: str) -> None:
        try:
            screen_size = self._screen_size()
        except ValueError as exc:
            messagebox.showerror("分辨率", str(exc))
            return
        try:
            doc = self._busy(LogoDocument.open, path, screen_size)
        except Exception as exc:
            messagebox.showerror("打开失败", str(exc))
            return
        self.doc = doc
        self.image_path = path
        self.edits.clear()
        self.current_seg = None
        self.current_img = None
        for item in self.seg_tree.get_children():
            self.seg_tree.delete(item)
        for seg in doc.segments:
            self.seg_tree.insert("", "end", iid=str(seg.index),
                                 values=(seg.index, seg.name, f"{seg.dsize} B", f"{seg.offset:#x}"))
        for item in self.img_tree.get_children():
            self.img_tree.delete(item)
        self.preview.configure(image="")
        self._preview_ref = None
        self._set_info("")
        self._set_cert_text("")
        self.set_status(f"已打开 {os.path.basename(path)}，共 {len(doc.segments)} 段")
        logosegs = doc.logo_segments()
        if logosegs:
            self.seg_tree.selection_set(str(logosegs[0].index))
            self.seg_tree.focus(str(logosegs[0].index))
            self.on_seg_select()

    # ---------- 段选择 ----------
    def on_seg_select(self, _event=None) -> None:
        if not self.doc:
            return
        sel = self.seg_tree.selection()
        if not sel:
            return
        seg_index = int(sel[0])
        self.current_seg = seg_index
        seg = self.doc.segments[seg_index]
        for item in self.img_tree.get_children():
            self.img_tree.delete(item)
        self.current_img = None
        self.preview.configure(image="")
        self._preview_ref = None
        if not seg.is_logo():
            self._set_info(f"段 {seg.name}\n类型 {seg.img_type:#x}\n大小 {seg.dsize} B\n偏移 {seg.offset:#x}")
            rep = self.doc.cert_report(seg_index) if seg.name.startswith("logo") else None
            self._set_cert_text(rep.describe() if rep else "")
            return
        payload = self.doc.payload_for(seg_index)
        for entry in payload.entries():
            modified = (seg_index, entry.index) in self.edits
            self.img_tree.insert("", "end", iid=f"{seg_index}:{entry.index}",
                                 values=(entry.index, "—", f"{entry.size} B",
                                         f"{payload.budget_for(entry.index)} B", "已修改" if modified else ""))
        self._set_info(
            f"{seg.name}\n段预算: {seg.dsize} B\n已用: {payload.used()} B\n"
            f"图片数量: {payload.count}\n\n"
            "选择一张图查看预览；替换时会保持外层 512B 头、dsize、偏移完全不变。"
        )
        rep = self.doc.cert_report(seg_index)
        self._set_cert_text(rep.describe() if rep else "未找到 cert2")
        first = payload.entries()[0]
        self.img_tree.selection_set(f"{seg_index}:{first.index}")
        self.on_img_select()

    # ---------- 图片选择 ----------
    def on_img_select(self, _event=None) -> None:
        if not self.doc or self.current_seg is None:
            return
        sel = self.img_tree.selection()
        if not sel:
            return
        seg_index, img_index = map(int, sel[0].split(":"))
        self.current_img = img_index
        seg = self.doc.segments[seg_index]
        payload = self.doc.payload_for(seg_index)
        entry = payload.entries()[img_index]
        edited = self.edits.get((seg_index, img_index))
        try:
            if edited is not None:
                img, (w, h) = edited, edited.size
                note = "（内存中已替换，尚未写入镜像）"
            else:
                img, (w, h) = self._busy(self.doc.decode_image, seg_index, img_index)
                note = ""
        except Exception as exc:
            messagebox.showerror("解码失败", str(exc))
            return
        thumb = img.copy()
        thumb.thumbnail((430, 430), Image.LANCZOS)
        self._preview_ref = ImageTk.PhotoImage(thumb)
        self.preview.configure(image=self._preview_ref)
        self._set_info(
            f"{seg.name}[{img_index}]\n分辨率: {w} x {h}\n"
            f"原始帧: {w * h * 4} B\n压缩大小: {entry.size} B\n"
            f"可用预算: {payload.budget_for(img_index)} B\n\n{note}"
        )
        self.set_status(f"已选择 {seg.name}[{img_index}]  {w}x{h}")

    # ---------- 导出/替换 ----------
    def _require_selection(self) -> Optional[Tuple[int, int]]:
        if not self.doc or self.current_seg is None or self.current_img is None:
            messagebox.showinfo("提示", "请先打开镜像并选择一张图片")
            return None
        return self.current_seg, self.current_img

    def on_export(self) -> None:
        sel = self._require_selection()
        if not sel:
            return
        seg_index, img_index = sel
        img = self.edits.get(sel)
        if img is None:
            try:
                img, _ = self._busy(self.doc.decode_image, seg_index, img_index)
            except Exception as exc:
                messagebox.showerror("解码失败", str(exc))
                return
        seg = self.doc.segments[seg_index]
        path = filedialog.asksaveasfilename(
            defaultextension=".png",
            initialfile=f"{seg.name}_{img_index}.png",
            filetypes=[("PNG", "*.png")],
        )
        if path:
            img.save(path, "PNG")
            self.set_status(f"已导出 {path}")

    def on_replace(self) -> None:
        sel = self._require_selection()
        if not sel:
            return
        seg_index, img_index = sel
        path = filedialog.askopenfilename(title="选择 PNG", filetypes=[("PNG", "*.png"), ("所有文件", "*.*")])
        if not path:
            return
        seg = self.doc.segments[seg_index]
        payload = self.doc.payload_for(seg_index)
        raw, (w, h) = payload.decode(img_index)
        img = Image.open(path).convert("RGBA")
        if img.size != (w, h):
            messagebox.showerror("尺寸不匹配", f"这张图必须是 {w} x {h}，当前是 {img.size[0]} x {img.size[1]}")
            return
        self.edits[(seg_index, img_index)] = img
        for item in self.img_tree.get_children():
            i_seg, i_img = map(int, item.split(":"))
            vals = list(self.img_tree.item(item, "values"))
            if (i_seg, i_img) == (seg_index, img_index):
                vals[4] = "已修改"
            self.img_tree.item(item, values=vals)
        self.on_img_select()
        self.set_status(f"已在内存中替换 {seg.name}[{img_index}]，点“构建镜像”写入文件")

    # ---------- 构建 ----------
    def on_build(self) -> None:
        if not self.doc:
            messagebox.showinfo("提示", "请先打开镜像")
            return
        if not self.edits:
            messagebox.showinfo("提示", "还没有替换任何图片")
            return
        path = filedialog.asksaveasfilename(
            defaultextension=".img",
            initialfile="logo_a_new.img",
            filetypes=[("镜像文件", "*.img")],
        )
        if not path:
            return
        if self.relayout.get():
            self._build_relayout(path)
            return
        try:
            built, reps = self._busy(
                self.doc.build_edits, self.edits,
                self.auto_fit.get(), self.denoise.get(), self.free_space.get()
            )
            with open(path, "wb") as f:
                f.write(built)
        except Exception as exc:
            messagebox.showerror("构建失败", str(exc))
            return
        lines = [f"已生成: {path}", ""]
        for rep in reps:
            line = f"{rep.segment}[{rep.image_index}]: {rep.final_size} B / 预算 {rep.budget} B"
            if rep.colors:
                line += f"（降色到 {rep.colors} 色）"
            lines.append(line)
        lines.append("")
        lines.append("外层 512B 头、dsize、偏移、证书字节均未改动；")
        lines.append("但 payload 变化后 cert2 的镜像摘要必然失配，设备若启用 img_auth 会拒绝。")
        messagebox.showinfo("构建完成", "\n".join(lines))
        self.set_status("构建完成，建议先用分级测试镜像验证")

    def _build_relayout(self, path: str) -> None:
        if len(self.edits) != 1:
            messagebox.showerror("扩容模式", "扩容模式一次只能替换一张图，请先取消其它替换。")
            return
        (seg_idx, img_idx), img = next(iter(self.edits.items()))
        if self.doc.segments[seg_idx].name != "logo1":
            messagebox.showerror("扩容模式", "当前只对 logo1 段做了实机验证。")
            return
        try:
            total_mb = float(self.total_mb.get())
            new_total = int(total_mb * 1024 * 1024)
        except ValueError:
            messagebox.showerror("扩容模式", "总大小 MB 必须是数字")
            return
        if new_total < 0x30000:
            messagebox.showerror("扩容模式", "总大小至少 0.2 MB")
            return
        if new_total > 16 * 1024 * 1024:
            messagebox.showerror("扩容模式", "总大小不能超过 16 MB（LK 对 logo1 的上限）")
            return
        if not messagebox.askyesno(
            "扩容模式（已实机验证）",
            "将修改 logo1 的 dsize，并把后面 5 段整体后移。\n"
            "cert2 的头部/镜像摘要会失配（无法重签），但当前设备实测接受。\n\n"
            "必须用 fastboot flash 刷入；系统内 dd 会被静默忽略。\n"
            "建议先刷 logo_b 验证，再刷 logo_a。\n\n继续？",
        ):
            return
        try:
            built, rep = self._busy(
                self.doc.build_relayout, seg_idx, img_idx, img, new_total,
                self.auto_fit.get(), self.denoise.get(), self.free_space.get(),
            )
            with open(path, "wb") as f:
                f.write(built)
        except Exception as exc:
            messagebox.showerror("构建失败", str(exc))
            return
        lines = [
            f"已生成（扩容模式）: {path}", "",
            f"{rep.segment}[{rep.image_index}]: {rep.final_size} B / 预算 {rep.budget} B",
        ]
        lines.append(f"降色到 {rep.colors} 色" if rep.colors else "全彩，未降色")
        lines += [
            "",
            f"logo1 新 dsize: {new_total} B ({total_mb:.2f} MB)",
            "后 5 段已整体后移并保持 16 字节对齐。",
            "",
            "注意：cert2 摘要已失配；已实测当前设备接受，但刷入必须走 fastboot。",
            "建议先在 b 槽验证，再刷 logo_a；保留原厂镜像以便回刷。",
        ]
        messagebox.showinfo("构建完成", "\n".join(lines))
        self.set_status("扩容镜像构建完成，先用 fastboot 刷 logo_b 验证")

    # ---------- 测试套件 ----------
    def on_testkit(self) -> None:
        if not self.doc:
            messagebox.showinfo("提示", "请先打开镜像")
            return
        out = filedialog.askdirectory(title="选择测试镜像输出目录")
        if not out:
            return
        try:
            files = self._busy(build_test_kit, self.doc.data, out, self.doc.screen_size)
        except Exception as exc:
            messagebox.showerror("生成失败", str(exc))
            return
        lines = ["已生成：", *[os.path.basename(p) for p in files], "",
                 "刷写顺序建议：01 → 02 → 04 → 03（03 可跳过），每次只刷一个，失败立刻回刷原厂。",
                 "01 不改变任何内容，用于确认刷写/分区/slot 正确。",
                 "02 只把 logo1[0] 换成极易压缩的测试图，保持 dsize 与偏移不变。",
                 "04 验证腾空间路径：同段其它帧压成纯色、内部偏移表重排。",
                 "03 只换 logo2[82]，仅在 02 黑屏时用来区分是否全局鉴权。"]
        messagebox.showinfo("分级测试套件", "\n".join(lines))

    # ---------- 证书 ----------
    def on_cert(self) -> None:
        if not self.doc or self.current_seg is None:
            messagebox.showinfo("提示", "请先打开镜像并选择一个 logo 段")
            return
        rep = self.doc.cert_report(self.current_seg)
        if not rep:
            messagebox.showinfo("证书", "该段后面没有 cert2")
            return
        text = rep.describe() + "\n\n" + (
            "结论：\n"
            "· 只要外层 512B 头不变，OID .2.4 仍然匹配。\n"
            "· OID .2.1 是厂商自定义的镜像摘要，无法用普通 zlib 工具重算；"
            "payload 一旦修改就会失配。\n"
            "· 设备是否拦截取决于 LK 的 img_auth_required：返回 0 时跳过校验，返回 1 时拒绝。"
        )
        messagebox.showinfo("证书检查", text)

    # ---------- 帮助 ----------
    def on_help(self) -> None:
        win = tk.Toplevel(self)
        win.title("原理与安全验证流程")
        win.geometry("760x620")
        txt = tk.Text(win, wrap="word", padx=12, pady=10)
        txt.pack(fill="both", expand=True)
        txt.insert("1.0", HELP_TEXT)
        txt.configure(state="disabled")

    def report_error(self, title: str, exc: Exception) -> None:
        messagebox.showerror(title, str(exc))


HELP_TEXT = """【已确认的格式】

外层：6 段 MKIMAGE，每段 0x200 字节头 + dsize 字节数据，按 16 对齐。
  logo1, cert1, cert2, logo2, cert1, cert2
头部关键字段：
  +0x00 magic 0x58881688   +0x04 dsize   +0x08 name[32]
  +0x30 ext_magic 0x58891689   +0x34 hdr_size 0x200
  +0x3C img_type   0=图像 0x2000000=根证书 0x2000002=摘要证书
  +0x40 img_list_end（仅最后一段为 1）   +0x44 align_size 16
其余字段（maddr/mode 等）必须原样保留，禁止从零重建。

内层（logo1/logo2 的 payload）：
  u32 count, u32 total(=dsize), u32 data_offset(=12+(count-1)*4),
  u32 offsets[count-1]（绝对偏移）, 然后每张图一段独立 zlib 流。
每张图解压后是 BGRA8888、Alpha=0xFF。

已实测：logo1 三张 1272x2800；logo2 含 1272x2800、1080x2412、
54x74 电量切片、42x42 小块；logo1[0] 可用预算只有约 27640 字节。

其他分辨率：
  工具内置 1272x2800、1080x2412、54x74、42x42；未知长度不再自动猜宽度。
  GUI 勾选“手动分辨率”并填写宽/高后重新打开镜像；
  CLI 使用 --resolution 1240x2772。
  手动分辨率只匹配“宽*高*4”的完整帧，小切片仍走已知表。

【证书结论】

cert2 中：
  OID 2.16.886.2454.2.4 = SHA-256(该段 512 字节头) —— 已实证匹配。
  OID 2.16.886.2454.2.1 = 32 字节镜像摘要，不等于
  SHA-256(payload / 头部+payload / 解压帧) 等常见组合，属于厂商自定义算法。
因此本工具只保留证书原始字节、绝不重签；能否启动取决于设备：
  LK 的 img_auth_required(分区) 返回 0 时跳过校验，返回 1 时拒绝。
  分区策略表里 logo/logo_a/logo_b 在两种状态下分别为 2 和 1（取 &1 后即 0/1）。

【安全构建原则】

1. 以原厂整份镜像为 bytearray，只覆盖目标段的 payload；
2. 段尾补 0 到原 dsize；外层 512B 头、偏移、文件长度一律不变；
3. 构建后逐字节比对，除 payload 区间外任何差异都拒绝输出；
4. 超预算时自动降色（256→2 色、无抖动），仍超就报错；
   只有显式勾选“扩容模式”才会改 dsize，默认绝不自动扩容；
5. 可选“腾空间”：把同段其它帧压成纯色，先腾出预算再压目标图。
   这只会改变该段内部偏移表，外层容器仍然不动。

【多图替换】

可以在同一个镜像里先后替换多张图，点“构建镜像”会一次写入所有修改。
“腾空间”模式一次只允许替换一张，避免共享预算的分配歧义。

【分级验证流程】

T0  工具无改动重打包，必须与原厂 100% 比特一致，否则不要继续。
T1  在 bootloader 下刷 01_noop.img，确认 slot 与刷写链路：
      adb reboot bootloader
      fastboot flash logo_a 01_noop.img
T2  刷 02_logo1_test.img：logo1[0] 换纯色测试图，dsize/偏移不变。
    - 能亮屏：同尺寸原位替换可行，进入 T3。
    - 仍黑屏：再做 03（只改 logo2[82]）区分是否全局鉴权。
T3  换成真实设计图（自动降色到预算内）。

刷机注意：
· 活动槽的 logo_a 在系统内被写保护：dd / 工具箱分区写入会显示成功，
  但数据被丢弃，或只写进备用槽 logo_b；必须用 bootloader 的 fastboot 写入。
· fastboot flash logo_a 提示 “partition size: 0 / skip avb footer” 属正常，
  仍会真正写入；刷完可用 sha256sum /dev/block/by-name/logo_a 校验。
· 先 fastboot getvar current-slot，刷对应 logo_a / logo_b。
· 每次刷完整 33MB 文件，保留原厂镜像。

【扩容模式（已实机验证）】

只改 logo1 的 dsize，后续 5 段整体后移并保持 16 字节对齐；证书段原样复制。
本次在一加 Ace 5 至尊版上验证：64KB 扩容、1MB 扩容（全彩 710KB）均能显示并启动。
仍然属于高风险操作：
· 只允许变大，不能小于原 dsize；上限 16MB（LK 对 logo1 的限制）；
· cert2 的头部/镜像摘要必然失配，能否接受取决于设备安全状态；
· 必须 fastboot 刷入；建议先刷 logo_b 验证，再刷 logo_a；
· 不同机型/固件不保证，刷前备份原厂并准备 BROM。
"""


if __name__ == "__main__":
    App().mainloop()
