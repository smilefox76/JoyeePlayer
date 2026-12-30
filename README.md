# JoyeePlayer

纯离线、小巧、文件夹优先的 Android 无损音乐播放器（支持 APE / FLAC / WAV / AIFF / ALAC / WV / TTA / DSF / DFF / DTS / MPC / WMA / MP3 / M4A / OGG / OPUS 等格式，严格不申请联网权限）。

## 当前版本：v1.5.1

- **核心播放**：精简纯音频 FFmpeg 7.1 原生解码（`arm64-v8a`，Android 15 16KB 页对齐）+ AndroidX Media3 后台服务，支持断点续播、蓝牙线控与通知栏/锁屏封面显示。
- **浏览与管理**：文件夹优先浏览、封面缩略图、排序切换、收藏目录、递归搜索、多播放列表管理、按歌手/专辑分组视图（SQLite WAL 元数据缓存自动补齐）。
- **无损进阶**：多编码 CUE 整轨解析与精确分轨播放、音轨技术属性查看、外挂 `.lrc` 与音频内嵌歌词（含纯文本兜底）、立即/息屏后双模式睡眠定时。
- **隐私保障**：严格零 `INTERNET` 权限，CI 构建自动通过 `aapt2` 校验。

## 云端构建

1. 推送代码至 GitHub 仓库的 `main` 分支，自动触发 `.github/workflows/build-apk.yml`。
2. 在 **Actions → Artifacts** 中下载 `JoyeePlayer-release-apk`（或 `JoyeePlayer-debug-apk`）安装测试。

## 设计文档

- `docs/ARCHITECTURE.md`：软件总体架构、核心模块设计与数据流说明
