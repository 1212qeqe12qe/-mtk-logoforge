# LogoForge（开屏锻造）

LogoForge 是一个修改 MTK（联发科）天玑机型 `logo` 分区开机第一屏的图形化工具，Python + Tkinter + Pillow 编写。

> 目前仅在一加 Ace 5 至尊版（PLC110 / 天玑 9400+ / MT6991 / Android 16）实机验证。
> 其它机型、其它固件请先完整备份，并按本文的验证阶梯自行测试。

> **AI 生成声明**：本项目的代码、GUI、CLI、文档与测试方案均由 AI 生成；实机刷写与验证由发布者完成。
> AI 生成内容可能存在错误，使用前请自行审阅并承担风险。

## 功能

- 解析 6 段 MKIMAGE 容器：`logo1 / cert1 / cert2 / logo2 / cert1 / cert2`
- 解析 `logo1`、`logo2` 内层的多图偏移表、zlib 流，导出 / 替换任意一帧
- **安全原位替换**：`dsize`、偏移、512B 头、证书全部不变，超预算自动降色
- **腾空间**：把同段其它帧压成纯色，提高目标帧的可用预算
- **扩容模式（实机验证）**：修改 `logo1` 的 `dsize`，后续 5 段整体后移，支持全彩大图
- cert2 摘要检查：OID `2.16.886.2454.2.1` / `2.16.886.2454.2.4`
- 构建后差异审计：安全模式下任何 payload 之外的字节变化都会被拒绝输出
- 分级测试镜像：01 原样 / 02 logo1 / 03 logo2 / 04 腾空间

## 测试环境

| 项目 | 值 |
|---|---|
| 机型 | 一加 Ace 5 至尊版（PLC110） |
| SoC | 天玑 9400+（MT6991） |
| 系统 | Android 16 / ColorOS 16 |
| 引导 | A/B，伪回锁，KernelSU |
| logo 分区 | 34,603,008 B（`0x2100000`） |
| 屏幕 | 1272 × 2800 |

## 工作原理

### 1. 外层容器

每个段 = 512 B 头 + 数据，下一段按 16 字节对齐：

| 偏移 | 字段 | 说明 |
|---|---|---|
| `0x00` | magic | `0x58881688` |
| `0x04` | dsize | 数据长度，不含 512 B 头和对齐填充 |
| `0x08` | name[32] | `logo1` / `cert1` / `cert2` / `logo2` |
| `0x28` | maddr | 加载地址，原样保留 |
| `0x2C` | mode | 原样保留 |
| `0x30` | ext_magic | `0x58891689` |
| `0x34` | hdr_size | `0x200` |
| `0x3C` | img_type | 普通图为 0，证书为 `0x2000000` / `0x2000002` |
| `0x40` | img_list_end | 仅最后一段 cert2 为 1 |
| `0x44` | align_size | 16 |

512 B 头剩余部分为 `0x00` / `0xFF` 填充，没有发现额外校验字段。

原厂布局：

```
logo1  0x000000   0x161a8
cert1  0x0163b0   0x006c5
cert2  0x016c80   0x003e3
logo2  0x017270   0x536f15
cert1  0x54e390   0x006c5
cert2  0x54ec60   0x003e3   (img_list_end=1)
```

### 2. 内层图片表

`logo1` / `logo2` 的 payload 不是裸图片，而是一张偏移表：

```
u32 count
u32 total          # 整个 payload 的长度
u32 data_offset    # 12 + (count-1)*4
u32 offsets[count-1]
zlib stream 0
zlib stream 1
...
```

每一条 zlib 流解压后是 **BGRA8888、自上而下、Alpha=0xFF** 的原始帧。
`logo1` 有 3 张 1272×2800；`logo2` 有 219 张，包含 1272×2800、1080×2412、54×74、42×42 等尺寸。

### 3. 证书

- `cert1`：根证书
- `cert2`：内容摘要证书
  - OID `2.16.886.2454.2.4` = **SHA-256(该段 512 B 头)**，已逐字节验证
  - OID `2.16.886.2454.2.1` = 32 字节镜像摘要，厂商自定义算法，无法用常见哈希复现

因此：

- 安全模式不改头，OID `.2.4` 仍然匹配；
- 只要改 payload，OID `.2.1` 必然失配；
- 扩容会改 `dsize`，OID `.2.4` 也会失配；
- 工具**不重签证书**，能否被设备接受取决于 LK 的 `img_auth_required` 与当前安全状态。

在本次测试机上，修改后的 payload 和扩容后的头部都被接受；不同固件不保证。

### 4. LK 侧行为

反汇编 `lk` 可以看到：

- 按名字在 `logo` 分区里找 `logo1` / `logo2`，顺序解析，`dsize + 0x200` 后按 16 字节对齐；
- `logo1` 有 16 MB 上限；
- 是否校验由 `img_auth_required(分区)` 决定，策略表里 `logo / logo_a / logo_b` 对应不同安全状态。

## 两种构建模式

### 安全原位替换（默认）

- 以原厂整份镜像为 `bytearray`，只覆盖目标帧所在的字节区间；
- 不足原 `dsize` 的部分补 `0x00`；
- 外层头、偏移、文件长度完全不变；
- `logo1[0]` 预算 27,640 B；勾选“腾空间”后约 62,774 B；
- 超预算自动降色（256 → 2 色）；彩色照片在这个预算下会被压成单色/双色。

### 扩容模式（Unsafe，实机验证）

- 只修改 `logo1` 的 `dsize`，后续 5 段整体后移，保持 16 字节对齐；
- 最后一段 cert2 的 `img_list_end=1` 保持不变；
- 证书段原样复制，不重签；
- 只允许变大，不能小于原 `dsize`；上限 16 MB（LK 对 `logo1` 的限制）；
- 1 MB 预算下可直接放入全彩 1272×2800 图（实测 710,915 B，未降色）；
- 刷入必须使用 `fastboot flash`，系统内 `dd` 会被静默忽略；
- 已在 `logo_b` 上先验证，再刷 `logo_a`。

## 实测记录

| 镜像 | 内容 | 结果 |
|---|---|---|
| 01 | 原样重打包 | 与原厂逐字节 100% 一致 |
| 02 | `logo1[0]` 换测试图，dsize/偏移不变 | 正常开机并显示 |
| 03 | `logo2[82]` 换测试图 | 正常开机 |
| 04 | `logo1` 腾空间路径 | 正常开机 |
| 06 | `logo1` 扩容 64 KB，`TEST-RL` | 正常显示，内核正常启动 |
| 07 | `logo1` 扩容到 1 MB，全彩图 | 正常显示，正常进系统 |

补充结论：

- 在伪回锁 + 系统内直接写活动槽 `logo_a` 时，`dd` 会“假成功”，读回仍是原内容；
- bootloader 下 `fastboot flash logo_a` / `logo_b` 可以正常写入；
- `partition size: 0 / skip avb footer` 警告是正常的，实际写入成功。

## Android 版（APK）

`android/` 是原生 Kotlin + Jetpack Compose 移植版，UI 基于 Material 3 Expressive（androidx / GitHub 开源），逻辑与 Python 版对齐：

- 解析六段容器、内层偏移表；帧缩略图按需解压，219 帧也不卡
- 安全原位替换、腾空间、扩容重排、构建后差异审计
- 自动降色（median cut）在手机端先抽行采样估算色数，避免反复全量压缩
- 导出直接写入公共 `Download` 目录，文件名保持 `.img`（不走 SAF，避免被系统改成 `.bin`）

```bash
cd android
./gradlew :app:assembleRelease
```

产物：`android/app/build/outputs/apk/release/app-release.apk`。

使用流程：打开 `logo_a.img` → 选 `logo1` 第 0 帧 → 选 PNG → 开始锻造 → 保存到 Download → `fastboot flash logo_a <文件>`。

## 使用

### 安装

```bash
python -m pip install -r requirements.txt
python app.py
```

Windows 可直接双击 `run.bat`。

### GUI

1. 打开 `logo_a.img`；
2. 左侧选 `logo1`，右侧选第 0 张（开机第一屏）；
3. “替换所选图片”，导入与目标帧同分辨率的 PNG（本机型为 1272×2800）；
4. 未知分辨率机型先勾选“手动分辨率”填写宽/高，再重新打开镜像；
5. 需要全彩大图时勾选“扩容模式”，填写 logo 段总大小（例如 1 MB）；
6. “构建镜像”；
7. 用 `fastboot` 刷入。

### CLI

```bash
# 安全原位替换
python -m logoforge.cli replace logo_a.img out.img logo1 0 my_logo.png

# 扩容到 1 MB
python -m logoforge.cli replace logo_a.img out.img logo1 0 my_logo.png --relayout --total-mb 1

# 查看结构
python -m logoforge.cli info logo_a.img

# 检查证书摘要
python -m logoforge.cli cert logo_a.img logo1

# 未知分辨率机型：手动指定屏幕宽高
python -m logoforge.cli info logo_a.img --resolution 1240x2772
python -m logoforge.cli replace logo_a.img out.img logo1 0 my_logo.png --resolution 1240x2772
```

### 其他分辨率机型

工具内置 `1272×2800`、`1080×2412`、`54×74`、`42×42` 四种已知帧；未知长度不再自动猜宽度，避免把 `1240×2772` 误判成 `720×4774`。

- GUI：勾选“手动分辨率”，填宽/高，重新打开镜像；
- CLI：加 `--resolution 1240x2772`；
- 手动分辨率只匹配 `宽×高×4` 的完整帧，电量切片等小图仍走已知表。

同分辨率、同 6 段结构的 MTK 机型可以参考，但仍需确认分区名、显示路径和证书策略，并先刷 `logo_b` 验证。

### 刷入

```bash
adb reboot bootloader
fastboot flash logo_a out.img
fastboot reboot
```

A/B 机型先确认槽位：

```bash
fastboot getvar current-slot
```

建议流程：

1. 保留原厂 `logo_a.img`；
2. 有条件时先刷 `logo_b` 验证；
3. 确认第一屏正常后再刷 `logo_a`；
4. 出问题用 `fastboot flash logo_a 原厂.img` 回刷；无法进 bootloader 时使用 BROM。

## 预算与彩色图

`logo1[0]` 的安全预算只有 27,640 B，而一帧原始数据是 1272×2800×4 = 14,246,400 B，约 0.06 bit/像素。

- 大面积纯色、少颜色、无渐变的设计可以放进安全预算；
- 照片、渐变、细节多的插画会被自动降色成单色/双色；
- 需要全彩时使用扩容模式（本次 1 MB 实测通过）；
- 扩容会改变 `dsize`，证书摘要无法重签，属于高风险操作，请先备份并准备 BROM。

## 注意事项

- 本项目不包含任何厂商固件、证书或提取出的镜像；
- 不同机型 / 不同固件 / 不同安全状态的 LK 行为可能不同，不要直接套用；
- 系统内写活动槽的 `logo` 分区可能被静默忽略，刷 logo 请认准 `fastboot`；
- 扩容模式只支持 `logo1`、只允许变大、上限 16 MB；已在本机验证，但不保证其它设备；刷前务必备份原厂镜像；
- 修改 `lk` 风险更高，不建议在没有 BROM 救砖能力时操作；
- 仅供个人设备定制与研究使用。

## 目录结构

```
app.py                 Tkinter GUI
run.bat                Windows 启动脚本
logoforge/
  container.py         外层 MKIMAGE 容器
  logopayload.py       内层图片表与 zlib 流
  imaging.py           BGRA 编解码、预算压缩、降色
  auth.py              cert2 摘要检查
  builder.py           安全构建 / 扩容构建 / 测试套件
  cli.py               命令行入口
requirements.txt
LICENSE
```

## 酷安发布文案

见 [COOLAPK.md](COOLAPK.md)，发布时替换文末的 GitHub 地址即可。

## 免责声明

刷机有风险，可能导致无法开机、数据丢失或需要 BROM 救砖。
使用本工具即表示你理解并自行承担全部后果。

## License

MIT
