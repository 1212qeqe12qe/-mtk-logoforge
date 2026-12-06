# LogoForge 酷安文案

> 发布时把文末的 GitHub 地址替换成实际仓库地址即可。

```text
标题：LogoForge（开屏锻造）：天玑一加开机第一屏替换工具（AI 生成，开源）

【AI 生成声明】
本项目从代码、GUI、CLI、文档到测试方案全部由 AI 生成；实机刷写、验证和风险由发布者完成。AI 生成内容可能存在错误，使用前请自行审阅，刷机风险自负。

【结论】
一加 Ace 5 至尊版（PLC110 / 天玑 9400+ / MT6991 / Android 16）实机验证通过。
可以把开机第一屏换成任意 1272×2800 图片：
· 安全模式：不改 dsize/偏移，保留原容器结构；
· 扩容模式：只改 logo1 的 dsize，支持全彩大图。

【原理简述】
MTK 的 logo 分区是 6 段 MKIMAGE 容器：
logo1 / cert1 / cert2 / logo2 / cert1 / cert2
每段是 512B 头 + 数据，下一段按 16 字节对齐；logo1 内部还有一张偏移表，存 3 张 BGRA8888 的 1272×2800 原始帧，全部 zlib 压缩。
cert2 里有两个摘要：
· OID 2.16.886.2454.2.4 = 512B 头的 SHA-256；
· OID 2.16.886.2454.2.1 = 厂商自定义镜像摘要。
工具不重签证书，只负责把容器结构改正确；能否被设备接受取决于 LK 的 img_auth 策略。

【两种模式】
1. 安全原位
   dsize、偏移、512B 头、证书字节全部不变，只替换 payload。
   logo1[0] 预算 27,640 B；勾“腾空间”后约 62,774 B。
   适合纯色、扁平、少渐变的设计；彩色照片会被自动降色成单色/双色。

2. 扩容模式（实机验证）
   只改 logo1 的 dsize，后面 5 段整体后移并保持 16 字节对齐。
   1 MB 预算实测可以放全彩 1272×2800 图（710,915 B，未降色）。
   限制：只支持 logo1、只允许变大、上限 16 MB。
   风险：cert2 摘要必然失配；本次测试机接受，但不保证其它固件。

【测试机型】
一加 Ace 5 至尊版 PLC110
Android 16 / ColorOS 16
A/B、伪回锁、KernelSU
已验证：原样重打包比特一致、logo1/logo2 替换、64 KB 扩容、1 MB 全彩扩容，均正常显示和开机。

【详细教程】

0. 准备
· Windows 10/11；
· Python 3.10+（建议 3.11），安装时勾选 Add to PATH；
· adb / fastboot；
· 原厂 logo_a.img；
· 建议准备 BROM 救砖环境。

获取原厂镜像（任选其一）：
· BROM：
  python mtk.py r logo_a logo_a.img
· 已 root：
  adb root
  adb shell dd if=/dev/block/by-name/logo_a of=/sdcard/logo_a.img
  adb pull /sdcard/logo_a.img

注意：一定要用未修改过的原厂镜像做基线，并保留好。

1. 安装工具
  python -m pip install -r requirements.txt
  python app.py
Windows 也可以直接双击 run.bat。

2. 打开镜像
GUI 点“打开镜像”，选择 logo_a.img。
左侧会列出 6 段，右侧是 logo1/logo2 里的图片列表。

3. 选第一屏
左侧选 logo1，右侧选第 0 张。
可以点“导出所选 PNG”先确认这一帧就是开机第一屏。

4. 导入图片
准备一张 1272×2800 的 PNG，点“替换所选图片”。
尺寸必须完全一致，否则会拒绝。
透明 PNG 会先合成到黑底，再写入 BGRA8888。

5. 选择模式
· 普通换图：保持“超预算时自动降色”，不勾扩容；
· 预算不够：勾“腾空间”，同段另外两帧会变成纯色；
· 全彩大图：勾“扩容模式”，填写 logo 段总大小，例如 1 MB。

6. 构建
点“构建镜像”，保存为 out.img。
弹窗会显示：压缩后大小 / 预算 / 色数。
扩容模式会额外提示 dsize、偏移和证书摘要变化。

7. 先做安全测试
点“生成分级测试套件”，会得到：
· 01_noop.img：与原厂逐字节一致，只验证刷写链路；
· 02_logo1_test.img：只改 logo1[0]，dsize/偏移不变；
· 04_logo1_free_test.img：验证腾空间路径；
· 03_logo2_82_test.img：只改 logo2[82]，用于区分是否全局鉴权。

建议顺序：01 → 02 → 04 → 03。
01 都开不了机，先查分区名和 slot，不要继续。

8. 扩容模式先小后大
先用一张纯色/文字测试图，扩容到 0.3 MB 左右，构建后刷 logo_b 验证：
  adb reboot bootloader
  fastboot flash logo_b test_relayout.img
  fastboot --set-active=b
  fastboot reboot
确认第一屏能显示、系统能走到内核后，再用真实图构建 1 MB 版本。

9. 正式刷入
  adb reboot bootloader
  fastboot getvar current-slot
  fastboot flash logo_a out.img
  fastboot reboot
当前是 b 槽就刷 logo_b。
出现 “partition size: 0 / skip avb footer” 是正常警告，实际会写入。

10. 校验
  adb root
  adb shell sha256sum /dev/block/by-name/logo_a
与电脑上的 out.img 哈希对比，一致才说明真的写进去了。

11. 回滚
  adb reboot bootloader
  fastboot flash logo_a logo_a.img
  fastboot reboot
如果 fastboot 进不去，用 BROM 回刷原厂。

【注意事项】
· 系统内 dd / 工具箱写活动槽 logo_a 会“假成功”，刷 logo 必须用 fastboot；
· 活动槽的 logo_a 在系统内可能只写进备用槽 logo_b，刷完一定校验哈希；
· A/B 机型先确认 current-slot，测试建议先刷 logo_b；
· 扩容模式只支持 logo1、只允许变大、上限 16 MB；
· cert2 摘要无法重签，不同机型/固件/安全状态可能拒绝；
· 安全模式预算很小，彩色图会被降色，这是预算限制，不是 bug；
· 其他分辨率机型：GUI 勾选“手动分辨率”填宽高，CLI 加 `--resolution 1240x2772`；工具不再自动猜分辨率；
· 不建议在没有 BROM 救砖能力时改 lk；
· 仅供个人设备定制与研究，刷机风险自负。

【开源】
Python + Tkinter + Pillow，GUI + CLI，MIT。
仓库里不含任何厂商镜像或证书。
GitHub：<填你的链接>

欢迎同机型或其它天玑机型测试反馈，尤其是解锁/回锁两种状态下的结果。
```
