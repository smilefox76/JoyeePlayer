# JoyeePlayer 设计与架构说明

> 版本基准：`v1.5.1`（`versionCode = 4`, `versionName = 0.5.1-v1.5.1`）  
> 目标平台：Android 8.0+（`minSdk = 26`, `targetSdk = 35`, `arm64-v8a`，支持 Android 15 16KB 页对齐）

---

## 1. 设计目标与核心原则

JoyeePlayer 是一款**纯离线、轻量、文件夹优先**的 Android 本地无损音乐播放器，遵循以下核心约束：

1. **严格离线（零联网权限）**：`AndroidManifest.xml` 不声明 `INTERNET` 或任何网络状态权限，CI 构建阶段通过 `aapt2` 强制校验，确保所有数据仅在设备本地流转。
2. **文件夹优先，兼顾歌单管理**：无需耗时全盘建库即可直接按目录浏览与播放，同时提供多播放列表、收藏文件夹、递归搜索及按歌手/专辑分组视图。
3. **全格式无损解码**：内置精简纯音频 FFmpeg 7.1 静态库，覆盖 APE、FLAC、WAV、AIFF、ALAC、WV、TTA、DSF/DFF（DSD）、DTS、MPC、WMA、MP3、M4A、AAC、OGG、OPUS 等格式。
4. **轻量流畅与可维护性**：采用 Kotlin + Jetpack Compose + AndroidX Media3，通过异步限流探测、SQLite 元数据持久化缓存和缩略图降采样缓存保证低内存与丝滑滑动。

---

## 2. 总体分层架构

```text
+-----------------------------------------------------------------------+
|  UI 层 (Jetpack Compose + Material 3)                                 |
|  MainActivity -> JoyeePlayerApp (HorizontalPager 三栏)                |
|    ├── FolderBrowserTab   (文件夹浏览 / 排序 / CUE / 封面缩略图)      |
|    ├── PlaylistTab        (播放队列 / 自定义歌单 / 歌手&专辑分组)     |
|    ├── NowPlayingTab      (专辑封面 / 同步与纯文本歌词 / 属性查看)    |
|    └── PersistentPlayerBottomBar + Dialogs (搜索/定时/CUE/Debug)      |
+-----------------------------------+-----------------------------------+
                                    | StateFlow / 回调
+-----------------------------------v-----------------------------------+
|  控制与状态层                                                         |
|  ├── PlayerControllerManager (MediaController 封装 / 队列持久化/补齐) |
|  ├── PlaybackStateHolder     (UI 状态流 + 独立 250ms positionMs 流)   |
|  └── SleepTimerManager       (立即倒计时 / 锁屏后倒计时，绑定 Service)|
+-----------------------------------+-----------------------------------+
                                    | Media3 Session IPC
+-----------------------------------v-----------------------------------+
|  后台播放服务层 (AndroidX Media3)                                     |
|  ├── JoyeePlaybackService    (MediaSessionService / 通知栏&锁屏封面)  |
|  ├── ExoPlayer + DefaultMediaSourceFactory                            |
|  └── FfmpegAudioExtractor    (自定义 Media3 Extractor，输出 PCM 流)   |
+-----------------------------------+-----------------------------------+
                                    | JNI
+-----------------------------------v-----------------------------------+
|  原生解码与媒体探测层 (C++17 + FFmpeg 7.1 静态库)                     |
|  └── libjoyee_audio.so (joyee_audio_jni.cpp <-> AudioDecoderBridge)   |
|        ├── 流解码与重采样 (libavformat / libavcodec / libswresample)  |
|        ├── 音频规格与标签探测 (probeStreamInfo)                       |
|        └── 内嵌封面 & 内嵌歌词提取 (extractArtwork / extractLyrics)   |
+-----------------------------------+-----------------------------------+
                                    |
+-----------------------------------v-----------------------------------+
|  数据与存储层                                                         |
|  ├── AudioFileScanner        (目录扫描 / 限流批量探测 / 缩略图缓存)   |
|  ├── CueParser               (多编码 CUE 解析与音轨切分)              |
|  ├── LrcLyricProvider        (外挂 .lrc + 内嵌歌词 + 纯文本兜底)      |
|  ├── JoyeeDatabaseHelper v2  (SQLite WAL: 歌单 / 收藏 / 元数据缓存)   |
|  └── PreferencesStore        (上次目录 / 断点续播 / 播放模式 / 排序)  |
+-----------------------------------------------------------------------+
```

---

## 3. 核心模块详解

### 3.1 原生音频引擎（`native/` & `app/src/main/cpp/`）

- **精简编译**：`native/ffmpeg-build/build_android.sh` 从 FFmpeg 7.1 源码交叉编译纯音频静态库（`libavformat.a`、`libavcodec.a`、`libswresample.a`、`libavutil.a`），关闭视频编解码器、滤镜及网络协议以控制包体积。
- **Android 15 16KB 页对齐**：`CMakeLists.txt` 链接参数开启 `-Wl,-z,max-page-size=16384`，并通过 `-Wl,-Bsymbolic -Wl,--exclude-libs,ALL` 解决 arm64 NEON 静态库重定位问题。
- **线程安全与 JNI 稳定**：
  - 每个解码会话独立持有 `DecoderSession`（`AVFormatContext` / `AVCodecContext` / `SwrContext`），全局错误信息受 `std::mutex` 保护，支持前台播放与后台元数据探测并发执行。
  - 统一输出标准 `S16LE` PCM 流（通过 `libswresample` 转换高位深或 DSD 采样格式），并按精确 PTS 上报给 ExoPlayer。
  - 标签字符串通过 `jbyteArray` 经 `java.lang.String(byte[])` 构造，避免 4 字节 Emoji 或旧版 GBK 标签触发 ART `NewStringUTF` 崩溃。
  - 提供独立轻量接口 `nativeExtractArtwork` 与 `nativeExtractLyrics`（遍历容器及流 `AVDictionary`，兼容 ID3v2 `USLT`/`lyrics-*`、FLAC/APE `LYRICS`、M4A `©lyr` 等）。

### 3.2 Media3 播放管线（`com.joyee.player.player`）

- **`FfmpegAudioExtractor`**：实现 Media3 `Extractor` 接口，绕过系统自带解码器限制，直接从 `AudioDecoderBridge` 拉取 PCM 数据并喂给 `ExoPlayer` 音频渲染器。对于 CUE 分轨曲目，保留 CUE 标题/歌手/专辑信息，仅补齐真实音频采样率/位深/码率，并利用 Media3 `MediaItem.ClippingConfiguration` 实现精确起止时间裁剪播放。
- **`JoyeePlaybackService`**：继承 `MediaSessionService`，负责前台服务保活、音频焦点管理（`handleAudioFocus = true`）、耳机拔出自动暂停（`handleAudioBecomingNoisy = true`）、锁屏/蓝牙媒体按键响应与自定义 `ACTION_EXIT` 彻底退出。
  - **通知栏与锁屏封面**：在 `onMediaItemTransition` 与 `STATE_READY` 阶段，于 `serviceScope` 内异步提取并压缩当前曲目封面（最大边 512px JPEG），通过 `exoPlayer.replaceMediaItem` 原地更新 `MediaMetadata.artworkData`，实现不断音刷新系统媒体卡片与锁屏封面。
- **`PlayerControllerManager`**：连接 `MediaController`，统一管理队列操作（播放、追加、跳转、上下移、移除）、播放模式切换（列表循环/随机/单曲循环/顺序播放）、断点进度持久化以及队列后台元数据补齐。
- **`SleepTimerManager`**：服务托管的单例定时器，绑定在 `JoyeePlaybackService` 生命周期上（不随 Activity 重建失效），支持**立即倒计时**与**监听 `ACTION_SCREEN_OFF` 广播的息屏后倒计时**两种模式。

### 3.3 数据持久化与异步缓存体系（`com.joyee.player.data` & `storage`）

- **SQLite 数据库（`JoyeeDatabaseHelper`, DB v2, WAL 模式）**：
  - `playlists` & `playlist_tracks`：`id = 0` 保留为当前播放队列，其余为自定义歌单，建有 `sort_order`、`artist`、`album` 索引。
  - `favorite_folders`：收藏目录路径与显示名。
  - `track_metadata_cache`：以 `file_path` 为主键、校验 `last_modified` 时间戳的持久化元数据缓存表，存储标题、歌手、专辑、时长、编码、采样率、声道、位深与码率。启用 WAL（Write-Ahead Logging）模式保证后台批量写入不阻塞前台读取。
- **异步限流探测与封面缓存（`AudioFileScanner`）**：
  - 目录打开或歌单加载时，先单次批量查询 `track_metadata_cache` 立即渲染已有标签；对未命中项在 `limitedParallelism(2)` 的后台调度器上分批调用 `probeStreamInfo` 并写入缓存，切目录或切歌单时自动取消旧协程。
  - 封面缩略图采用 `LruCache<String, Bitmap>(96)` 降采样缓存（目标尺寸 `112px`）+ 同目录 `cover.jpg/folder.jpg` 共享路径缓存 + 无封面负缓存（`noThumbPaths`），保证专辑列表滑动流畅且内存占用极低。

### 3.4 CUE 分轨与歌词系统（`cue` & `lyrics`）

- **`CueParser`**：自动检测 UTF-8 / UTF-16 / GB18030 编码，并支持在 `CueSheetDialog` 中手动切换（UTF-8 / GB18030 / Big5 / Shift_JIS / UTF-16）；智能匹配 `FILE` 指令对应的同目录音频文件（含后缀容错），按 `INDEX 01` 生成带 `startMs`/`endMs` 的分轨 `TrackItem` 列表。
- **`LrcLyricProvider`**：按**同目录外挂 `.lrc`（不区分大小写）→ FFmpeg 音频内嵌歌词**顺序加载，自动兼容 UTF-8 与 GB18030；解析 `[mm:ss.xx]` 同步时间戳并支持点击跳转，若无时间戳则自动降级为可自由滚动的纯文本歌词视图。

### 3.5 UI 架构与渲染优化（`com.joyee.player.ui`）

- **高频状态隔离**：`PlaybackStateHolder` 将 250ms 轮询的 `positionMs` 拆分为独立 `StateFlow<Long>`，仅由底部进度条与歌词组件订阅，避免列表页在播放期间发生高频重组。
- **克制的列表信息展示**：
  - 文件夹列表与播放队列统一采用 `TrackThumbnail` + 双行布局；
  - 非播放行静止截断显示 `歌手 · 专辑`（未解析时显示文件大小），仅当前正在播放行启用 `basicMarquee` 横向滚动并展示完整音频规格（`歌手 · 专辑 · 采样率/位深 · 码率`）。
- **可裁剪调试台**：通过 `BuildConfig.ENABLE_DEBUG_CONSOLE` 独立控制屏幕内 `DebugConsoleDialog` 与底部日志条，正式发版设为 `false` 即可由 R8 完整裁剪。

---

## 4. 关键目录结构

```text
JoyeePlayer/
├── .github/workflows/build-apk.yml     # 云端编译 FFmpeg 缓存、构建 Debug/Release APK 与无网权限校验
├── native/ffmpeg-build/                # FFmpeg 7.1 Android arm64-v8a 纯音频编译脚本
├── docs/ARCHITECTURE.md                # 本文档
└── app/src/main/
    ├── cpp/                            # CMakeLists.txt 与 joyee_audio_jni.cpp
    └── java/com/joyee/player/
        ├── cue/                        # CUE 解析器
        ├── data/                       # SQLite 数据库、PlaylistRepository、PreferencesStore
        ├── debug/                      # 应用内环形日志缓存 DebugLogger
        ├── effects/                    # AudioEffectController 音效扩展预留接口
        ├── lyrics/                     # LyricProvider 接口与 LrcLyricProvider
        ├── model/                      # 统一 TrackItem 数据模型
        ├── nativebridge/               # JNI 桥接 AudioDecoderBridge
        ├── player/                     # Media3 Service、Extractor、Controller、StateHolder、SleepTimer
        ├── storage/                    # AudioFileScanner 目录扫描、缩略图与批量元数据探测
        └── ui/                         # Compose 三栏主界面、缩略图组件及各类弹窗
```

---

## 5. 构建与质量保障

- **CI 流水线**：推送至 `main` 后由 GitHub Actions 自动执行：
  1. 命中或编译缓存 FFmpeg 7.1 静态库；
  2. 同时构建 `app-debug.apk` 与开启 R8 压缩的 `app-release.apk`；
  3. 使用 Android Build-Tools `aapt2 dump permissions` 校验两个 APK 均不包含 `android.permission.INTERNET`；
  4. 归档上传构建产物。
- **扩展预留**：`LyricProvider`（支持后续接入更多歌词格式）、`AudioEffectController`（已通过 `AnalyticsListener.onAudioSessionIdChanged` 挂载至 `ExoPlayer` 会话，便于后续接入 10 段均衡器与 ReplayGain）。
