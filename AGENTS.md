# AVToolbox：给编程 Agent 的工作约定

适用于整个仓库。这里是可独立构建的 Android 工程，不需要上一位维护者的聊天记录、手机、签名库或另一个源码目录。先读 [README](README.md) 理解用户看到的行为，再读 [HANDOFF](HANDOFF.md) 的风险与验收项。文档和源码不符时列出差异，以当前分支实际行为为准。

## 每次接手

1. 确认工作目录包含 `settings.gradle.kts` 和 `app/`。Git 克隆先执行 `git status -sb`、`git log -1 --oneline`；源码 ZIP 没有 `.git`，不要假设有远端或自动推送。保留已有改动。
2. 明确本次只解决哪个问题。复现时记录设备 API、ABI、输入容器/编码、时长、参数、预期与实际。禁止上传私有素材。修改前先找到 UI、状态、命令、输出保存四个环节，勿只改提示文字掩盖行为。
3. 使用仓库 Wrapper 和 JDK 17。Windows PowerShell：`.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest`；其他终端：`./gradlew :app:assembleDebug :app:testDebugUnitTest`。首轮联网解析依赖，缓存齐全后才用 `--offline`。`NO-SOURCE` 表示没有测试，不等于验证通过。
4. 改动 FFmpeg、依赖、反射、资源或打包时再跑 `:app:assembleRelease`。按 [HANDOFF](HANDOFF.md) 选回归项。无设备就明确列出未验证项，不凭编译结果声称播放、导出或升级成功。若有 Git，提交前看 `git diff --check`、`git diff --stat` 和暂存内容。
5. 回复包含修改文件、复现与原因、实际执行的检查、未验证风险。改变行为时同步 README；长期取舍和待办写到 HANDOFF，别写入本机日志或密码。

## 定位入口

Kotlin 根目录：`app/src/main/java/com/avtoolbox/app/`。

| 需求 | 先看 | 同时检查 |
| --- | --- | --- |
| 首页、导航、新功能 | `model/Feature.kt`、`ui/MainActivity.kt`、`ui/screens/home/HomeScreen.kt` | `ui/screens/feature/FeatureScreen.kt`、`ParameterSection.kt`、`FeatureViewModel.canProcess` |
| 选择文件、权限与缩略图 | `ui/components/MediaImportSection.kt`、`media/MediaLibrary.kt`、`media/ThumbnailLoader.kt` | `app/src/main/AndroidManifest.xml`、`util/FileUtil.kt`；用系统选择器选水印图片 |
| 转码、估算、进度 | `ui/screens/feature/FeatureViewModel.kt` 的 `estimate`、`estimateTotalDuration`、`buildCommand`、`process`、`finalize` | `processing/FfmpegCommands.kt` 构造命令；`FfmpegEngine.kt` 探测/执行；音频格式转换另看 `ui/screens/format/FormatViewModel.kt` |
| 水印预览不符 | `ui/components/WatermarkEditorCanvas.kt` | 参数面板、视频尺寸/旋转、FFmpeg 的 `overlay`/`drawtext` 表达式 |
| 文件保存、作品播放或删除 | `media/OutputSaver.kt`、`ui/screens/works/WorksViewModel.kt`、`WorksScreen.kt` | `data/AppDatabase.kt`、`WorkEntity.kt`、`WorkDao.kt`、两处保存调用方 |

## 不要破坏的行为

- 处理在设备本地完成。不引入上传、遥测、联网账号或新的敏感权限，除非需求明确。数据库、媒体查询和大文件复制应在后台执行；状态更新用同一份快照，避免在更新块里重新读取旧值。
- 文件扩展名、容器、编码、MIME、体积估值应一致。M4A 是容器，本应用用 AAC 编码。时长状态用毫秒，传入 FFmpeg 时按命令转换，大小用十进制 MB。无损压缩率不恒定，不用有损源文件的大小乘系数推算 FLAC。
- 视频裁剪用 `-c copy`，关键帧限制需保留说明，不默认改为重编码。水印需要重编码；位置是相对于可移动范围的比例，不是相对于整张画面的像素。H.264 路径是 `libopenh264`，不可照搬 `libx264` 的参数。
- 伴奏提取用左右差值同相输出，避免合成单声道后相消；不是 AI 分离。压缩没有变小不应保存为新的压缩作品。
- 作品记录与实际媒体分开管理。默认只删记录；不把按文件名反查的第一个匹配当作所有权证明。禁止删除导入素材。Room 当前 v2，变更表结构必须递增版本并新增迁移、保留 1→2，不用破坏性重建规避迁移。
- 未经明确许可不要操作实体设备、安装/卸载、清数据、抓日志、推送、打标签、发布或转移权限。UI 验证需查看实际截图，像素计数不能替代视觉验收。
- 不索取或输出签名密码、令牌、私钥；不得提交签名材料、SDK 本机路径、构建输出或测试素材。只做开发无需发布密钥。不要擅改 `applicationId`、作者署名或许可。发版操作见 [RELEASING](RELEASING.md)。
