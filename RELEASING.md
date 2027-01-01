# AVToolbox 发布手册

发布权与开发权分开。任何接手人都可以构建 Debug 和未签名 Release；持钥人核对提交与产物后在可信机器签名。仓库权限不会使设备信任新的证书。

## 发布前

1. 在干净的克隆中确认提交、变更范围、远端和既有标签。包名 `com.avtoolbox.app`。只在 `app/build.gradle.kts` 设置版本，递增 `versionCode`，同步 `versionName`；关于页面从 `BuildConfig` 读取。例：0.1.0/1 → 0.1.1/2。标签为 `v` 加版本名。已发布的附件和标签不要原地改写。
2. 审查 [LICENSE](LICENSE)、应用内署名和第三方组件分发要求。FFmpegKit 及其原生库需分别核实许可、声明和相应源代码/重新链接材料的提供方式；本项目的非商业条款不覆盖第三方组件。未完成审查不要声称已通过合规审核。
3. 运行 [交接清单](HANDOFF.md) 相关回归，记录构建和设备结果。未完成真机验收的包标为预览版，注明未测项。测试时避免使用含私人记录的设备。
4. 不要向聊天、仓库、Issue、CI 日志写密钥、密码或令牌。不要把他人提交的任意 Gradle 脚本与生产密钥放在一起运行。若旧环境有 `keystore.properties`，Gradle 会尝试用其签名；建议使用不含该文件的干净副本，避免误用旧密钥。

## 先构建，再离线签名

在仓库根目录运行（示例为 POSIX shell，Windows 用 `gradlew.bat` 和 Build Tools 下的 `.bat` / `.exe`）。将安装的 Android SDK Build Tools 目录加入 PATH。先检查实际文件名，示例为 ARM64。没有 `-unsigned` 产物时先检查签名配置，不能直接拿旧签名包重新签。

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleRelease
ls app/build/outputs/apk/release/
APK=app/build/outputs/apk/release/app-arm64-v8a-release-unsigned.apk
OUT=app/build/AVToolbox-v0.1.1-arm64-v8a.apk
zipalign -c -v 4 "$APK"
aapt dump badging "$APK"
```

检查包名、版本、最低 API、ABI 与 FFmpeg 原生库。将可信的未签名 APK 交给签名人，双方独立核对其 SHA-256。以下环境变量只指向库路径和条目名，不含口令。直接在本地受信终端按提示输入密码；多个条目时先确认目标证书。若必须重新对齐，要在签名前完成。

```sh
apksigner sign --ks "$KEYSTORE_PATH" --ks-key-alias "$KEY_ALIAS" --out "$OUT" "$APK"
apksigner verify --verbose --print-certs "$OUT"
aapt dump badging "$OUT"
sha256sum "$OUT"
```

Windows 校验和用 `Get-FileHash -Algorithm SHA256`，macOS 用 `shasum -a 256`。证书 SHA-256 标识签名身份，文件 SHA-256 校验特定附件，两者不能混用。签名后不再改动 APK。

- `v0.1.0` ARM64 预览包旧证书 SHA-256：`7560c12b956a51e6e5f26f5cec8ccaa859d76f26a8033f8d34ff228fac621215`。
- 后续版本从已验证的发布附件运行 `apksigner verify --print-certs`，与持钥人独立保存的可信指纹核对。若不一致且没有兼容的签名轮换方案，应暂停并确认换签决定，公开提示不支持直接覆盖安装。卸载通常会清除私有数据库、设置和作品记录；先备份重要成品，不能承诺重装自动恢复记录。
- 保管好当前签名的独立备份、恢复方式及各版 R8 `app/build/outputs/mapping/release/mapping.txt`。不要在 Release 公开这些材料。若签名密钥被多个应用共用，优先由原持有人代签或采用受控签名服务，不把共用密钥交给新维护者。

## 上传与验证

1. 发布前复核 `git status` 与 `git diff --cached`。推送已审查的提交，确认远端提交 SHA 与构建对应。Release 精确指向该提交，避免选到新推送的其他改动。
2. 建立新草稿，填版本、支持的 ABI/API、变化、已知限制、换签说明、APK 及签名证书的 SHA-256。只附已验证的签名包，不提交到源码树。检查附件名、大小、哈希，再按验收情况发布预览版或稳定版。
3. 从下载者视角复查标签、源码中的交接文档、附件下载与指纹。已发版出错时说明影响并递增版本发布修复，不移动旧标签或静默替换已下载的 APK。若上传失败，先检查草稿与现有附件，不重复创建同名发布。
