# JoyeePlayer

纯离线、轻量且以文件夹为核心的 Android 无损音乐播放器。支持 APE / FLAC / WAV / AIFF / ALAC / WV / TTA / DSF / DFF / DTS / MPC / WMA / MP3 / M4A / OGG / OPUS 等格式，且始终不申请联网权限。

JoyeePlayer is a lightweight, fully offline Android music player focused on local folder browsing. It supports lossless and common audio formats including APE, FLAC, WAV, AIFF, ALAC, WV, TTA, DSF, DFF, DTS, MPC, WMA, MP3, M4A, OGG, and OPUS.
English documentation: [README_EN.md](README_EN.md)

## 功能特性

当前版本：**v1.5.3**

- **本地音乐播放**：通过精简版 FFmpeg 7.1 原生音频引擎解码 APE、FLAC、WAV、AIFF、ALAC、WV、TTA、DSF/DFF、DTS、MPC、WMA、MP3、M4A、OGG、OPUS 等格式。基于 AndroidX Media3 后台播放，支持断点续播、列表循环、随机播放、单曲循环、顺序播放，以及耳机/蓝牙媒体按键。
- **文件夹优先浏览**：直接浏览本地目录，无需先建立完整曲库。支持目录排序、封面缩略图、递归搜索和收藏目录；递归展开最多 8 层子目录，按目录分组保序，并可自动展开 CUE 分轨、隐藏对应整轨文件和过滤小于 `256 KB` 的文件。
- **播放列表与队列**：支持当前播放队列和多个自定义歌单。歌曲可按文件夹、歌手或专辑浏览；支持长按多选、跨分组选择、批量添加到队列或歌单，以及快速定位当前播放曲目。
- **CUE 与歌词**：支持 UTF-8、UTF-16、GB18030 等编码的 CUE 文件解析，可按曲目起止时间精确分轨播放；支持外挂 `.lrc` 和音频内嵌歌词，歌词可随播放滚动并点击跳转。
- **播放界面与系统控制**：提供专辑封面、曲目信息、音频技术属性、歌词视图和自定义进度条。通知栏及锁屏媒体卡片显示播放状态与封面；可设置立即休眠或息屏后开始倒计时。
- **多语言界面**：支持简体中文、英语或跟随系统语言，可在右上角菜单的「语言」选项中切换；选择会自动保存。
- **性能与数据**：针对长时间无损整轨播放配置 Media3 缓冲和背压控制；使用 SQLite WAL 持久化歌单、收藏目录和曲目元数据，减少重复扫描与探测。封面缓存按内存预算管理。
- **隐私与诊断**：应用不申请 `INTERNET` 权限，音乐和播放数据仅在本地处理；可记录会话诊断和崩溃信息，便于排查问题。CI 构建会检查 APK 未包含网络权限。

## 项目结构与架构

项目采用单模块 Gradle 结构（`:app`），主要代码位于 `app/src/main/java/com/joyee/player/`：

- `ui/`：Jetpack Compose 界面，包括文件夹浏览、播放列表、正在播放页、底部播放栏和各类弹窗。
- `player/`：Media3 播放服务、播放器控制器、播放状态、FFmpeg 数据提取器和休眠定时器。
- `storage/`：本地音频/CUE 文件扫描、元数据探测与封面缓存。
- `data/`：SQLite 数据库、播放列表仓库和偏好设置。
- `cue/`、`lyrics/`：CUE 分轨解析与歌词加载。
- `model/`：曲目数据模型。
- `nativebridge/`：Kotlin 到原生音频解码器的 JNI 桥接。
- `debug/`、`effects/`：诊断日志与音效扩展接口。

原生 C++/JNI 实现位于 `app/src/main/cpp/`，FFmpeg Android 交叉编译脚本位于 `native/ffmpeg-build/build_android.sh`。构建与发布工作流位于 `.github/workflows/build-apk.yml`。

播放数据流大致如下：

```text
文件夹浏览 / 播放列表
        |
        v
PlayerControllerManager
        |
        v
Media3 MediaController
        |
        v
JoyeePlaybackService / ExoPlayer
        |
        v
FfmpegProgressiveMediaExtractor
        |
        v
AudioDecoderBridge / JNI
        |
        v
FFmpeg 原生音频解码
```

应用通过 Media3 管理后台播放、媒体会话和系统媒体控件；原生 FFmpeg 负责本地文件解码并输出 PCM 音频。

## 构建要求

- Android 8.0 或更高版本（`minSdk = 26`）
- JDK 17、Android SDK Platform 35
- Android NDK `27.2.12479018`、CMake `3.22.1`
- Gradle `8.11.1`
- Linux x86_64 环境用于运行当前 FFmpeg 交叉编译脚本
- 应用当前仅构建 `arm64-v8a`

构建号根据 Git 提交总数生成，因此需要完整 Git 历史（不能使用浅克隆）。仓库目前没有 Gradle Wrapper；本地构建需先安装 Gradle，并正确配置 Android SDK/NDK。

先设置 `ANDROID_NDK_HOME` 并构建 FFmpeg 静态库。脚本会在缺少 FFmpeg 源码时自动下载 FFmpeg 7.1：

```bash
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/27.2.12479018"
bash native/ffmpeg-build/build_android.sh
```

然后从仓库根目录构建 APK：

```bash
gradle assembleDebug
```

Debug APK 输出路径：

```text
app/build/outputs/apk/debug/app-debug.apk
```

同时构建 Debug 和 Release 版本：

```bash
gradle assembleDebug assembleRelease
```

未配置正式签名环境变量时，Release 构建会回退使用 Debug 签名。CI 会构建两个版本，并通过 `aapt2` 验证 APK 未声明 `INTERNET` 权限。

## 主要入口与推荐阅读顺序

主要入口文件：

- `app/src/main/AndroidManifest.xml`：声明启动 Activity、后台播放 Service 及权限。
- `app/src/main/java/com/joyee/player/MainActivity.kt`：应用初始化、权限处理和 Compose UI 启动。
- `app/src/main/java/com/joyee/player/ui/JoyeePlayerApp.kt`：顶层界面协调器，管理文件夹、播放列表和正在播放三个页面。
- `app/src/main/java/com/joyee/player/player/PlayerControllerManager.kt`：连接 UI 与 Media3 控制器，管理队列和播放状态。
- `app/src/main/java/com/joyee/player/player/JoyeePlaybackService.kt`：后台播放服务、ExoPlayer 与媒体会话。
- `app/src/main/java/com/joyee/player/nativebridge/AudioDecoderBridge.kt` 和 `app/src/main/cpp/joyee_audio_jni.cpp`：Kotlin/JNI 与 FFmpeg 解码实现。
- `app/src/main/java/com/joyee/player/storage/AudioFileScanner.kt`：目录扫描、曲目探测和封面缓存。
- `app/src/main/java/com/joyee/player/data/JoyeeDatabaseHelper.kt`：SQLite 表结构与持久化。

建议按以下顺序阅读：

1. 本 README：了解功能与项目概况。
2. `docs/ARCHITECTURE.md`：了解整体分层、核心模块和数据流。
3. `AndroidManifest.xml`、`MainActivity.kt`、`JoyeePlayerApp.kt`：跟进应用启动与界面初始化。
4. `PlayerControllerManager.kt`、`JoyeePlaybackService.kt`：理解播放控制和后台播放。
5. `AudioDecoderBridge.kt`、`joyee_audio_jni.cpp`：了解原生解码调用链。
6. `AudioFileScanner.kt`、`JoyeeDatabaseHelper.kt`：了解文件发现、元数据和持久化。

## 设计文档

- `docs/ARCHITECTURE.md`：软件总体架构、核心模块设计与数据流说明
