# 简记增量功能基线审查（任务 01）

审查日期：2026-11-24
审查人：DSH 本地 Agent
任务文件：`01-基线审查.md`
本步只做只读审查与构建验证，**没有修改业务代码、版本号、APK、签名或已有数据**。

## 结论

本地仓库与计划制定时的 GitHub 状态一致：分支 `work/record-encryption`，HEAD `45c351c4ef2b97147e64ec5b5cc21b9f5dd22f5d`，与 `origin/work/record-encryption` 相同。版本仍为 `0.6.1-preview`（versionCode 12），Room schema 2、JSON 备份格式 2。

当前代码中**没有待办、全文搜索或字数统计的任何实现**，也没有对应的未提交源码改动。现有记录模型只有“文字块 + 图片块”，这四项新功能都会横跨数据库、Repository、加密、备份、导出、搜索和 UI，不能在单个页面里局部实现。

主机基线可以跑通，但有一次 UI 用例在 10 秒等待内超时；隔离重跑和第二次完整强制重跑均通过。该用例暂记为**待观察的测试稳定性问题**，不是已确认的产品回归，详见“构建与测试”。

## 1. 仓库与工作区

| 项目 | 实际值 |
|---|---|
| 当前分支 | `work/record-encryption` |
| HEAD | `45c351c4ef2b97147e64ec5b5cc21b9f5dd22f5d` |
| 远端 | `origin/work/record-encryption`，同一提交 |
| 版本 | `0.6.1-preview`，versionCode 12 |
| SDK | minSdk 26，targetSdk 36，compileSdk 36 |
| 工作区（审查前） | 无已跟踪文件修改；仅未跟踪 `docs/implementation/` 与根目录 `jianji-enhancement-plan-2026-11-24.zip` |
| 调试签名 | `.tools/android-user/debug.keystore` 保留，未改动 |

说明：`docs/implementation/jianji-enhancements/` 和根目录 ZIP 是本次计划资料，当前未纳入 Git。是否提交由用户决定；本步没有提交或推送。

## 2. 现有功能与代码位置

所有路径相对 `app/src/main/java/com/zpw/jianji/`。

| 能力 | 实际状态 | 主要代码 |
|---|---|---|
| 日记/随手记 | Room 持久化；日记按日期唯一，随手记按 UUID | `prototype/Records.kt`、`core/database/JianjiDatabase.kt` |
| 内容块 | 只有 `Text` 和 `Picture` 两种；图片可插在文字中间 | `prototype/DocumentBlock.kt` |
| 自动保存/版本冲突 | 300ms 防抖、串行写入、revision 拒绝迟到写入 | `feature/editor/RecordState.kt`、`core/repository/RecordRepository.kt` |
| 图片 | 私有永久目录、导入规范化、延迟回收、内存解密 | `core/images/LocalImages.kt` |
| 首页/阅读/编辑 | 左右滑动首页、按月浏览、补写、阅读、编辑 | `feature/home/HomeScreen.kt`、`feature/editor/RecordScreens.kt` |
| 转日记/追加 | 事务转换，追加前确认；锁定目标拒绝 | `core/repository/RecordRepository.kt`、`feature/editor/ConvertToDiaryDialog.kt` |
| 完整备份/恢复 | 格式 2 JSON、冲突预览、恢复点/撤销、事务恢复 | `core/export/BackupCodec.kt`、`BackupEngine.kt`、`feature/settings/BackupViewModel.kt` |
| 可读导出 | TXT/HTML/ZIP；锁定记录跳过；单次授权明文 TXT | `core/export/ReadableExport.kt`、`feature/editor/RecordScreens.kt` |
| 逐条加密 | AES-256-GCM/PBKDF2；标题、正文、图片；解锁会话、锁定、改密、解除 | `core/security/SecureRecords.kt`、`RecordCrypto.kt`、`EncryptedPayload.kt` |
| AI 纯聊天 | Responses/Chat Completions、SSE、错误分类、Keystore 保存连接、脱敏诊断 | `core/ai/AiClient.kt`、`ConnectionStore.kt`、`feature/ai/AiViewModel.kt` |
| 设置/数据/隐私 | 数据管理、隐私与安全、AI 入口 | `feature/settings/*`、`ui/JianjiApp.kt` |

## 3. 数据库 schema 与备份格式

### Room schema 2

schema 文件：`app/schemas/com.zpw.jianji.core.database.JianjiDatabase/1.json` 与 `2.json`。

- `RecordEntity`：`id`（主键）、`date`（可空，唯一索引）、`title`、`locked`、`createdAt`、`updatedAt`、`revision`、`encryptedPayload`（可空）。
- `BlockEntity`：主键 `(recordId, position)`；`blockId`、`text`（可空）、`attachmentId`（可空）；外键 `recordId` 级联删除；唯一索引 `(recordId, blockId)`。
- `AttachmentEntity`：`fileName` 主键、宽高、字节数、SHA-256、MIME、状态。
- `PasswordEntity`：固定 `id=1`，保存密码验证块。
- 迁移：`MIGRATION_1_2` 只新增 `encryptedPayload` 与 `PasswordEntity`；没有 schema 3，也没有待办相关表/列。

关键限制：`BlockEntity` 没有“待办文字/完成状态”字段；`text` 与 `attachmentId` 二选一的映射方式会在下一节说明其风险。

### JSON 备份格式 2

`core/export/BackupCodec.kt`：

- 顶层字段固定为 `schemaVersion`、`appVersion`、`exportedAt`、`records`、`attachments`；未知字段直接拒绝。
- 记录字段固定为 `id/date/title/createdAt/updatedAt/revision/locked/encryptedPayload/blocks`。
- 内容块只接受 `"text"` 与 `"image"`；未知类型直接报错。
- 图片以分块 Base64 写入 `attachments`，带长度与 SHA-256；读取时严格校验。
- 可读格式 1（无 `encryptedPayload` 字段）仍可导入；格式 2 必须带该字段。
- 容量：最多 10000 条记录、每条 1000 块/12 图、标题 10000 字符、单条约 1Mi 文字、总文字 16Mi 字符、总块数 50000、单图 20MiB、总图 1GiB、文件 2GiB（`BackupLimits.kt`）。

### 加密载荷

`EncryptedPayload` 版本 1：一个 `contextId`、一个文档密文信封、最多 12 个图片信封；AAD 绑定记录 ID 与附件角色。文档明文 JSON 的键固定为 `title` 与 `blocks`，块类型只接受 `text`/`image`（`SecureRecords.document/unlock`）。

## 4. 构建、测试、Lint 真实结果

### 构建脚本

命令：`.\scripts\build.ps1`

真实结果：`BUILD SUCCESSFUL in 1m 10s`，57 个任务（1 个执行、56 个 up-to-date）；`lintDebug` 执行；`assembleDebug` 为 up-to-date；APK 复制成功。APK 仍为 `dist/jianji-0.6.1-preview-debug.apk`，27,224,088 字节，SHA-256 `C3F6BF65CC1597C4F594F95424874953D18240716DB95E892D0DCF72C7DF9F35`。

注意：该次 `testDebugUnitTest` 被 Gradle 判为 `UP-TO-DATE`，不是本轮真实执行。为得到可信基线，另做了强制重跑。

### 强制完整测试

命令（使用 build.ps1 相同的 JDK/Gradle/缓存环境）：

```powershell
gradle --no-daemon :app:cleanTestDebugUnitTest :app:testDebugUnitTest
```

- **第一次强制全量**：77 个用例，1 个失败，`BUILD FAILED`（7m42s）。
  - 失败：`PrototypeFlowTest.draftIsSavedBeforeReturningToList`，`ComposeTimeoutException: Condition still not satisfied after 10000 ms`（`PrototypeFlowTest.kt:28`，等待 `saveStatus == "已保存"`）。
  - 隔离重跑同一用例：通过（40s）。
- **第二次强制全量**：`BUILD SUCCESSFUL`（7m02s），**26 个测试类、77 个用例，77 通过，0 失败、0 错误、0 跳过**。

结论：暂按“UI 测试在整包负载下的等待超时抖动”记录；但后续涉及编辑器、搜索和待办勾选的步骤会增加 UI 测试，必须在任务 17 前后观察是否复发。不能把“77/77 通过”写成“从未出现过失败”。

### Lint

`0 errors / 6 warnings / 3 hints`。警告仍为：

1. `android.media.ExifInterface` 平台类（`LocalImages.kt`）；
2. Gradle 8.14.8 可用（当前 8.11.1）；
3. `dataExtractionRules` 与 minSdk 26 的 `fullBackupContent` 提示；
4. `RecordState` 的 `applicationContext` 静态字段提示；
5. `LocalImages` 的 `Bitmap.scale` KTX 建议；
6. `UserPreferences` 的 `SharedPreferences.edit` KTX 建议。

3 个 hint 是三处 Compose 状态装箱建议（`mutableIntStateOf` / `mutableLongStateOf`）。没有隐藏或压制。

### 设备与环境

- 没有连接真机；3 个 `androidTest` 源文件存在（`BackupShareProviderTest`、`DevicePersistenceTest`、`KdfBenchmarkTest`），本步**未执行**设备测试，也未重新编译设备测试包。
- 构建使用相邻 `app-timeline/.tools` 的 JDK 21、Gradle 8.11.1、SDK 36；`gradle.properties` 使用 in-process Kotlin 编译。
- 构建时出现 `Unable to initialize metrics, ensure C:\Users\zpw\.android is writable`，只影响 Android 工具指标写入，不影响编译结果。
- KDF 设备耗时、低内存、选择器往返、锁屏/超时、断电/空间不足等仍是既有未验收项（见 `docs/verification-0.6.1.md`）。

## 5. 新功能的真实缺口

### 5.1 待办清单

现状：没有 `DocumentBlock.Todo`，没有完成状态、没有勾选 UI、没有持久化字段、没有备份/导出/加密分支。

关键风险（比“少一个按钮”更严重）：

- `RecordRepository.load()` 把非图片块一律还原成 `Text`；`persist()` 写入 `BlockEntity` 时只取 `(b as? Text)?.text` 与 `(b as? Picture)?.fileName`。如果只新增一个 UI 层 Todo 类型而不改这两处，待办内容会被**静默写成空文字或丢失**。
- `restoreBatch()` 也只映射 Text/Picture；备份恢复同样会丢待办。
- `plainText()` 只拼接 Text；`withTextSlots()` 只处理 Picture；`convert()` 追加时按现有块复制。待办文字不会进入正文摘要、容量统计、搜索文本或 AI 输入。
- `BackupLimits.validateRecord()` 只统计 Text 块字符；待办文字可能绕过容量上限。
- `SecureRecords.document()/unlock()` 与 `BackupCodec` 的块类型是封闭分支；新增类型必须同步修改，并处理旧版本兼容。

### 5.2 全文搜索

- `RecordDao` 只有 `records()` / `observeRecords()`，没有查询或 FTS 表。
- `HomeScreen` 没有搜索入口；`Page` 枚举没有搜索页（只有 HOME/READ/EDIT/AI/SETTINGS/DATA/PRIVACY 等）。
- 当前内存 `entries` 中锁定记录的标题/正文为空；搜索必须显式排除 `locked`，不能依赖“空字符串自然搜不到”，更不能为搜索解密。
- 没有搜索索引、结果排序、跳转高亮或搜索状态恢复。

### 5.3 字数统计

- 编辑器页头只显示保存状态；没有字数状态或 UI。
- 没有统一的字数计算函数；中文按字符、英文按词、空白/emoji/标点是否计数都未定义。
- 标题、正文、待办文字是否计入也未定义。
- 字数只应在编辑会话内存中计算，不应为了字数新增明文持久化。

### 5.4 AI 整理

- `AiClient` 只有聊天请求构造与 SSE/JSON 解析；`newCall` 固定发送聊天消息，Responses 的 instructions 明确说“你无法访问用户的日记或随手记”。
- `AiViewModel` 只有内存聊天会话，没有“整理当前记录”的请求入口、输出契约、预览或保存。
- 没有“AI 输出不得直接保存”的 UI 流程，也没有与 `RecordState` revision/加密会话的衔接。
- 连接保存、协议解析、诊断脱敏可以复用，但不能复用“固定聊天指令”和“直接追加 assistant 消息”的行为。

### 5.5 兼容与文档

- 备份格式 2 的读取器严格拒绝未知块类型；旧版 App 不能读新格式。需要决定“新增块类型是否升格式 3”，以及新 App 是否继续读 1/2。
- `docs/design.md` 仍有“不增加账号、待办、标签、文件夹、富文本或统计面板”的旧基线；计划 README 已说明该限制被新需求覆盖。实施文档时需明确以新需求为准，避免后续 Agent 误删功能。
- `AGENTS.md` 尚未提及本轮增量功能计划；本步不改，留给文档同步任务。

## 6. 下一步数据模型设计必须回答的问题

1. **待办如何表示**：新增 `DocumentBlock.Todo` 块，还是独立 `TodoEntity` 表？如果独立表，如何与文字/图片保持同一顺序？每项一个块还是一条记录内一个“清单块”？
2. **数据库如何落盘**：`BlockEntity` 增加 `todoText` / `todoDone` 等列，还是增加版本化 JSON `payload` 列？分别如何保证旧数据默认值、迁移和唯一索引不破坏？
3. **内容统计口径**：待办文字是否计入 `plainText()`、首页摘要、`MAX_TEXT_CHARS`、总文字和总块数？不定义清楚会造成容量绕过或搜索漏项。
4. **加密兼容**：待办文字和完成状态必须进入文档密文；`SecureRecords` 的严格 JSON 分支如何扩展，旧密文/旧备份是否继续可读？
5. **备份格式**：新增块类型是否升级到格式 3？旧 App 读到新备份应给出明确“版本不支持”，而不是半套恢复；新 App 必须继续读格式 1/2。
6. **可读导出**：TXT/HTML/ZIP 中待办如何呈现（如 `[ ]` / `[x]`、完成进度）？锁定记录仍必须跳过。
7. **勾选保存路径**：快速勾选必须走 `RecordState` 自动保存与 revision 冲突处理；加密记录必须解锁后才能勾选，锁定后不能把完成状态写回普通表。
8. **搜索边界**：搜索哪些字段（标题/正文/待办/日期）？锁定记录如何在查询层排除？是否需要 FTS，还是先做有界内存过滤？搜索结果如何跳转与恢复？
9. **字数定义**：中英文、空白、emoji、标点、标题/待办是否计入？只显示在编辑器，还是列表也显示？
10. **AI 整理契约**：输入是当前编辑器文字还是整条记录？输出 JSON 的字段、最大条数、最大字符、失败/截断如何处理？如何预览、人工确认、再经 revision 保存？锁定记录是否一律拒绝？
11. **UI 与状态规模**：搜索页/待办编辑是新增 `Page` 还是复用现有页面？`RecordState` 已经 589 行，是否需要在设计阶段拆出搜索/待办状态，避免继续膨胀？
12. **测试矩阵**：schema 2→3 迁移、备份 1/2/3 往返、加密解锁、锁定记录搜索排除、字数边界、待办勾选冲突、AI 预览不自动保存，哪些必须是主机测试，哪些只能真机验收？

## 7. 本次实际改动

- 新增本文件 `docs/implementation/jianji-enhancements/BASELINE.md`。
- 新增 `docs/implementation/jianji-enhancements/PROGRESS.md`（从模板创建，只登记任务 01）。
- 更新 `docs/learning.md`，补充“基线审查”一节。
- 未修改任何业务源码、未改版本号、未改 APK/签名/数据库、未提交、未推送。

## 8. 是否允许进入下一步

可以进入任务 02（产品与数据模型方案），但**不建议在数据模型定稿前写实现代码**。理由：待办块会同时影响 Room 映射、加密文档、备份格式、导出、搜索和 AI；先定模型与兼容策略，能避免返工和数据丢失。任务 02 应先回答第 6 节的问题，再决定 schema 3 与备份格式 3。
