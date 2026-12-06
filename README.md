# 111 — 听力题标 ListeningMarker

Android 8.0+ 听力音频播放器。导入本地音频，手动标记题号，点击跳题，倍速播放，保存音频和标记。可复制 AI 提示词并导入 AI 返回的 JSON 分题结果。App 不自动上传音频，也不内置语音识别模型。

## APK
在 Actions 中运行 Build Android APK，成功后下载 ListeningMarker-APK，解压安装 app-debug.apk。

## AI 分题
在 App 中导入音频，点击 AI 分题，复制识别指令并与原音频一起提交给能够识别音频或读取带时间戳转录的 AI。将返回结果粘贴到 App 中。例如（仅为格式示例）：
```json
[{"question":1,"time_ms":35000},{"question":2,"time_ms":68000}]
```
识别结果需核对，不可凭常见考试结构猜测时间。

## V2.0 离线分题（ARM64 Android）
- 基于 whisper.cpp v1.7.6、Whisper Base English Q5_1（约 60 MB），首次在 App 内下载或导入指定模型，校验 SHA-256。之后无需联网，不上传音频。
- Android MediaCodec 解码 MP3 等音频，在本机 CPU 上重采样、分段识别并用 token 时间戳提取明确的 Question + 题号。排除范围提示及有冲突的重复题号，预览后合并。时间为估计值，需试听核对。
- V2.0 使用独立 applicationId，避免 GitHub 临时 debug 签名和旧版本冲突；可与 V1.1 共存，旧音频需重新导入，不会自动迁移旧标记。
- 仅 arm64-v8a；首次识别长音频可能耗时及发热。请在前台运行。
- 本地编译：先将 https://github.com/ggml-org/whisper.cpp 的 v1.7.6 克隆到 third_party/whisper.cpp，使用 NDK 27.2.12479018 和 CMake 3.22.1。

## V2.1 四级极速分题
新增基于真实静音的答题间隔检测：要求25个10–20秒答题停顿，8组结构符合7/8/10题，组内间隔符合问句长度；组首题从附近短停顿推定。仅输出候选，需试听；不适用于删去答题停顿的音频。不依赖模型或联网。保留Whisper作为备用。V2.1独立包名，需重新导入音频。

## V2.2 分区目录
新增 Section A/B/C 标记和跳转、手动设置/编辑分区开头。极速模式根据真实停顿推定 B/C 边界，A 仅在通用说明后有唯一符合短标题声学形态的候选时返回；不确定则留空。Whisper 模式尝试识别独立分区标题。所有自动定位均需试听核对。独立包名，需重新导入音频。
