# 第二阶段：备份恢复实现与验证

2026-11-18，0.5.0-preview / versionCode 10。用户已确认阶段 A 手机测试完成并授权阶段 B。

## 已实现

- 完整 JSON 格式1：稳定记录 ID、日期、时间、文字块、图片块与完整图片；UTF-8、分块 Base64、长度/摘要/实际图片解码校验。
- 恢复前暂存并完整校验；新增/重复/冲突/歧义预览；默认保留本机；逐条或批量选择替换。重复备份不重复增加记录。
- 确认时重查本机 revision 快照；全部记录在单个 Room 事务提交，图片随机新命名，不覆盖原文件。失败无部分数据库更新。
- 导入前创建并验证恢复点，保留上一份恢复点；普通失败还原原撤销点，进程中断后可按签名找到仍匹配的点。恢复后发生编辑时拒绝盲目撤销；恢复点可单独导出。
- 单条 TXT、受限 FileProvider 系统文件分享；批量 ZIP 内含 TXT、离线 HTML 和图片，用户文字严格转义。
- 容量限制、取消与错误提示；不导出连接配置密钥/AI 会话/诊断日志。备份未加密，记录加密仍待阶段 C。

## 测试证据

当前共 63 个主机用例。最近一次完整回归 62 项通过，旧图文 UI 用例在异步返回完成前点击了记录而超时；明确等待返回列表后，再定向运行受影响的 13 项（10 项备份往返、2 项导出/恢复 UI、1 项图文流程），全部通过。此次定向运行同时重新构建最后修改的解析与恢复代码；不是拿旧安装包冒充结果。

最后命令：`:app:testDebugUnitTest --tests com.zpw.jianji.BackupRoundTripTest --tests com.zpw.jianji.BackupUiTest --tests com.zpw.jianji.ImageEditorFlowTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest`，退出码0，BUILD SUCCESSFUL。

覆盖：

- JSON 中文/emoji/标题/日期/时间/块顺序/图片摘要往返。
- 使用独立测试数据库导出，删除该测试库及测试原图片，再在新空库完整恢复。未清除用户真实数据库。
- 重复导入幂等、冲突默认跳过、显式替换、撤销恢复。
- 第二次恢复在图片安装失败时，第一次的撤销点仍可用。
- 过期预览拒绝；事务内恢复完成后注入异常，原数据整体回滚。
- 损坏、截断、未知版本、重复 ID、路径越界、图片哈希错误拒绝；大量空块受全局上限约束。
- 可读 ZIP 的图片、TXT 位置说明和 HTML 转义；锁定内容不进入可读输出。
- 既有超长标题允许缩减保存和可读导出，完整 JSON 超限明确拒绝。
- 系统文档输出流的取消、UTF-8 TXT、恢复预览二次确认；恢复前没有写库。
- 导入仅图片/相邻图片时，编辑器补可输入文字位置而不丢图。

Lint：0 errors、6 warnings、3 hints，保留原有 EXIF/Gradle/备份配置/KTX/applicationContext 等建议。APK 签名验证通过，证书与前版一致；数据库 schema 未变，无破坏性迁移。

独立审查指出恢复点覆盖、空块内存放大与既有超限兼容问题；已保留双恢复点、增加总块数与字段限制、允许旧内容缩减并保留可读导出。复审未发现明确新增阻断项。

## 主机限制和未验证项

Windows 上的长测试 SQLite 文件名曾导致打开失败，缩短独立测试文件名后通过。超大单行文本触发模拟 Android CursorWindow 共享内存错误，改用超长标题验证兼容，并对单个文字块新增1MiB UTF-8限制，避免正常保存进入过大数据库行。

Android FileProvider 在 Windows 主机返回“configured root”路径匹配错误；不为主机模拟修改 Android 文件分享逻辑。主机只验证 TXT 输出；真实文件 URI 可读性与目录边界测试放在 BackupShareProviderTest，设备测试 APK 已编译，但没有执行真机测试。系统选择器与分享面板由用户按 stage-b-phone-check.md 验收。

未测试低内存手机的1GiB级最大备份压力、真实磁盘耗尽和断电。正常格式内保证全量导出，失败不报告成功。升级前已超格式限额的内容保留 TXT/ZIP 与缩减保存；完整JSON需先拆分/缩减，这一例外已公开在 backup-guide.md。不能声称所有历史无限大小数据都已可完整恢复。

当前所有主机用例已有通过证据，但不是最后一次单次全套全绿；报告明确保留分批验证过程。阶段 B 手机门槛尚未完成，阶段 C 未启动。

## 交付

安装包：dist/jianji-0.5.0-preview-debug.apk。

主要文件：core/export 下的 Codec/Limits/Engine/ReadableExport；RecordRepository.restoreBatch 与容量规则；LocalImages.installVerified；BackupViewModel/BackupScreen；阅读页 TXT/分享与 FileProvider 配置；图文编辑导入形态兼容；往返/UI/设备分享测试；格式与使用文档。

APK SHA-256：07A5640F73BA3F98D1BA7FA17E5DE7A5DA3A1727A6F0F4928CAE2DA090392B8E
