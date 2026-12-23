# ZkPlay 极越01 0.4.6-jiyue01.1

首个独立 ZkPlay 极越 01 适配构建，基于用户提供的 ZkPlay 0.4.6（包名 `com.zkplay.zcar`，上游 versionCode 1307，SHA-256 `9ae9f79e…bd0db4`）。

## 本版内容

- **第 2、3 屏窗口**：全 6480×960 画布时请求原生窗口 `x=2160..6480`，保留顶/底系统区域与完整高度，不强制全屏；只获得 2160/2032/2183 单窗时安全留在当前画布。仅改应用自身 Window/启动 bounds，不改音视频解码主链路、不增逐帧日志或转码。
- **小宇宙 Companion SDK 1.2.1**：只做真实的 Adapter-only 协作者发现，`CAPABILITIES=0`；不声明播放/歌词/主题/诊断/生命周期/全屏，不注册媒体会话、不抢音频焦点。未实现联动明确未声明。
- **手动更新中心**：同 APK 新增“ZkPlay 极越01 更新”。只在你点击后检查公开 GitHub Release、下载、双重 SHA-256 校验、APK 包名/签名证书/versionCode 预检，再交 Android 系统安装器确认。无 GitHub 登录或 Token 输入。原版后台/在线更新入口已停用，绝不从 DiPlay 或 ZkPlay 官方旧源取包。
- **独立新签名**：证书 SHA-256 `2cbef0513787e64a91335b560b11656430dbfccc1b6358a3b52d5b3b4b08ba7d`，RSA 3072。以后更新必须同签名且 versionCode 递增。

## 验证与未验证

主机 22/22 纯逻辑断言、aapt2/apkanalyzer 清单、DEX/模块哈希、apksigner v2+v3 均通过；公开 Release 将匿名回下载核验全部附件（结果随维护者电脑验证记录）。

**未实车验证**：没有极越 01 实车/iPhone，没有宣称比 DiPlay 明显更快、OEM 一定接受两屏 bounds、小宇宙实车可见或车机内更新闭环已跑通。请按仓库 `docs/实车验收清单.md` 在 P 挡安全环境自测并反馈截图/log。

## 校验

以 Release 的 `SHA256SUMS.txt` 和 `update-manifest.json` 为准。适配源码与可复现补丁见附件 `*-adapter-source.zip`；完整上游 ZkPlay 源码未在公开渠道找到，本归档不是上游完整源码。
