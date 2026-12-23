# ZkPlay · 极越 01 适配项目

> 基线：用户提供的 `ZkPlay 0.4.6.apk`（`com.zkplay.zcar`，上游 versionCode `1307`）。
> 本仓库是独立的极越适配层与可复现补丁，不是 DiPlay 分支，也不使用 DiPlay 的包名、签名、更新源或构建产物。

## 先看结论与边界

- **已交付**：独立签名 APK、公开 GitHub 仓库与 Release、`SHA256SUMS.txt`、`update-manifest.json`、完整适配层源码与重新打包脚本；公开匿名回下载 APK、校验和清单、更新清单、源码归档四个附件全部 HTTP 200 且哈希一致。
- **延迟结论：未实车验证。** 没有极越 01 实车，也没有 iPhone，因此不能声称 ZkPlay 已比 DiPlay“明显更快”或已被用户实车接受。能确认的是：本次没有改动 ZkPlay 的 H.264/H.265 解码、低延迟解码器选择、Surface、音频输出、AAC/Opus 路径；新增代码不接入任何逐帧回调。
- **第 2、3 屏结论：静态与单测通过，OEM 实际准许范围未实车验证。** 所有原生是否接受 `setLaunchBounds(2160,0,6480,960)` 与 Window 参数，必须按[实车验收清单](docs/实车验收清单.md)确认。
- **小宇宙结论：Adapter-only，未实车验证。** 只声明 Adapter 的 `DISCOVER` / `PROTOCOL=1` / `CAPABILITIES=0`，没有声明 Playback、歌词、外观、诊断、生命周期、全屏或音频焦点能力。
- **上游完整源码未找到。** 可复核的公开上游 `shilapi/xcertplay` 是 GPL-3.0 的另一项目，不能冒充 ZkPlay 源码。本仓库公开的是针对指定输入 APK 的适配源码和补丁；输入 APK 的完整对应源码需向 ZkPlay 发布方取得。详见[上游调查](docs/上游调查与延迟基线.md)。

## 版本与校验

| 项目 | 值 |
|---|---|
| 包名 | `com.zkplay.zcar`（与原 ZkPlay 相同） |
| versionName | `0.4.6-jiyue01.1` |
| versionCode | `46001`（基线 1307） |
| APK | [`ZkPlay-JiYue01-0.4.6-jiyue01.1.apk`](dist/ZkPlay-JiYue01-0.4.6-jiyue01.1.apk) |
| 大小 | 12,040,411 字节 |
| APK SHA-256 | `6ee35bc2c40169942843bdd5c42f501254cd69015413d42fc1ee4ac6a29db323` |
| 签名 | APK Signature Scheme v2 + v3；RSA 3072；证书 `CN=ZkPlay JiYue 01 Community Build, OU=Independent Adaptation, O=Community, L=Local, ST=Local, C=CN` |
| 签名证书 SHA-256 | `2cbef0513787e64a91335b560b11656430dbfccc1b6358a3b52d5b3b4b08ba7d` |
| 架构 | 原包保留 `arm64-v8a` 与 `armeabi-v7a`；极越 64 位座舱适用 `arm64-v8a` |
| minSdk / targetSdk / compileSdk | 24 / 37 / 37 |
| 更新仓库 | <https://github.com/mengkai0930-hub/ZkPlay-JiYue01> |
| 已发布 Release（非草稿） | <https://github.com/mengkai0930-hub/ZkPlay-JiYue01/releases/tag/v0.4.6-jiyue01.1> |
| 公开回下载 | 匿名 HTTP 200；APK 12,040,411 B，SHA-256 与本地/`SHA256SUMS.txt`/GitHub digest 全一致；四个附件均 matches=true（[JSON](verification/public-release-download.json)） |

独立密钥保存在工作区 `zkplay-jiyue/signing/`，密码只在本地私有属性文件中；.gitignore/源码归档/Release 均不包含私钥、密码或任何 Token。后续版本必须继续使用这把 ZkPlay 专用密钥；它与 DiPlay 的密钥、证书、仓库均不同。由于签名不同，不能直接覆盖官方原签的 ZkPlay；首次安装需先自行备份，并仅卸载旧 ZkPlay，不能卸载 DiPlay 或清理其它应用。

## 实际改动

### 1. 第 2、3 屏窗口（不改媒体主链路）

- `JiYueGeometry` 是纯逻辑：6480×960 全画布固定返回 `(2160,0,6480,960)`；4320 逻辑画布直接填满；2160/2032/2183 等单窗只使用当前画布宽度，**不请求全局偏移、不越界**。
- `JiYueRuntime.applyActivityWindow()` 在 `DiPlayActivity` 和 `CarPlayHostActivity` 的 `onCreate/onResume` 设置**应用自身**顶层 Window 的 x/y/width/height/gravity，保留原 flags；不调用全屏标志、不隐藏状态栏/Dock、不改主驾 SR 或车辆信号。
- `OwnScreenStart.start()` 对投影宿主 `CarPlayHostActivity` / `SameTaskCarPlayHostActivity` 使用 `ActivityOptions.setLaunchBounds()`。若 OEM 拒绝，保留原异常回退路径，且 Activity 创建后会再次尝试安全参数。
- 只在窗口状态变化时打一条 `ZkPlayJiYue` 日志，无每帧日志、无重复缩放、无第二解码器、无中间纹理拷贝。画面仍由原 ZkPlay 的 VideoDecoder / AudioRenderer 直接输出。

### 2. Simo Companion SDK 1.2.1

- APK 注入路径按 SDK《反编译 APK 注入》只编译随包官方 `simo-companion-sdk-1.2.1.jar`，不导入第二个 SDK 变体、不复制 AIDL/常量，不带小宇宙 Host 私有类。
- `SimoAdapterService`：导出的 DISCOVER 锚点，进程单例；独立 `HandlerThread("zkplay-jiyue-simo")`；唯一 `AdapterClient`；缓存名 `zkplay_jiyue_simo_adapter_v1`。
- `CAPABILITIES=0`，不处理 policy/diagnostics（因为未声明），误收 lifecycle 时回 `DENIED/unsupported_command`；不声明 `ADAPT_FULLSCREEN`，因此不会把 SDK 的 FullscreenController 误当作多屏控制器。
- 未声明播放、歌词、媒体按钮、前台媒体服务，不注册媒体会话，不申请/释放 AudioFocus，不新增音频路由。未实现的小宇宙联动明确为未实现，而不是假能力。

### 3. 手动更新中心

- 新增启动图标 **“ZkPlay 极越01 更新”**（`JiYueUpdateActivity`），位于原 ZkPlay 同一个 APK 内；不自动发请求，只有点按钮才动作。
- `检查更新` → GitHub 公共 `releases/latest` → 读取 Release 的 `update-manifest.json` → 仅比较 `versionCode`；不登录、无 Token 输入框。
- `下载更新` → Release APK 资产，限制 64 MiB，下载到 `cache/update/<apkName>`；完成后同时核对 `update-manifest.json` 的 SHA-256 与 `SHA256SUMS.txt` 精确文件名条目的 SHA-256，再实算文件摘要；任何一项不符立即删除且不交安装器。
- `安装` 前用 Android `PackageManager` 预检：解析 APK、包名必须 `com.zkplay.zcar`、实际 versionCode 与清单一致且严格大于已安装值、APK 签名证书摘要与已安装版本一致。通过后由私有只读 `JiYueUpdateProvider` 授予临时 URI，交给 Android 系统安装器确认覆盖安装；不静默安装、不自动卸载。
- 原 ZkPlay 自带的在线更新入口已停用：`UpdateReleaseLookup.latest()` 直接返回 null；`UpdateAvailability.backgroundChecksEnabled()` 固定 false，保存开关为 no-op；中英文界面把旧入口标明“已停用”。因此不会从 DiPlay 或 ZkPlay 官方服务器拉 APK。
- 授权发布仅在电脑端通过已授权的 GitHub Connector 会话内存令牌完成；令牌不落 APK、源码、Release、日志。

## 文件与可复现性

```text
adaptation/src/com/zkplay/jiyue/   适配层 Java 源码（窗口、SDK、更新器、provider）
tests/                            主机侧纯逻辑断言
tooling/apply_smali_patches.py    对原始 core dex 反汇编结果的精确锚点补丁
tooling/rebuild_bundle.py         重打 core 模块与 bootstrap bundle，更新文件哈希
tooling/publish_release.py        电脑端 GitHub 源码/Release 发布及公开回下载校验
docs/                             上游/延迟基线、实车验收、持续发版
verification/                     真实执行记录与报告
dist/                             已签名 APK、SHA256SUMS、更新清单、源码归档
```

构建流程和五处 smali 改动见[发布与后续更新](docs/发布与后续更新.md)。关键原则：原始 APK SHA-256 必须为 `9ae9f79e86cab9da87c4ef4f1d4181856f498d2a370c93015fe0014b2fbd0db4`；所有补丁锚点必须恰好命中一次，否则构建失败，不产出半成品。`docs`/`verification` 中数值为本轮实际构建与测试结果。

## 测试摘要

- 主机纯逻辑：**22/22** 断言通过（几何目标、单窗回退、校验和解析、路径穿越拒绝、更新 URL 仅限本仓库）。
- 静态 APK：`apksigner` v2/v3 通过；`aapt2`/`apkanalyzer` 包名、versionName/versionCode、SDK、权限、启动 Activity 检查通过；三 DEX 可解析；Simo Adapter 元数据与更新组件已合并。
- 内嵌模块：`classes3.dex` 被注入，patched core dex 在 bundle 中的 SHA-256 与清单一致，audio/video/vehicle 模块为原字节。
- 公开 Release：`draft=false`、`prerelease=false`；GitHub Release API 对 APK 返回 digest `sha256:6ee35bc2…db323`，匿名下载实算相同；`update-manifest.json` 的包名、versionCode、大小、SHA 与最终 APK/车机更新器读取路径一致。
- **未通过/未执行**：无 ADB 设备、无 emulator 二进制、无 Robolectric 运行环境；因此没有把主机测试写成模拟器/实车通过，也没有完整上游私有测试套件可运行。详见[适配验证报告](verification/适配验证报告.md)。

许可证：适配层源码按 GPL-3.0-or-later 提供，见 [`LICENSE-GPL-3.0.txt`](LICENSE-GPL-3.0.txt)。原 APK 内“关于”文案声明 Receiver 基于 xcertplay（GPL-3.0）、界面遵循 DiAuto 设计（AGPL-3.0）；本仓库不改变、不删除这些声明，也不把 xcertplay/DiAuto 的代码冒充为 ZkPlay 源码。
