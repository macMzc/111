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