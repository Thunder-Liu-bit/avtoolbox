# AVToolbox 开发交接 · 0.1.1

**第一天的目标：** 用自己的环境从仓库生成调试 APK，理解一次完整导出，复现一个已知问题。先不用接触生产签名。当前是预览版，包含 8 项音频、5 项视频工具和作品集。0.1.1 的重点是发版和可接手性，没有改动媒体处理算法。

## 从零跑起来

1. 克隆仓库或解压对应标签的 Source code，打开含 `settings.gradle.kts` 的根目录。单模块 `:app`；无需服务端、账号、API Key 或另一个私有工程。
2. 配置 JDK 17 和 Android SDK Platform 35，安装 SDK Build Tools，接受 SDK 许可。设置 `JAVA_HOME` 和 `ANDROID_HOME`，或让 Android Studio 生成本机 `local.properties`（不要提交）。IDE 的 Gradle JDK 也选 17。
3. 使用根目录 `gradlew`，不依赖全局 Gradle。当前 Wrapper 8.11.1、AGP 8.7.2、Kotlin/Compose 插件 2.0.21、KSP 2.0.21-1.0.25。依赖解析顺序见 `settings.gradle.kts`，包含镜像与官方仓库。第一次不要加 `--offline`。
4. PowerShell 执行下列命令。macOS/Linux 将 `.\gradlew.bat` 换成 `./gradlew`；若 ZIP 丢失执行位，用 `sh gradlew`。若提示 SDK 不存在，先核对 SDK 路径和 `platforms/android-35`；若依赖解析失败，先看首个失败的仓库及坐标，不要一轮内升级所有插件。

```powershell
.\gradlew.bat --version
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
.\gradlew.bat :app:assembleRelease
```

调试产物在 `app/build/outputs/apk/debug/`。ARM64 手机用 `app-arm64-v8a-debug.apk`；x86_64 模拟器用 `app-x86_64-debug.apk`。另有 universal 包，只涵盖上述两种 ABI。最低 Android 8.0（API 26）。未配置签名时 Release 是未签名包，不可直接安装。Debug 与 Release 同包名，建议用空白模拟器，避免覆盖现有数据。

## 顺着一次导出读代码

- `AVToolboxApp` 提供数据库等应用资源；`MainActivity` 负责导航。`HandoffState` 用于功能间传递素材，不是持久任务队列。详细文件索引在 [AGENTS.md](AGENTS.md)。
- 导入时区分系统 `Uri` 和可供 FFmpeg 读取的工作路径，探测时长、音频参数或视频尺寸。`FeatureUiState` 保存输入列表、片段范围和输出参数。音频格式转换有独立 ViewModel，公共逻辑改动须同时检查。
- 以混音为例：至少两条音频 → `estimate` 计算界面估值 → `process` 固定状态 → `buildCommand` 传时长、片段、循环设置给 `FfmpegCommands.audioMix` → `FfmpegEngine.executeAsync` 回报进度与结果 → `finalize` 处理临时成品 → `OutputSaver` 写入 MediaStore，`WorkDao` 保存记录。进度分母与估值时长是两处逻辑。
- Android 10+ 使用 `RELATIVE_PATH` 和 `IS_PENDING` 发布到 `Music/音视频工具箱` 或 `Movies/音视频工具箱`；旧系统走外部媒体集合，实际目录需单独验证。Room `avtoolbox.db` v2 新增 `uri`、`owned`，历史数据可能缺少直接关联。MediaStore 文件和 Room 不是同一个事务。
- FFmpegKit 依赖为 `dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9`，不是 audio 变体。无损输出的部分路径会转成 44.1 kHz、16 bit；不应宣传为原采样规格保真。FLAC 估值系数 0.62 是经验值，不是格式保证。

## 优先交给下一位开发者的任务

| 优先级 | 当前证据 | 首个可验收改动 |
| --- | --- | --- |
| P0 旧记录与删除保护 | `MediaLibrary.findUriByName` 按名称取第一条，`resolveUri` 还会回填；`delete` 在删除媒体失败时仍会删记录 | 在两个目录放同名测试成品，构造无 URI 的 v1 记录。区分可信导出 URI 与推测结果；匹配不明确时禁止删文件，拒绝授权或部分失败给出逐项反馈。覆盖已回填但非自有的记录 |
| P1 片段时长 | `estimate` 中拼接与混音共用最长/最短源时长；`estimateTotalDuration` 也不单独处理拼接和视频裁剪 | 抽纯函数，加测试：10 秒取 2–6 秒、20 秒取 5–12 秒，拼接应为 11 秒，混音最长 7 秒、最短 4 秒；进度、估值与实际命令一致。区分快速复制和重编码 |
| P1 默认编号 | `nextMultiName` 基于同功能记录数；记录可删除，外部成品可独立存在 | 有 001、003 时再次导出不占用 003；校验 MediaStore 真正返回的文件名、作品名和 URI |
| P2 水印位置 | 预览可拖动；尚无横竖视频导出落点的完整对照 | 横屏、带旋转元数据的竖屏各测文字及透明图片，比较中心和四角截图，核对字号、宽度及裁切 |

以上是待办，不是已修复承诺。优先补可独立运行的 JVM 测试；当前基线没有可替代真机验收的测试集。不要靠继续调 FLAC 系数掩盖时长误差。

## 回归清单（使用获准的测试设备和自制素材）

| 范围 | 操作与预期 |
| --- | --- |
| 导入与权限 | 拒绝媒体权限后试系统文件选择；视频网格有缩略图；无权限、损坏文件要有反馈，不闪退 |
| 音频压缩、格式转换 | 分别试 MP3→M4A、WAV→FLAC；用 ffprobe 看真实流和容器，不只看后缀。未变小的压缩结果不应新增作品 |
| 混音、拼接、空间音频 | 用两个不同时长的测试音，检查片段、循环、快拼失败回退、左右声道和上述时长案例 |
| 伴奏、倒放、空白音频 | 用左右不同的测试音验证合并单声道后仍有声；双单声道差分可能静音。倒放检查前后顺序；空白音频核对设定时长 |
| 视频压缩、裁剪、加水印 | 检查压缩输出分辨率；裁剪拖动时估值联动、完整范围约为源大小、关键帧偏差可解释；水印比对导出帧 |
| 提取音频、改背景音乐 | 检查提取结果可播放、再压缩衔接、原声与新声比例和视频时长；另试没有音轨的视频 |
| 作品集与迁移 | 仅用隔离测试数据。播放、取消删除、默认只删记录、批量勾选、同名文件、权限拒绝；同签名 v1 测试库迁移后记录保留。不要用不同签名的 APK 测数据库迁移 |

记录模板：`提交 / 构建类型 / API 与 ABI / 输入规格 / 操作 / 预期 / 实际 / 是否复现 / 未测项`。截图及日志先移除私人路径、文件名和身份信息。

## 交接检查表

- [ ] 接手人独立生成 Debug 和无签名 Release；确认可从源码包或 Git 标签复现环境。
- [ ] 双方确认维护者、审查者、仓库权限、Issue 和安全问题接收人；转移仓库后更新远端、下载和许可链接。仓库管理权、版权、商业授权与签名权限分别确认，保留 [LICENSE](LICENSE) 的署名与条款。
- [ ] 按 [RELEASING.md](RELEASING.md) 核对包名、历史标签、证书指纹、签名负责人、备份恢复方式和依赖许可；不要共享个人账号或其他应用共用的私钥。完成新账号验证后再由原持有人调整旧授权。
- [ ] 接手人选定首个修复，提交最小变更、验证记录和未解决项。不要把未完成的功能验收标成通过。

**可复制给新 Agent 的第一条任务：**

> 先读 AGENTS.md、HANDOFF.md 和 RELEASING.md，检查本地工作区和构建环境。无需签名密钥，先构建 Debug。跟踪旧作品从 URI 解析到批量删除的路径，给出同名文件误删的最小复现、保护方案和测试设计。先不要改代码、操作手机或发布。说明哪些结论来自源码，哪些仍需实测。
