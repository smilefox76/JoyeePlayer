# JoyeePlayer

纯离线、小巧、文件夹优先的 Android 无损音乐播放器（支持 APE / FLAC / WAV / AIFF / ALAC / WV / TTA / DSF / DFF 等格式，绝不申请联网权限）。

## 当前进度：Phase 0（脚手架与云端构建闭环）

- [x] Kotlin + Jetpack Compose + Media3 工程骨架（`minSdk = 26`, `targetSdk = 35`）
- [x] 严格无 `INTERNET` 权限（CI 自动用 `aapt2` 校验）
- [x] 精简纯音频 FFmpeg 7.1 交叉编译脚本（`arm64-v8a`，支持 Android 15 16KB 页对齐）
- [x] JNI 桥接与真机自检页（验证 `libjoyee_audio.so` 及 APE/FLAC/WV/DSD 解码器就绪）
- [x] GitHub Actions 自动缓存 FFmpeg 并构建 Debug APK

## 云端构建与安装测试

1. 将本仓库推送到你的 GitHub 私有仓库 `JoyeePlayer` 的 `main` 分支。
2. 打开 GitHub 仓库的 **Actions** 页面，等待 `Build JoyeePlayer APK` 完成（首次因需编译 FFmpeg 约耗时 4~6 分钟；后续命中缓存约 1~2 分钟）。
3. 在构建结果的 **Artifacts** 中下载 `JoyeePlayer-debug-apk`，解压出 `app-debug.apk` 安装到手机即可验证 Phase 0 自检项。

## 规划文档

- `docs/offline-lossless-player-plan.md`：技术架构与分阶段 Roadmap
- `docs/offline-lossless-player-features.md`：原版界面解析、功能清单与 v1.0 预留接口
