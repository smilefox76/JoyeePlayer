# JoyeePlayer

纯离线、小巧、文件夹优先的 Android 无损音乐播放器（支持 APE / FLAC / WAV / AIFF / ALAC / WV / TTA / DSF / DFF / DTS / MPC / WMA / MP3 / M4A / OGG / OPUS 等格式，严格不申请联网权限）。

## 当前版本：v1.5.2

- **核心播放**：精简纯音频 FFmpeg 7.1 原生解码（`arm64-v8a`，Android 15 16KB 页对齐）+ AndroidX Media3 `ProgressiveMediaExtractor` 后台服务（含 `DefaultLoadControl` 8MB/30s 背压流控，支持超长无损整轨专辑稳定播放），支持断点续播、蓝牙线控与通知栏/锁屏封面显示。
- **浏览与管理**：文件夹优先浏览、封面缩略图、长按歌曲进入多选并批量添加到队列或自定义歌单、排序切换、收藏目录、递归搜索、多播放列表管理、按歌手/专辑分组视图（SQLite WAL 元数据缓存自动补齐），以及 `⋮` 菜单「转到当前播放」智能居中定位。
- **播放与界面体验**：极简透明底部播放栏与细巧自定义进度条（下方展示当前曲目缩略图与专辑/歌手信息）；正在播放页封面下方平滑居中滚动歌词（支持外挂 `.lrc` 与音频内嵌歌词及点击跳转）；支持全局 4 档字体大小调节（0.9x ~ 1.2x）与内置使用帮助。
- **无损进阶**：多编码 CUE 整轨解析与精确分轨播放、音轨技术属性查看、立即/息屏后双模式睡眠定时、持久化崩溃与会话诊断日志。
- **隐私保障**：严格零 `INTERNET` 权限，CI 构建自动通过 `aapt2` 校验。

## 云端构建与持久化签名

1. 推送代码至 GitHub 仓库的 `main` 分支，自动触发 `.github/workflows/build-apk.yml`。
2. 如需 Release APK 支持长期直接覆盖安装（不丢歌单与设置），在仓库 **Settings → Secrets and variables → Actions → Repository secrets** 中配置 4 个 Secret：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`（同时支持 `.p12` / `.jks`，未配置时自动回退为 debug 签名）。
3. 构建完成后在 **Actions → Artifacts** 中下载 `JoyeePlayer-<版本号>-release-apk`（或 `-debug-apk`），版本号形如 `1.5.2.35`，末位为随每次提交自动递增的 build 号，下载后安装使用；CI 日志会自动打印 `apksigner` 证书指纹便于核对。

## 设计文档

- `docs/ARCHITECTURE.md`：软件总体架构、核心模块设计与数据流说明
