# JoyeePlayer 设计与架构说明

> 版本基准：`v1.5.3`（`versionName = 1.5.3.<build>`，`versionCode = <build>`，`<build>` 为 Git 提交总数，每次提交自动递增）
>
> 目标平台：Android 8.0+（`minSdk = 26`, `targetSdk = 35`, `arm64-v8a`，支持 Android 15 16KB 页对齐）

---

## 1. 设计目标与核心原则

JoyeePlayer 是一款**纯离线、轻量、文件夹优先**的 Android 本地无损音乐播放器，遵循以下核心约束：

1. **严格离线（零联网权限）**：`AndroidManifest.xml` 不声明 `INTERNET` 或任何网络状态权限，CI 构建阶段通过 `aapt2` 强制校验，确保所有数据仅在设备本地流转。
2. **文件夹优先，兼顾歌单管理**：无需耗时全盘建库即可直接按目录浏览与播放，支持一键递归展开子目录曲目（自动展开 CUE 分轨去重整轨、过滤小体积杂音文件），同时提供长按多选批量加歌单、多播放列表、收藏文件夹、递归搜索、按歌手/专辑分组视图及按当前页智能居中定位。
3. **全格式无损解码与内存安全**：内置精简纯音频 FFmpeg 7.1 静态库，覆盖 APE、FLAC、WAV、AIFF、ALAC、WV、TTA、DSF/DFF（DSD）、DTS、MPC、WMA、MP3、M4A、AAC、OGG、OPUS 等格式；通过 Media3 背压流控与按字节预算的图像缓存确保超长整轨无损专辑播放不 OOM。
4. **轻量流畅与可维护性**：采用 Kotlin + Jetpack Compose + AndroidX Media3，UI 按职责拆分为独立模块，结合异步限流探测、SQLite WAL 元数据缓存和流式降采样封面缓存保证低内存与丝滑滑动。

---

## 2. 总体分层架构

```text
+-----------------------------------------------------------------------+
|  UI 层 (Jetpack Compose + Material 3 + 全局 4 档字体缩放)             |
|  MainActivity -> JoyeePlayerApp (顶部栏 / 菜单 / HorizontalPager)     |
|    ├── FolderBrowserTab   (文件夹浏览 / 排序 / CUE / 长按多选)        |
|    ├── PlaylistTab        (播放队列 / 自定义歌单 / 歌手&专辑分组)     |
|    ├── NowPlayingTab      (专辑封面 / 平滑居中滚动歌词 / 属性查看)    |
|    ├── PlayerBottomBar    (透明底栏 / SlimSeekBar / 当前曲目条)       |
|    └── AppDialogs + 专项弹窗 (收藏 / 字体 / 帮助 / 搜索 / 定时 / CUE) |
+-----------------------------------+-----------------------------------+
                                    | StateFlow / 回调
+-----------------------------------v-----------------------------------+
|  控制与状态层                                                         |
|  ├── PlayerControllerManager (MediaController / 串行化队列持久化)     |
|  ├── PlaybackStateHolder     (UI 状态流 + 独立 250ms positionMs 流)   |
|  └── SleepTimerManager       (立即倒计时 / 锁屏后倒计时，绑定 Service)|
+-----------------------------------+-----------------------------------+
                                    | Media3 Session IPC
+-----------------------------------v-----------------------------------+
|  后台播放服务层 (AndroidX Media3)                                     |
|  ├── JoyeePlaybackService    (MediaSessionService / 通知栏&锁屏封面)  |
|  ├── ExoPlayer + DefaultLoadControl (8MB / 30s 背压流控)              |
|  └── PlayerMediaSourceFactory + FfmpegProgressiveMediaExtractor       |
|        └── FfmpegPlaceholderDataSource (零冗余 Java I/O)              |
+-----------------------------------+-----------------------------------+
                                    | JNI
+-----------------------------------v-----------------------------------+
|  原生解码与媒体探测层 (C++17 + FFmpeg 7.1 静态库)                     |
|  └── libjoyee_audio.so (joyee_audio_jni.cpp <-> AudioDecoderBridge)   |
|        ├── 流解码与重采样 (libavformat / libavcodec / libswresample)  |
|        ├── 会话级错误隔离 (nativeGetSessionError) & 单调 PTS 保护     |
|        ├── 音频规格与标签探测 (probeStreamInfo)                       |
|        └── 内嵌封面 & 内嵌歌词提取 (extractArtwork / extractLyrics)   |
+-----------------------------------+-----------------------------------+
                                    |
+-----------------------------------v-----------------------------------+
|  数据、存储与诊断层                                                   |
|  ├── AudioFileScanner        (目录扫描 / 限流探测 / 字节预算 LruCache)|
|  ├── CueParser               (多编码 CUE 解析与 2MB 大小保护)         |
|  ├── LrcLyricProvider        (外挂 .lrc + 内嵌歌词 + 2MB 大小保护)    |
|  ├── JoyeeDatabaseHelper v2  (SQLite WAL: 歌单 / 收藏 / 元数据缓存)   |
|  ├── PreferencesStore        (上次目录 / 断点 / 模式 / 排序 / 字体)   |
|  └── DebugLogger             (后台单线程写盘 / 崩溃栈与会话日志持久化)|
+-----------------------------------------------------------------------+
```

---

## 3. 核心模块详解

### 3.1 原生音频引擎（`native/` & `app/src/main/cpp/`）

- **精简编译**：`native/ffmpeg-build/build_android.sh` 从 FFmpeg 7.1 源码交叉编译纯音频静态库（`libavformat.a`、`libavcodec.a`、`libswresample.a`、`libavutil.a`），关闭视频编解码器、滤镜及网络协议以控制包体积。
- **Android 15 16KB 页对齐**：`CMakeLists.txt` 链接参数开启 `-Wl,-z,max-page-size=16384`，并通过 `-Wl,-Bsymbolic -Wl,--exclude-libs,ALL` 解决 arm64 NEON 静态库重定位问题。
- **线程安全与 JNI 健壮性**：
  - 每个解码会话独立持有 `DecoderSession`（`AVFormatContext` / `AVCodecContext` / `SwrContext` 及会话级 `last_error`），通过 `nativeGetSessionError(handle)` 隔离前台播放与后台探测的错误状态，避免全局错误串扰。
  - 统一输出标准 `S16LE` PCM 流（`AVChannelLayout` 显式零初始化后交由 `libswresample` 转换高位深或 DSD 采样格式）；对 APE 等单包多子帧格式加入坏帧容错跳过与单调 PTS 保护，防止时间戳回退。
  - 标签字符串通过 `jbyteArray` 经 `java.lang.String(byte[])` 构造，避免 4 字节 Emoji 或旧版 GBK 标签触发 ART `NewStringUTF` 崩溃。
  - 提供独立轻量接口 `nativeExtractArtwork` 与 `nativeExtractLyrics`（遍历容器及流 `AVDictionary`，兼容 ID3v2 `USLT`/`lyrics-*`、FLAC/APE `LYRICS`、M4A `©lyr` 等）。

### 3.2 Media3 播放管线与背压流控（`com.joyee.player.player`）

- **`PlayerMediaSourceFactory` & `FfmpegProgressiveMediaExtractor`**：
  - 直接实现 Media3 `ProgressiveMediaExtractor` 接口，配合零文件 I/O 的 `FfmpegPlaceholderDataSource`（返回 `C.LENGTH_UNSET`），由 FFmpeg 原生层直接读盘解码并每 32KB PCM 累加汇报 `getCurrentInputPosition()`，避免 Java/Native 双重 I/O 及大文件偏移越界。
  - 配合 `DefaultLoadControl`（`minBufferMs = 15s`、`maxBufferMs = 30s`、`targetBufferBytes = 8MB`、`prioritizeTimeOverSizeThresholds = false`）与 `continueLoadingCheckIntervalBytes = 64KB`，让 `ProgressiveMediaPeriod` 实时感知已解码 PCM 字节并施加背压暂停解码，彻底根治 75 分钟以上整轨 APE/FLAC 专辑因无节制预解码引发的 `OutOfMemoryError`。
  - 对于 CUE 分轨曲目，保留 CUE 标题/歌手/专辑信息，仅补齐真实音频采样率/位深/码率，并利用 `ClippingMediaSource` 实现精确起止时间裁剪播放。
- **`JoyeePlaybackService`**：继承 `MediaSessionService`，负责前台服务保活、音频焦点管理（`handleAudioFocus = true`）、耳机拔出自动暂停（`handleAudioBecomingNoisy = true`）、锁屏/蓝牙媒体按键响应与自定义 `ACTION_EXIT` 彻底退出。
  - **通知栏与锁屏封面**：在 `onMediaItemTransition` 与 `STATE_READY` 阶段，于 `serviceScope` 内异步提取并压缩当前曲目封面（最大边 512px JPEG），通过 `exoPlayer.replaceMediaItem` 原地更新 `MediaMetadata.artworkData`，实现不断音刷新系统媒体卡片与锁屏封面。
- **`PlayerControllerManager`**：连接 `MediaController`，统一管理队列操作（播放、追加、跳转、上下移、移除）、播放模式切换（列表循环/随机/单曲循环/顺序播放）、断点进度持久化、串行化队列写库（`Dispatchers.IO.limitedParallelism(1)` + 不可变快照防并发乱序）以及后台元数据补齐。
- **`SleepTimerManager`**：服务托管的单例定时器，绑定在 `JoyeePlaybackService` 生命周期上，支持**立即倒计时**与**监听 `ACTION_SCREEN_OFF` 广播的息屏后倒计时**两种模式。

### 3.3 数据持久化与字节预算缓存体系（`com.joyee.player.data` & `storage`）

- **SQLite 数据库（`JoyeeDatabaseHelper`, DB v2, WAL 模式）**：
  - `playlists` & `playlist_tracks`：`id = 0` 保留为当前播放队列，其余为自定义歌单，建有 `sort_order`、`artist`、`album` 索引。
  - `favorite_folders`：收藏目录路径与显示名。
  - `track_metadata_cache`：以 `file_path` 为主键、校验 `last_modified` 时间戳的持久化元数据缓存表，启用 WAL 模式保证后台批量写入不阻塞前台读取。
- **异步限流探测与字节预算图像缓存（`AudioFileScanner`）**：
  - 递归扫描仅按 CUE 的 `FILE` 匹配本目录音频，允许唯一同名文件的扩展名不同。忽略曲号重复的 CUE，不猜测整轨文件。队列从当前曲目起最多预探测 120 首，窗口外的歌曲在切到时按需补齐。
  - 目录打开或歌单加载时，先单次批量查询 `track_metadata_cache` 立即渲染已有标签；对未命中项在 `limitedParallelism(2)` 的后台调度器上分批调用 `probeStreamInfo` 并写入缓存，切目录或切歌单时自动取消旧协程。
  - 三级封面缓存统一改为**按 KB 字节预算**的 `LruCache`（大图封面 `12MB`、列表缩略图 `6MB`、通知栏 JPEG `2MB`），外置 `cover.jpg/folder.jpg` 使用 `BitmapFactory.decodeFile` 流式降采样（并设 `32MB` 文件上限保护）+ 同目录路径缓存 + 无封面负缓存（`noThumbPaths`），杜绝超高分辨率封面撑爆堆内存。
- **`PreferencesStore`**：持久化上次浏览目录、断点续播索引与进度、播放模式、目录排序方式以及全局字体缩放档位（`FontScaleOption`：小 0.9x / 标准 1.0x / 大 1.1x / 超大 1.2x）。

### 3.4 CUE 分轨与歌词系统（`cue` & `lyrics`）

- **`CueParser`**：带 `2MB` 文件大小保护，自动检测 UTF-8 / UTF-16 / GB18030 编码，并支持在 `CueSheetDialog` 中手动切换（UTF-8 / GB18030 / Big5 / Shift_JIS / UTF-16）；智能匹配 `FILE` 指令对应的同目录音频文件（含后缀容错），按 `INDEX 01` 生成带 `startMs`/`endMs` 的分轨 `TrackItem` 列表。
- **`LrcLyricProvider`**：带 `2MB` 文件大小保护，按**同目录外挂 `.lrc`（不区分大小写）→ FFmpeg 音频内嵌歌词**顺序加载，自动兼容 UTF-8 与 GB18030；解析 `[mm:ss.xx]` 同步时间戳并支持点击跳转，若无时间戳则自动降级为可自由滚动的纯文本歌词视图。

### 3.5 UI 模块化架构与渲染优化（`com.joyee.player.ui`）

- **职责清晰的组件拆分**：
  - `JoyeePlayerApp.kt`：顶层协调器、全局 `LocalDensity` 字体缩放、`TopAppBar`、`⋮` 菜单（「转到当前播放」按当前 Tab 智能居中定位、刷新、字体、帮助、退出）与三栏 `HorizontalPager` 调度。
  - `FolderBrowserTab.kt`：文件夹列表、子目录递归展开开关（深度上限 8 层、最多 5000 首、`canonicalPath` 防环、自动展开 CUE 分轨并剔除整轨文件、过滤 `<256KB` 小文件、按子目录分组保序、后台 FFmpeg 探测限流 120 首）、长按或工具栏进入多选（以 `track.id` 为唯一键，支持批量加入歌单 / 加入队列 / 立即播放，单选时可查看属性）以及滚动居中定位。多选期间禁用 Pager 左右滑动。
  - `PlaylistTab.kt`：当前播放队列与自定义歌单管理、「全部 / 按歌手 / 按专辑」切换与滚动居中定位；多选以原列表索引记录勾选，三种视图共用，支持整组勾选，列表内容或顺序变化时自动清空。
  - `NowPlayingTab.kt`：专辑封面（点击查看音频技术属性）与 `SyncedLyricBox`（`BoxWithConstraints` 视口居中、`animateScrollBy` 480ms 平滑滚动及当前行高亮胶囊背景）。
  - `PlayerBottomBar.kt`：透明背景底栏（适配 `navigationBarsPadding()`）、自定义 Canvas 细巧进度条 `SlimSeekBar`（含拖动光晕与取消手势保护）及下方当前曲目缩略图/专辑/歌手快捷条。
  - `AppDialogs.kt`：收藏夹、4 档字体选择与使用帮助弹窗。
- **高频状态隔离与诊断**：
  - `PlaybackStateHolder` 将 250ms 轮询的 `positionMs` 拆分为独立 `StateFlow<Long>`，仅由底部进度条与歌词组件订阅，避免列表页在播放期间发生高频重组。
  - `DebugLogger` 使用后台单线程守护线程池异步落盘 `current_session.log` 并在未捕获异常时同步写出 `last_crash.txt`（含堆内存摘要 `heapSummary()`），由 `BuildConfig.ENABLE_DEBUG_CONSOLE` 控制调试台显隐，正式发版可设为 `false` 裁剪。

---

## 4. 关键目录结构

```text
JoyeePlayer/
├── .github/workflows/build-apk.yml     # 云端编译 FFmpeg 缓存、Secrets 签名构建与权限/证书校验
├── native/ffmpeg-build/                # FFmpeg 7.1 Android arm64-v8a 纯音频编译脚本
├── docs/ARCHITECTURE.md                # 本文档
└── app/src/main/
    ├── cpp/                            # CMakeLists.txt 与 joyee_audio_jni.cpp
    └── java/com/joyee/player/
        ├── cue/                        # CUE 解析器
        ├── data/                       # SQLite 数据库、PlaylistRepository、PreferencesStore
        ├── debug/                      # 应用内日志缓存与持久化崩溃日志 DebugLogger
        ├── effects/                    # AudioEffectController 音效扩展预留接口
        ├── lyrics/                     # LyricProvider 接口与 LrcLyricProvider
        ├── model/                      # 统一 TrackItem 数据模型
        ├── nativebridge/               # JNI 桥接 AudioDecoderBridge
        ├── player/                     # Media3 Service、ProgressiveMediaExtractor、LoadControl、Controller、SleepTimer
        ├── storage/                    # AudioFileScanner 目录扫描、字节预算封面缓存与批量探测
        └── ui/
            ├── JoyeePlayerApp.kt       # 顶层主界面与菜单协调
            ├── FolderBrowserTab.kt     # 文件夹浏览与长按多选
            ├── PlaylistTab.kt          # 播放队列与自定义歌单
            ├── NowPlayingTab.kt        # 正在播放与平滑居中滚动歌词
            ├── PlayerBottomBar.kt      # 透明底栏与 SlimSeekBar
            ├── AppDialogs.kt           # 收藏夹 / 字体大小 / 使用帮助弹窗
            ├── TrackRowComponents.kt   # 列表曲目缩略图与公共行组件
            └── CueSheetDialog.kt / SearchDialog.kt / SleepTimerDialog.kt / TrackPropertiesDialog.kt / DebugConsoleDialog.kt
```

---

## 5. 构建与质量保障

- **CI 流水线**：推送至 `main` 后由 GitHub Actions 自动执行：
  1. 命中或编译缓存 FFmpeg 7.1 静态库；
  2. 若仓库已配置 `KEYSTORE_BASE64` / `KEYSTORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD` Secrets，则解码至 `$RUNNER_TEMP` 对 Release APK 执行持久化正式签名（兼容 `.p12` / `.jks`，未配置时自动回退 debug 签名）；
  3. 同时构建 `app-debug.apk` 与开启 R8 压缩的 `app-release.apk`；
  4. 使用 `aapt2 dump permissions` 强制校验两个 APK 均不包含 `android.permission.INTERNET`，并用 `apksigner verify --print-certs` 输出签名证书指纹；
  5. 归档上传构建产物。
- **扩展预留**：`LyricProvider`（支持后续接入更多歌词格式）、`AudioEffectController`（已通过 `AnalyticsListener.onAudioSessionIdChanged` 挂载至 `ExoPlayer` 会话，便于后续接入 10 段均衡器与 ReplayGain）。
