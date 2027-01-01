# AVToolbox · 音视频工具箱

在 Android 手机上剪视频、混音、转换格式。13 项工具都在设备上处理文件，无需登录，也不用把素材上传到服务器。

**Android 8.0+** · **arm64-v8a / x86_64** · **Kotlin + Jetpack Compose**

**[下载安装包 · Releases](https://github.com/Thunder-Liu-bit/avtoolbox/releases)**　·　[接手开发](HANDOFF.md)　·　[Agent 工作指南](AGENTS.md)　·　[构建与发版](RELEASING.md)

在对应版本的 **Assets** 中选择 `.apk`，不要把 Source code 当作安装包。新旧签名不一致时无法直接覆盖安装，请先阅读该版本的迁移提示。

## 可以做什么？

| 场景 | 工具 | 用法 |
| --- | --- | --- |
| 整理录音 | 音频压缩、格式转换 | 调整压缩等级，或将录音转为 MP3、M4A、WAV、FLAC 等格式 |
| 制作音轨 | 音频混音、音频拼接、生成空白音频 | 混音让多段声音同时播放，拼接让它们依次播放；需要留白时可生成指定时长的静音片段 |
| 处理声道 | 伴奏提取、音频倒放、空间音频 | 减弱居中人声、反向播放，或把两段声音分别放到左、右声道 |
| 编辑视频 | 视频裁剪、视频压缩、视频加水印 | 截取片段、调整分辨率和码率，或在预览画面上拖动文字和图片水印 |
| 处理视频声音 | 视频提取音频、改视频背景音乐 | 单独保存音轨，或分别调节视频原声与背景音乐的音量 |

## 从导入到导出

1. 在首页选择工具，从系统文件选择器或应用内媒体库导入素材。
2. 设置片段、格式或其他参数，查看预计输出体积，点击「开始处理」。
3. 打开「作品集」查看结果。音频可在应用内播放，视频交给系统播放器打开。

音频保存到 `Music/音视频工具箱/`，视频保存到 `Movies/音视频工具箱/`。作品集支持批量删除；默认只移除记录，勾选「同时删除源文件」才会尝试删除该记录对应的媒体文件。

## 使用前须知

- **裁剪和压缩是两件事。** 视频裁剪直接复制音视频流，不重新编码。起点可能回退到前一个关键帧，偏差取决于素材的关键帧间隔。需要减小文件时，请使用压缩工具。
- **伴奏提取不是 AI 人声分离。** 它通过左右声道相减来减弱居中人声，也可能削弱居中的乐器。单声道或左右内容相同的录音不适合这种方法。
- **预计体积仅供参考。** 可变码率、素材内容和关键帧位置都会影响结果。体积按十进制显示（1 MB = 1,000,000 字节）。音频和视频压缩仅在文件变小时保存结果。

## 从源码构建

准备 JDK 17 和 Android SDK Platform 35，将 `JAVA_HOME` 指向 JDK 17。在包含 `gradlew` 的项目根目录运行：

```sh
# macOS / Linux / Git Bash
./gradlew assembleDebug
```

```powershell
# Windows PowerShell
.\gradlew.bat assembleDebug
```

调试包位于 `app/build/outputs/apk/debug/`。64 位 ARM 手机选择 `app-arm64-v8a-debug.apk`，x86_64 模拟器选择对应的 x86_64 包。不支持仅运行 32 位应用的设备。

干净的源码副本无需发布私钥即可运行 `./gradlew :app:assembleRelease`，在 `app/build/outputs/apk/release/` 生成未签名 APK。安装前需由持钥人按[发布手册](RELEASING.md)签名并校验。请勿提交密钥或口令。

## 技术实现

- 界面与导航：Jetpack Compose、Material 3、Navigation Compose
- 音视频处理：`dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9`，H.264 重编码使用 `libopenh264`
- 播放与存储：Media3、MediaStore、Room、DataStore
- 构建配置：`minSdk 26`、`compileSdk 35`、`targetSdk 35`

## 许可与署名

原作：AVToolbox — [Thunder-Liu-bit](https://github.com/Thunder-Liu-bit)

本项目原创内容采用 [AVToolbox 署名与非商业使用许可协议 1.0](LICENSE)。非商业使用须遵守署名与分发条款，商业使用须事先取得书面许可。第三方组件按各自的许可条款使用。
