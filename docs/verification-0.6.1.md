# 第三阶段加密补齐：0.6.1

2026-11-24，versionCode 12，versionName `0.6.1-preview`。数据库 schema2、备份格式2 均未改变；本次没有迁移，可直接覆盖安装 0.6.0。

## 本次解决的问题

0.6.0 加密预览有三处明确缺口，本次按交接顺序补齐：

1. **加密编辑中新增图片。** 系统图片选择器会让应用暂停并触发自动锁定，返回时原解锁会话已被清理。现在打开选择器前先记录光标所在的文字块和位置；返回后若已锁定，只保留所选图片的 URI（不保存明文），弹出重新输入密码对话框。验证通过后解锁记录、恢复编辑位置，把图片在内存中完成缩放/旋转/压缩，直接加密写入，再以密文保存整条记录。应用私有目录不会出现新的 `.jpg/.png` 明文副本。选择器 launcher 移到根组件，避免编辑页离开组合后丢失结果。
2. **不同原密码群组。** 批量改密现在先逐条用当前密码验证：任何一条无法解锁就整体拒绝，明确提示条数，且不写入任何记录、不留下本次生成的密文。解锁这类记录后，更多 → “改用当前统一密码”，用当前默认密码验证并重新加密该条记录；成功后原密码失效，其他记录不受影响。全部迁入后批量改密才能成功。
3. **解锁记录的单次授权明文导出。** 解锁后的记录菜单新增“导出明文 TXT（本次授权）”。确认框说明文件离开应用保护范围、图片不包含、授权只对本次有效。授权在导出开始时即被消费；取消文件选择器会撤销授权；没有新授权时导出请求被拒绝且不写文件。应用内不生成明文临时副本。

同时修复了加密保存的密文清理：保存文字时复用未变化图片的已认证密文，不再对所有图片重复做 PBKDF2；密文文件缺失或长度不符时从已认证的内存副本重建；提交成功后删除被替换的旧密文，提交失败删除本次新生成的密文并保持原记录。数据库/WAL 压缩只在确有旧密文被删除时执行。

## 验证证据

改动前基线（HEAD `5358c0d`）：`scripts/build.ps1` 通过，70/70 用例、0 失败；Lint 0 errors / 6 warnings / 3 hints；APK SHA-256 `A3B0E29435028214B7E2BC392ADEDDFC8F2B2BDF93CBFEC7990B3311EB215CBB`，与交接文档一致。

改动后本次完整构建（2026-11-24）：

- `:app:testDebugUnitTest`：**26 个测试类、77 个用例，77 通过，0 失败、0 错误、0 跳过。**
- `:app:lintDebug`：**0 errors / 6 warnings / 3 hints**。警告仍为 EXIF 平台类、Gradle 新版本、dataExtractionRules、applicationContext 静态字段、两处 KTX 建议；提示为三处 Compose 状态装箱建议。未隐藏或压制。
- `:app:assembleDebug`、`:app:assembleDebugAndroidTest`：BUILD SUCCESSFUL。设备测试包只编译，**未在真机执行**。
- APK：`dist/jianji-0.6.1-preview-debug.apk`，27,224,088 字节，SHA-256 `C3F6BF65CC1597C4F594F95424874953D18240716DB95E892D0DCF72C7DF9F35`。
- 签名：Android Debug 证书 SHA-256 `673ed9c2a6ec675610f57a719a344e4cf98b4b203484530dbfed98fcfb557df5`，与 0.6.0 相同，可覆盖升级。

新增测试覆盖：

- `EncryptedEditingTest.normalizeImageReturnsBytesWithoutWritingAPlaintextFile`：图片只经内存规范化，尺寸正确，私有目录不新增明文图片。
- `EncryptedEditingTest.pickerReturnAfterLockReauthenticatesAndEncryptsNewPicture`：模拟“解锁编辑 → 记录插入位置 → 系统选择器导致锁定 → 返回 → 重新输入密码 → 恢复位置 → 加密插入 → 保存”；验证两张图片均可再次解锁、明文图片数不增加。
- `EncryptedEditingTest.savingTextReusesPictureCiphertextAndHealsDeletedFile`：只改文字时复用图片密文；密文文件被删除后从内存副本重建；无未被引用的密文残留。
- `EncryptedEditingTest.failedEncryptedSaveKeepsOldCiphertextAndLeavesNoOrphan`：图片密文缺失导致封装失败时，记录保持原版本且不遗留新密文。
- `EncryptedEditingTest.leftoverRekeyJournalCleansOrphanCiphertextOnStartup`：模拟改密提交后、清理标记删除前崩溃；启动清理会删除未引用密文和标记，记录仍可用原密码解锁。
- `EncryptedEditingTest.mixedPasswordGroupsRejectBatchChangeAndAllowPerRecordRekey`：混合密码组批量改密整体拒绝且两条记录均未改变；错误原密码不能改密；逐条改用统一密码成功，旧密码失效；随后批量改密成功。
- `BackupUiTest.unlockedPlaintextExportRequiresSingleUseAuthorization`：授权后导出包含标题正文；授权一次性消费；无新授权再次导出被拒绝且输出为空；取消授权后不留授权。

## 未完成与限制

这仍是第三阶段加密预览，不是正式安全验收：

- 真机尚未执行：Photo Picker 实际往返、重新输入密码与插入位置、锁屏/切后台/5 分钟超时、改密中杀进程、异常断电、磁盘空间不足、低内存设备、第二设备换机恢复。设备测试包只编译。
- KDF 设备耗时/内存峰值未实测。已加入 `KdfBenchmarkTest`（`:app:connectedDebugAndroidTest` 或 Android Studio 运行），会输出 PBKDF2 600000 轮加解密的毫秒数与内存增量；主机 JVM 数字不能代替手机结果。
- 密码组识别依赖“用当前密码能否解开”，数据里没有独立的组标识；损坏的密文也会被计为无法解锁，提示文案已按“可能来自其他密码或已损坏”处理。
- 单次明文导出只写 TXT，不含图片；锁定记录仍不能走普通 TXT 分享、可读 ZIP 或 AI 检索。
- 当前只承诺正常应用静态数据保护，不保证 root、恶意输入法、闪存历史页或 JVM 内存的取证级擦除。

## 主要改动文件

`core/images/LocalImages.kt`（内存规范化）、`core/security/SecureRecords.kt`（密文复用/清理、逐条改密、分组拒绝）、`feature/editor/RecordState.kt`（选择器重授权流程、改密入口）、`feature/editor/RecordScreens.kt`、`ui/JianjiApp.kt`（根级选择器与全局密码对话框）、`feature/settings/BackupViewModel.kt`（单次授权导出）、`feature/editor/PasswordDialog.kt`、`feature/settings/SettingsScreens.kt`；新增 `EncryptedEditingTest.kt`、`KdfBenchmarkTest.kt`；同步更新 README、design、security-boundary、encryption-guide、roadmap、learning。
