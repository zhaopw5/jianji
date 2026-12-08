# 简记增量功能工作报告（任务 01–27）

- 报告日期：2026-11-24（2026-12-05 更新任务 05–27）
- 审查范围：审查者提供的 `docs/implementation/jianji-enhancements/` 指导书中的任务 01–10，以及 08-R/08-R2 复审修复
- 当前分支：`work/record-encryption`
- 代码提交：任务 03/04 `affad71`；任务 08-R `ce7469d`；08-R2 随本轮提交推送
- 基线提交：`45c351c4ef2b97147e64ec5b5cc21b9f5dd22f5d`
- 仓库：https://github.com/zhaopw5/jianji
- 当前版本：`0.6.1-preview`（versionCode 12，未改版本号）

## 1. 结论

任务 01–10 已完成：

1. **01 基线审查**：确认本地与 GitHub 基线一致，建立可复查的构建/测试结果。
2. **02 产品与数据模型方案**：产出 `DATA-DESIGN.md`，7 项产品/格式决定经用户确认（全部按推荐）。
3. **03 数据模型与 Room migration**：新增 `DocumentBlock.Checklist`、`ChecklistCodec`、`BlockEntity.payload`、Room schema 3 和 `MIGRATION_2_3`。
4. **04 Repository 映射**：`load/persist/restoreBatch` 已支持 Checklist；`plainText()` 明确纳入待办文字；新增 Repository 测试。
5. **05/05-R 加密序列化兼容**：Checklist 进入加密文档；含 Checklist 写 v2，普通图文仍 v1；修复明文测试、失败清理、统一规则、v2 文档严格解析和清理前预检查。
6. **06/06-R JSON 备份恢复兼容**：格式 3 支持普通/加密 Checklist；格式 1/2 继续读，格式 2 拒绝 Checklist/v2；恢复点、撤销、冲突预览、重复导入、附件和事务回滚均覆盖。06-R 补了 payload 实时大小/深度限制、恢复总量统一和失败密文引用保护。
7. **07/07-R TXT/ZIP 可读导出**：Checklist 以 `[ ]`/`[x]`、分组、备注和原始语音进入 TXT/HTML；HTML 转义并只读；普通分享和可读 ZIP 排除锁定记录，单次授权边界不变。
8. **08 待办阅读与快速勾选**：阅读页分组显示复选框、备注和进度；首页摘要只显示标题/进度；普通/加密记录分别走 Repository/`saveUnlocked`，快速点击串行队列保存并使用 revision。
9. **08-R/08-R2 保存生命周期与敏感内存**：entries 只存密文投影；Controller 由 ViewModel 持有；返回/打开/编辑/锁定先等待已入队保存；加密锁定先隐藏界面再排空；flush 明确报告完成/失败/超时/取消，页面显示真实保存状态。
10. **09 待办清单编辑**：随手记头部新增「＋ 待办清单」；支持清单标题/分组/事项/备注增删改，沿用 debounce/revision 自动保存；加密记录走 `saveUnlocked`；原始语音折叠只读；含清单隐藏「转成日记」；页面入口统一隐私遮罩。
11. **09-R 延迟锁定与输入限制**：安全操作清理会话时同步清除过期 deferredLock；新解锁清空旧锁请求；编辑器按 ChecklistLimits 在输入层拒绝超长并显示提示，不截断已有内容。
12. **10 AI 整理输出契约**：定义严格 JSON Schema、Prompt、解析/校验规则和 8 组样例；AI 不决定 completed、不回传 sourceText；referenceNotes/uncertainItems 映射到现有 Text 块；限制与 ChecklistLimits 对齐。
13. **10-R 契约复审修正**：完全重复/相似任务样例分开；保留原文时间数量约束；source 改为 system 规则 + user JSON；科研行动与兴趣假设按语义分类。
14. **10-R2 角色边界修订**：删除单消息拼接降级；强制 system/user 角色分离；明确 JSON 序列化只保护结构边界，严格解析和人工确认负责最终把关。
15. **11 AI 整理服务接入**：新增复用现有连接配置的整理服务；两种协议独立 system/user 请求，严格解析契约，支持取消/超时/HTTP/空响应/非法 JSON，且日志不含密钥、原文或模型内容。

**任务 16–18 未开始。** 任务 12–15 已完成服务/UI/搜索/统计；文档同步、集成回归和真机验收尚未开始。

## 2. 仓库与提交状态

| 项目 | 值 |
|---|---|
| 分支 | `work/record-encryption` |
| 代码提交 | 任务 03/04 `affad71`；任务 08-R `ce7469d`；08-R2 本轮提交 |
| 本轮任务 08/08-R/08-R2 | 2026-11-28，随本轮提交推送 |
| 与远端 | 08-R `ce7469d` 已推送；08-R2 推送后更新 |
| 工作区 | 08-R2 已提交；根目录计划 ZIP `jianji-enhancement-plan-2026-11-24.zip` 未跟踪 |
| 版本 | `0.6.1-preview`，未改 versionCode/versionName |
| 数据库 | schema 3（从 2 显式迁移） |
| 备份格式 | 3（普通/加密 Checklist）；格式 2 继续读普通记录 |
| 加密载荷 | v1（普通图文）/ v2（含 Checklist）；AES-GCM、PBKDF2、AAD 未改 |

指导书目录 `docs/implementation/jianji-enhancements/` 已随代码提交，包括审查者提供的 00–18 文件和本次新增的 `BASELINE.md`、`DATA-DESIGN.md`、`PROGRESS.md`。

## 3. 任务完成情况

| 任务 | 状态 | 主要产出 | 验证 |
|---|---|---|---|
| 01 基线审查 | 完成 | `BASELINE.md` | 基线 77 用例；首次强制全量有 1 次 UI 超时，隔离与第二次全量通过 |
| 02 产品与数据模型方案 | 完成 | `DATA-DESIGN.md`；7 项决定已确认 | 仅设计，无代码/测试 |
| 03 数据模型与迁移 | 完成 | Checklist 类型、Codec、`payload`、schema 3、`MIGRATION_2_3` | 定向 9/9；全量 85/85 |
| 04 Repository 映射 | 完成 | `load/persist/restoreBatch`、`plainText`、Repository 测试 | 定向 5/5；全量 90/90 |
| 05 加密序列化兼容 | 完成 | Checklist 文档序列化、v1/v2 兼容、加密测试 | 初次定向 4/4；全量 97/97 |
| 05-R 加密安全复审修复 | 完成 | UTF-8 明文阳性对照、失败清理、共享规则、严格 v2 文档、预检查 | 定向 21/21；全量 100/100 |
| 06 JSON 备份恢复 | 完成 | 格式 3、Checklist/v2 兼容、恢复点/撤销/冲突/重复导入 | 定向 18/18；全量 106/106 |
| 06-R 备份安全复审修复 | 完成 | 实时解析预算、恢复容量、密文引用保护 | 定向 25/25；全量 109/109 |
| 07 TXT/ZIP 可读导出 | 完成 | Checklist TXT/HTML、HTML 转义、锁定记录排除 | 定向 3/3；全量 112/112 |
| 07-R 可读导出边界修复 | 完成 | 空白事项过滤、source 末尾空白保留 | 定向 5/5；全量 114/114 |
| 08 待办阅读与快速勾选 | 完成 | 分组阅读、复选框、进度、首页摘要、快速保存队列 | 定向 5/5；全量 119/119 |
| 08-R 加密内存与队列修复 | 完成 | 密文 entries、锁定等待队列、原始语音折叠 | 定向 8/8；全量 122/122 |
| 08-R2 保存生命周期修复 | 完成 | 导航等待队列、锁定先隐藏、flush 四态、页面保存状态 | 定向 13/13；全量 127/127 |
| 09 待办清单编辑 | 完成 | 待办入口、分组/事项/备注增删改、自动保存、隐私遮罩 | 定向 7/7；全量 132/132 |
| 09-R 延迟锁定与输入限制 | 完成 | 清除过期 deferredLock、输入层长度提示 | 定向 10/10；全量 135/135 |
| 10 AI 整理输出契约 | 完成 | JSON Schema、Prompt、解析规则、样例与映射 | 文档契约；8 组样例；无源码变更 |
| 10-R 契约复审修正 | 完成 | 重复/相似任务、时间约束、JSON source、科研分类 | 文档-only；样例 8 组 |
| 10-R2 角色边界修订 | 完成 | 移除单消息降级、强制 system/user 分离、注入边界说明 | 文档-only |
| 11 AI 整理服务接入 | 完成 | 复用连接、两协议请求、严格解析、取消/超时、日志隐私 | 定向 16/16；全量 151/151 |
| 11-R 读取线程与授权修复 | 完成 | IO 读取、正文取消/超时、NETWORK_ERROR、授权地址文档 | 定向 16/16；全量 151/151 |
| 11-R2 及时取消修复 | 完成 | 单 continuation、回调线程读正文、取消 <1s、Response 关闭 | 定向 16/16；全量 151/151 |
| 11-R3 Source.read 锁存修复 | 完成 | 锁存移至 Source.read、Exception 捕获、取消/超时实测 | 定向 14/14；全量 149/149 |
| 11-R4 真实网络延迟测试 | 完成 | 删除人工 release、MockWebServer 5 秒正文延迟 | 定向 14/14；全量 149/149 |
| 12 AI 预览与保存 | 完成 | 确认页、可编辑预览、确认后 revision 保存 | 定向 12/12 |
| 13 搜索数据层 | 完成 | 内存搜索、Checklist/原文/备注、锁定排除 | 定向 5/5 |
| 14 搜索 UI | 完成 | 首页防抖搜索、跨 Tab、清空恢复 | 定向 2/2 |
| 15 字数统计 | 完成 | ICU grapheme 计数、待办进度 | 定向 5/5 |
| 12-R AI 一致性 | 完成 | 保存+快照、sourceText 统一、过期/配置变化拒绝 | 定向通过 |
| 13-R 搜索刷新 | 完成 | snapshotFlow/collectLatest/250ms；内容变化刷新 | 定向通过 |
| 15-R 字素兼容 | 完成 | SDK 26/35；NBSP 排除 | 定向通过 |
| 16 文档同步 | 完成 | README/design/ai-guide/learning/进度 | 文档-only |
| 17 集成回归 | 完成（主机） | 全量/Lint/APK/schema/集成 | 43 类 / 176 用例 176/176 |
| 12-R2 请求代次 | 完成 | 代次隔离旧请求状态 | 确定性测试通过 |
| 12-R3 稳定快照 | 完成 | 保存期间冻结、版本一致才返回 | 并发编辑测试通过 |
| 13-R2 锁定刷新测试 | 完成 | 原地锁定后旧结果立即移除 | Compose 测试通过 |
| 15-R2 U+0085 | 完成 | NEXT LINE 排除 | SDK 26/35 通过 |

## 4. 任务 01：基线审查

- 本地 HEAD 与 `origin/work/record-encryption` 均为 `45c351c`；只有计划文档和 ZIP 未跟踪。
- `.\scripts\build.ps1` 通过，但 `testDebugUnitTest` 被 Gradle 判为 `UP-TO-DATE`，因此额外做了强制全量：
  - 第一次强制全量：77 个用例，1 个失败：`PrototypeFlowTest.draftIsSavedBeforeReturningToList`，10 秒 Compose 等待超时；
  - 该用例隔离重跑通过；
  - 第二次强制全量：77/77 通过。
- 结论：UI 测试在整包负载下有一次等待抖动，不是已确认的产品回归；后续 UI 任务需继续观察。
- 详细记录：`docs/implementation/jianji-enhancements/BASELINE.md`。

## 5. 任务 02：产品与数据模型方案

- 采用“一个 `Checklist` 内容块”方案，不新建第二套数据库、不加第三个主栏目。
- 关键决定（用户已确认，全部按推荐）：
  1. 清单只属于随手记，含清单的记录不提供“转成日记”；
  2. 一条随手记最多一个 Checklist 块（v1）；
  3. 补充说明放事项级，清单级说明用 Text 块；
  4. 入口为随手记页「＋ 待办清单」文字按钮；
  5. AI 整理只处理普通记录，锁定记录不进 AI；
  6. 备份按内容升级：无清单写格式 2，有清单写格式 3；含清单的加密记录使用 `EncryptedPayload.version=2`；
  7. 上限：50 组 / 200 事项 / 事项 500 字 / payload 1 MiB。
- 详细设计、Room/加密/备份兼容矩阵和 UI 状态流：`docs/implementation/jianji-enhancements/DATA-DESIGN.md`。

## 6. 任务 03：数据模型与 Room migration

### 6.1 数据模型

- 新增 `DocumentBlock.Checklist`，内含 `ChecklistGroup`/`ChecklistItem`；事项有稳定 ID、文字、`completed` 和可选 `note`；清单有可选 `sourceText`。
- 新增 `ChecklistCodec`：严格 JSON 编解码，拒绝未知字段、重复/非法 ID、超限；集中定义上限。

### 6.2 数据库

- `BlockEntity` 新增可空 `payload`；不新增 `kind` 列，类型由字段组合唯一推断：
  - `payload != null` → Checklist；
  - `attachmentId != null` → Picture；
  - 否则 → Text。
- Room 版本 2→3，新增 `MIGRATION_2_3`：

```sql
ALTER TABLE BlockEntity ADD COLUMN payload TEXT
```

- 旧行不回填、不删除；无 destructive migration；`app/schemas/.../3.json` 已导出。

### 6.3 sealed 类型的编译保护

给 `DocumentBlock` 加子类型后，加密、备份、导出、编辑页和转换的 `when` 必须穷尽。任务 03 不允许提前实现 05–08，因此这些位置加入了**显式未实现保护**：

- `SecureRecords`：加密含 Checklist 的记录时抛“待办加密将在任务 05 实现”；
- `BackupCodec`/`ReadableExport`：备份/导出含 Checklist 的记录时抛明确错误；
- `RecordScreens`：编辑/阅读页暂不渲染 Checklist；
- `RecordRepository.convert`：拒绝待办转日记。

这些分支不改变 Text/Picture 的既有行为，也不会写出半份数据；任务 05–08 会替换。

### 6.4 测试

- `ChecklistModelTest`：编解码往返、稳定 ID、顺序、完成状态、备注、原始文字、空清单、未知字段、重复/非法 ID、上限。
- `ChecklistMigrationTest`：schema 2→3、schema 1→2→3；记录数量、标题、正文、图片顺序和旧 TEXT/IMAGE 映射保持；新 Checklist 行通过 DAO 读写；删除记录级联清理块。
- `SecurityMigrationTest` 补注册 2→3。
- 结果：定向 9/9；全量 85/85；Lint 0 errors / 6 warnings / 3 hints；构建成功。

## 7. 任务 04：Repository 映射

### 7.1 实现

- `load()`：`payload` → Checklist；字段冲突直接失败，不再把未知块猜成空 Text。
- `persist()`：Checklist 编码为 payload；保存前校验 ID/上限；空清单不落正式记录；待办只允许随手记；拒绝待办转日记。
- `restoreBatch()`：保留分组/事项 ID、顺序、完成状态；恢复前校验 Checklist。
- `plainText()`：**明确把待办文字算作正文**，包含分组标题、`[ ]/[x] 事项`、备注和 `原始内容`；用于 body、首页摘要、复制、容量统计和将来的搜索。
- 锁定记录：`load()` 对 `locked == true` 直接使用空块列表，即使普通块表里存在 Checklist payload 也不会读出；测试覆盖。

### 7.2 测试

新增 `RecordRepositoryChecklistTest`：

- 创建/读取清单；
- 修改事项文字；
- 勾选/取消；
- 反转分组和事项顺序；
- `restoreBatch` 保留 ID/顺序/完成状态；
- revision 冲突不覆盖新记录；
- 删除记录后块级联清理；
- 空清单不落库；
- 日记拒绝 Checklist；
- 锁定记录不暴露普通块中的 Checklist。

结果：定向 5/5；强制全量 **29 个测试类、90 个用例，90 通过，0 失败/错误/跳过**；Lint 0/6/3；构建成功。

> 说明：第一次 Repository 测试有一个断言写错（只反转分组、没反转事项），修正测试后通过；不是产品失败。

## 8. 当前构建与测试证据

> 2026-11-28 任务 08-R2 后更新。任务 08-R2 随本轮提交推送；本节数字来自任务 08-R2 后的强制全量、Lint 和构建。

| 项目 | 结果 |
|---|---|
| 全量单元测试 | 47 类 / 217 用例，217 通过，0 失败 |
| Lint | 0 errors / 8 warnings / 3 hints（含既有提示） |
| `assembleDebug` | BUILD SUCCESSFUL |
| APK | `dist/jianji-0.7.6-preview-debug.apk`，28,053,114 字节，SHA-256 `607F81F3F7DFD95E268A8DF52D6CFD720AA7AF296E7CFD2E4D3F1B35263E5B91`；versionCode 19 |
| 签名 | 沿用既有 `.tools/android-user/debug.keystore`，未改动 |
| 设备测试 | **未执行**；无真机 |
| KDF/低内存/锁屏/异常断电 | 仍待设备验收 |

命令：

```powershell
.\scripts\build.ps1
# 强制全量（使用 build.ps1 相同的 JDK/Gradle/缓存环境）
gradle --no-daemon :app:cleanTestDebugUnitTest :app:testDebugUnitTest
```

## 9. 主要文件

- 代码：`prototype/DocumentBlock.kt`、`core/checklist/ChecklistCodec.kt`、`core/database/JianjiDatabase.kt`、`core/repository/RecordRepository.kt`、`feature/editor/RecordState.kt`；保护分支涉及 `SecureRecords`、`BackupCodec`、`ReadableExport`、`RecordScreens`。
- schema：`app/schemas/com.zpw.jianji.core.database.JianjiDatabase/3.json`。
- 测试：`ChecklistModelTest`、`ChecklistMigrationTest`、`RecordRepositoryChecklistTest`、`ChecklistSafetyTest`、`EncryptedChecklistTest`、`SecureRecordsTest`、`ChecklistBackupTest`、`ReadableChecklistExportTest`、`ChecklistReadingTest`、`ChecklistViewTest`、`SecurityMigrationTest`。
- 文档：`BASELINE.md`、`DATA-DESIGN.md`、`PROGRESS.md`、`docs/learning.md`。

## 10. 已知边界与风险（请审查者重点看）

1. **功能尚未端到端可用**：保存、加密和完整 JSON 备份/恢复已完成；可读 ZIP/TXT 的待办渲染和待办 UI 仍是任务 07–09。不能把本报告理解为“待办 UI 完成”。
2. **保护分支只覆盖未完成层**：可读导出遇 Checklist 仍抛错；编辑/阅读页显示明确的“尚未实现”提示，不再静默留空。加密和 JSON 备份路径已支持 Checklist。
3. **备份格式已升级**：普通图文/v1 加密仍写格式 2；普通 Checklist 或 v2 加密记录写格式 3。格式 2 遇到 Checklist/v2 必须拒绝。
4. **旧 App 兼容**：普通图文加密记录仍写 v1，旧 v1 记录可解锁；含 Checklist 的记录为 v2、备份为格式 3，旧 App 不能读，这是设计明确的兼容边界。
5. **draftBody 已加保护**：含 Checklist 时 setter 拒绝整段替换并设置明确错误；真正的 Checklist 编辑接口仍待任务 08/09。
6. **进度规则已明确**：`progress()` 只统计有文字或备注的事项；空白占位不计入分母。该规则已写入代码注释、设计文档和测试。
7. **测试稳定性**：任务 01 曾出现一次 10 秒 UI 等待超时，隔离和第二次全量通过；任务 06 后全量 106/106 通过，但 UI 等待抖动仍需在任务 17 前继续观察。
8. **未做真机**：所有结果为主机 Robolectric/构建；没有手机安装、迁移、选择器或性能证据。

## 11. 审查建议

建议对照 `affad71` 提交、05-R 提交、06 提交检查：

- `3.json` 是否只多出 `payload`，旧表/索引是否未变；
- `MIGRATION_2_3` 是否只 `ALTER TABLE ADD COLUMN`，无回填/清库；
- `ChecklistCodec` 是否真正拒绝重复键、数字冒充字符串和 `version` 非 1 的情况；
- `RecordRepository.toBlock/toEntity` 是否覆盖所有字段组合，未知组合是否失败；
- `plainText()` 是否把原始文字/备注纳入正文，以及锁定记录是否确实跳过普通块；
- `RecordRepositoryChecklistTest` 是否覆盖创建、修改、勾选、排序、恢复、冲突、删除、单清单上限和旧记录回归；
- `SecureRecords.document()`/`unlock()` 是否只在 v2 文档接受 Checklist，v1 文档拒绝；
- `EncryptedPayload.parse()` 是否保留 version，而不是回落到默认 1；
- `SecureRecords.unlock()` 是否用 `StrictJson` 解析完整 v2 文档，而不是先经宽松 `JSONObject`；
- `ChecklistDocumentRules` 是否被 `persist`、`restoreBatch`、`seal`、`unlock` 共用；
- `saveUnlocked()` 失败时是否只清理本次新生成的密文，复用图片密文是否保留；
- 加密 Checklist 后普通表、WAL/SHM、`encryptedPayload` 是否无待办明文，且阳性对照能证明测试有检测能力；
- `RecordScreens` 的 Checklist 分支是否有明确提示，`draftBody` 是否拒绝覆盖，`progress()` 是否排除空白事项；
- `BackupCodec` 是否按内容选择 2/3，格式 2 是否拒绝 Checklist/v2，格式 3 是否读取格式 1/2；
- `BackupLimits` 的文字总量是否包含 Checklist，恢复点和撤销是否复用同一容量口径；
- `BackupEngine.equivalent`、冲突预览、重复导入、附件重映射和事务回滚是否覆盖 Checklist；
- 导出/UI 的保护分支是否只影响未完成层，是否会在任务 07–09 被正确替换。

## 12. 复审修复（2026-11-26）

审查者指出 6 个问题；当时只做修复，不开始任务 05–18；随后任务 05 已按指示实现。复审修复随提交推送。

| 编号 | 问题 | 修复 |
|---|---|---|
| 1 | 加密失败前可能已清理恢复点/缓存 | `SecureRecords` 新增 `requireEncryptionSupported()`；`encrypt()` 在 `finishPendingCleanup()` 之前、`seal()` 在写任何密文之前拒绝 Checklist |
| 2 | 数据层未限制一条随手记一个 Checklist | `RecordRepository.requireAtMostOneChecklist()` 同时用于 `persist()` 和 `restoreBatch()` |
| 3 | `ChecklistCodec` 依赖 `getString()` 隐式转换 | 改为严格 JSON 解析器：拒绝重复键、错误类型、非 1 版本、尾随逗号/非法转义；保留原字段白名单和上限 |
| 4 | 编辑/阅读页 `Checklist -> Unit` | 两处改为 `InfoNote`，明确显示“待办清单编辑/显示尚未实现” |
| 5 | `draftBody` 可能整段清空 Checklist | setter 检测到 Checklist 时拒绝替换并设置明确 `saveError` |
| 6 | `progress()` 把空白事项计入分母 | 只统计文字或备注非空的事项；仅备注的事项仍计入，空白占位和空白已完成项排除 |

测试补充：

- `ChecklistModelTest`：错误类型（source/title/id/version/completed/note）、重复顶层/嵌套键、空白事项进度。
- `RecordRepositoryChecklistTest`：`persist` 和 `restoreBatch` 多清单拒绝。
- `ChecklistSafetyTest`：保留 `draftBody` 防覆盖测试；当时用于“加密失败前不清理”的哨兵测试已在任务 05 被真实 v2 加密测试取代。
- 定向：4 个测试类、19 个用例，19/19 通过。
- 强制全量：30 个测试类、96 个用例，96/96 通过。
- Lint：0 errors / 6 warnings / 3 hints；`scripts/build.ps1` 成功。
- 定向测试第一次有 1 个断言失败：我用 `JSONObject.put("version", 1.0)` 造样例，`org.json` 把它序列化成 `1`，解析器接受后断言未抛错；改成 `1.5` 后通过。这是测试样例构造问题，不是解析器把 `1.0` 当成了合法版本。

## 13. 任务 05：加密序列化兼容（2026-11-26）

### 13.1 实现

- `SecureRecords.document()` 新增 `checklist` 块：`{"id","type":"checklist","payload":{...}}`；payload 由 `ChecklistCodec` 生成并在 `unlock()` 中严格解码。
- `SecureRecords.unlock()`：v1 文档出现 `checklist` 直接拒绝；v2 文档允许并解析。分组、事项、完成状态、备注、原始语音都只在加密文档内。
- `SecureRecords.seal()`：按 `plain.document().any { it is Checklist }` 选择 `EncryptedPayload.version`；含 Checklist 写 2，否则写 1。
- `EncryptedPayload.validate/parse` 接受 1..2；`parse()` 现在保留 JSON 中的 version（之前会丢回默认 1，任务 05 测试发现并修复）。
- 未改变 AES-GCM 参数、PBKDF2 600000 轮、AAD 绑定方式、密钥管理和 `CipherEnvelope` 格式。

### 13.2 测试

- 新增 `EncryptedChecklistTest`：
  - v2 加密/锁定/解锁往返；分组顺序、勾选状态、备注、原始语音一致；
  - 普通 `RecordEntity`/`BlockEntity` 为空、`encryptedPayload` 无待办明文；数据库文件、WAL、SHM 无标记字符串；
  - 错误密码失败、密文翻转失败；
  - 把 v2 payload 降级为 v1 后，含 Checklist 文档被拒绝；
  - 修改事项、改密、解除加密后 Checklist 仍完整。
- `SecureRecordsTest` 明确断言普通 TEXT/IMAGE 记录仍为 `version=1`，原有解锁、改密、解除加密路径继续通过。
- `ChecklistSafetyTest` 保留 `draftBody` 防覆盖测试。
- 定向：`EncryptedChecklistTest`、`EncryptedEditingTest`、`SecureRecordsTest`、`ChecklistModelTest`、`ChecklistSafetyTest`，21/21 通过。
- 强制全量：31 个测试类、100 个用例，100/100 通过。
- Lint：0 errors / 6 warnings / 3 hints；`scripts/build.ps1` 成功。
- APK：27,377,546 字节，SHA-256 `92F0A21D2F492652CA9663B97905661DB2DE6B07E8F4F9F5F74D9D1E600245BE`。

### 13.3 边界

- 任务 06 已完成，见第 14 节；任务 07 的可读导出、任务 08/09 的 UI 仍未实现。
- 没有真机安全验收；不能把主机 Robolectric 结果称为手机验收。

### 13.4 05-R 复审修复

审查者指出任务 05 的五个边界问题；本轮只修 05-R，不开始 06。

| 问题 | 修复 |
|---|---|
| 中文明文扫描用 ISO-8859-1 搜索中文，存在假阴性 | 改为 UTF-8 字节序列搜索；加密前先对同一 DB/WAL 做阳性对照，要求全部标记可检出；加密后再断言不可检出 |
| `saveUnlocked()` 失败时删除 `newPayload` 全部密文，可能误删复用图片 | 只删除不在 `currentPayload` 中的新密文；新增 SQLite `BEFORE UPDATE` 故障注入测试，确认原记录、原图片密文、原清单均可完整解锁且无新密文遗留 |
| 加密保存绕过 Repository 的 Checklist 约束 | 新增 `ChecklistDocumentRules`，普通保存、`seal()`、`unlock()`、`restoreBatch()` 共用单清单、仅随手记、ID/上限规则；增加 `saveUnlocked` 多清单拒绝测试 |
| v2 文档先经 `JSONObject` 会丢失重复字段 | 抽出 `StrictJson`，`unlock()` 直接严格解析 v2 文档；`ChecklistCodec` 直接解码已严格解析的 payload；增加重复字段、错误类型、v1 降级拒绝测试 |
| `encrypt()` 在 `clearControlledCopies()` 后才验证可序列化 | `encrypt()` 先检查 revision、容量、Checklist 规则并执行文档序列化预检查，再 `finishPendingCleanup()`/`clearControlledCopies()`；增加预检查失败不清理哨兵目录测试 |

05-R 验证：定向 5 类 / 21 用例 21/21；全量 31 类 / 100 用例 100/100；Lint 0/6/3；构建成功；APK SHA-256 `92F0A21D2F492652CA9663B97905661DB2DE6B07E8F4F9F5F74D9D1E600245BE`。

## 14. 任务 06：JSON 备份格式 3（2026-11-26）

### 14.1 格式选择与编解码

- 普通图文记录、v1 加密记录仍写 `schemaVersion=2`。
- 只要存在普通 Checklist 或 `EncryptedPayload.version>=2` 的锁定记录，整份备份写 `schemaVersion=3`。
- 格式 3 的普通 Checklist 块为 `{"id","type":"checklist","payload":{...}}`，payload 与数据库 `BlockEntity.payload` 同构。
- 锁定 Checklist 仍只保存 `encryptedPayload` 密文，blocks 为空；附件仍是 `UUID.bin` 密文。
- 读取接受 1/2/3；格式 1/2 出现 Checklist 或 v2 加密载荷直接拒绝；格式 3 仍读取旧普通记录、v1 密文和附件。
- Checklist payload 复用 `ChecklistCodec` 严格解析；`BackupCodec` 流式读取保留原始重复字段，再交给严格解析器，没有另写一套校验逻辑。

### 14.2 容量、恢复点和撤销

- `BackupLimits` 新增 `blockTextLength`/`recordTextLength`；文字总量包含 Checklist 的完整显示文字，普通保存、加密保存、恢复点和撤销恢复共用同一口径。
- 保留旧超限记录可缩小保存的既有处理；新的 Checklist 不能借助加密状态绕过容量限制。
- `BackupEngine.equivalent()` 支持 Checklist 内容比较和 v2 版本比较；重复导入/冲突预览不再把 Checklist 当未知块。
- 恢复点、撤销恢复、冲突预览、重复导入、附件重映射和事务回滚都使用同一格式选择；含 Checklist 的恢复点自然写格式 3。
- 恢复失败时数据库事务回滚，本机记录和附件引用保持原状。

### 14.3 测试

新增 `ChecklistBackupTest`（6 个用例）：

- 普通 Checklist 格式 3 往返，分组/事项顺序、完成状态、备注、原始语音一致；格式 2 降级拒绝。
- 重复导入、冲突预览、替换、恢复点和撤销；恢复点内容含 Checklist，实际走格式 3。
- 加密 Checklist + 图片：备份只含 v2 密文，恢复到新库后仍用原密码解锁，附件重映射后字节一致。
- 格式 2 中的 v2 加密记录拒绝。
- Checklist payload 重复字段拒绝（严格解析复用）。
- 格式 3 恢复事务失败回滚，本机记录不变。
- 容量测试证明 Checklist 文字计入 `MAX_TEXT_CHARS`。

相关定向测试：`ChecklistBackupTest` 6/6，`BackupRoundTripTest`/`EncryptedBackupTest` 旧格式回归通过；合计 18 个相关用例通过。

强制全量：**32 个测试类、109 个用例，109/109 通过**。
Lint：0 errors / 6 warnings / 3 hints；`scripts/build.ps1` 成功。
APK：27,378,132 字节，SHA-256 `EB13402AFDB39D0513AA306937B73FECA19A949039834642C658E0D1119ADDAF`。

### 14.4 边界

- 任务 07 已完成，见第 15 节；任务 08/09 的待办 UI 未实现。
- 旧 App 不能读取格式 3 中的 Checklist/v2 记录；格式 2 仍保持普通图文/v1 兼容。
- 没有真机验收；恢复点/撤销/附件/事务只在主机 Robolectric 中验证。

### 14.5 06-R 复审修复

| 问题 | 修复 |
|---|---|
| `readJsonValue()` 等整段构造后才校验 | 新增有界构建器，读取每个片段时按 UTF-8 字节检查 `ChecklistLimits.MAX_PAYLOAD_BYTES`，递归时检查 `MAX_JSON_DEPTH`；不再先构造超限字符串 |
| `restoreBatch()` 仍用旧 plainText 总文字 | 改为 `BackupLimits.recordTextLength()`；新增 `requireRestoreTextCapacity()`，`restoreBatch` 实际调用它，测试用精确小数据验证 10/9 边界 |
| 失败清理直接删除新密文 | 新增 `cleanupFailedSeal()`：先查询数据库引用；查询失败则保留；`saveUnlocked`/`rekeyRecord`/`changePassword` 共用。测试覆盖“仍被引用保留、无引用可回收、查询失败保留”，已有事务回滚测试保留 |

说明：最初尝试用 16MiB 真实记录做恢复边界，在 Robolectric/Windows 测试进程中触发原生崩溃；因此改用 `restoreBatch` 实际调用的共享容量函数，用小数据精确验证同一逻辑，避免用不稳定的超大字符串测试代替产品逻辑。

06-R 验证：定向 4 类 / 25 用例 25/25；全量 32 类 / 109 用例 109/109；Lint 0/6/3；构建成功；APK SHA-256 `EB13402AFDB39D0513AA306937B73FECA19A949039834642C658E0D1119ADDAF`。

## 15. 任务 07：TXT/ZIP 可读导出（2026-11-27）

### 15.1 统一渲染

- TXT：分组标题、`[ ]`/`[x]`、事项顺序、备注（下一行“备注：”）和“原始语音记录：”都保留；普通文字和 `[图片：fileName]` 占位顺序不变。
- HTML：Checklist 使用 `<section>`、分组 `<h2>`、`<ul><li>` 和只读 `<input type="checkbox" disabled [checked]>`；备注与原始语音分别标出。
- 所有用户输入（标题、日期/状态文案、Text、分组标题、事项、备注、原始文字、图片文件名）经过 HTML 转义；不引入 JavaScript 或外部资源，图片只引用 ZIP 内部 `../images/`。
- 复制全文使用 `ReadableExport.copyText()`；普通 TXT、系统分享、单次授权明文 TXT 使用 `ReadableExport.text()`；批量可读 ZIP 使用同一 `text()`/HTML 渲染。

### 15.2 安全边界

- 普通 TXT、系统分享、复制全文、批量 ZIP 仍拒绝或跳过 `locked` 记录；内存中已解锁的加密记录仍是 `locked=true`，不会被普通导出。
- 单次授权明文 TXT 仍只对当前解锁记录、单次授权有效；新增 Checklist 渲染不扩大授权范围。
- 原有图片占位、图片文件写入和文字/图片顺序保持；锁定记录只出现在 `skipped-locked.txt` 的 id/date，不出现标题或内容。

### 15.3 测试

新增 `ReadableChecklistExportTest` 5 个用例：

- 中文、英文、换行、特殊字符、HTML 注入、勾选/未勾选、备注、原始语音、TXT 复制路径和图片顺序。
- HTML 转义、只读 checkbox、无 script/外部资源、图片内部引用、分组/事项顺序。
- 锁定记录即使内存中带 blocks 也不进入 ZIP；`skipped-locked.txt` 不泄漏标题/正文。
- 空白占位事项不生成 TXT/HTML checkbox；空分组不生成空标题/列表。
- 仅备注事项按 progress 计入；sourceText 末尾换行/空格在 TXT/HTML/复制中保留。

强制全量：**33 个测试类、114 个用例，114/114 通过**。
Lint：0 errors / 6 warnings / 3 hints；`scripts/build.ps1` 成功。
APK：27,378,132 字节，SHA-256 `0425DA11673BE802AC9F808BE57F4E4B9D2717783EC706A8DA0F6889A07386B8`。

### 15.4 边界

- 任务 08/09 的待办阅读/编辑 UI 未实现。
- 16MiB 恢复边界的 Robolectric/Windows 环境限制已记录到任务 17/18；最终回归和真机验收仍需实际执行。
- 没有真机导出验收；HTML 只在主机 Robolectric 中验证。

### 15.5 07-R 可读导出边界修复

| 问题 | 修复 |
|---|---|
| 空白占位事项被导出为 checkbox | 新增 `ChecklistItem.hasContent()`，与 `progress()` 共用“文字或备注至少一项非空”的条件；TXT/HTML 都过滤空白事项 |
| 空分组输出空标题/空列表 | 无标题且无有效事项的分组跳过；有标题但无有效事项只保留标题，不生成 `<ul>` |
| `checklistText()` 的 `trimEnd()` 吃掉 sourceText 末尾空白 | 改为分组块组合，不对整个结果 `trimEnd()`；原始语音末尾空格和换行原样进入 TXT/HTML/复制全文 |

新增测试：空白占位不出 TXT/HTML checkbox、空分组不出空标题/列表、仅备注事项按 progress 计入、source 末尾空白保留；原有 TXT/HTML/复制全文/图片顺序测试继续通过。

07-R 验证：定向 `ReadableChecklistExportTest` 5/5；全量 33 类 / 114 用例 114/114；Lint 0/6/3；构建成功；APK SHA-256 `0425DA11673BE802AC9F808BE57F4E4B9D2717783EC706A8DA0F6889A07386B8`。

## 16. 任务 08：待办阅读与快速勾选（2026-11-28）

### 16.1 UI 与交互

- 独立 `feature/checklist/ChecklistViews.kt`：
  - `ChecklistReadView` 按分组显示复选框、事项、备注、完成进度和原始语音；已完成事项使用删除线和低饱和度文字，不隐藏/删除。
  - `ChecklistCardSummary` 在首页只显示清单标题和“已完成 x/y 项”，不展开事项。
- `feature/checklist/ChecklistController.kt`：
  - 点击后立即显示乐观完成状态；
  - 使用串行 Channel 队列处理快速连续点击，每个保存读取当前 active revision；
  - 普通记录调用 `RecordRepository.save`，加密解锁记录调用 `SecureRecords.saveUnlocked`，不把明文写入普通块；
  - 保存失败清空乐观状态并显示明确错误，界面回到上次保存状态。

### 16.2 数据边界

- `RecordState` 只新增窄的 `saveChecklist()`/`applyChecklistEntry()` 桥，不把 Checklist UI 状态塞回大 State。
- 所有保存使用 revision；队列中的每个请求使用保存后的最新 revision。
- 加密记录仍保持 `locked=true`，普通数据库字段为空；快速勾选走 `SecureRecords.saveUnlocked`。
- 原有日记、普通随手记、图片、加密阅读/编辑入口未改。

### 16.3 测试

- `ChecklistReadingTest` 11 个用例：快速连续勾选、新 State 重读、加密保存、故障回滚、离开后打开另一条、立即编辑、后台锁定、关闭队列排空。
- `ChecklistViewTest` 2 个用例：阅读页进度/复选框/原始语音折叠、首页摘要不展开事项。
- 定向：13/13。
- 强制全量：35 个测试类 / 127 个用例，127/127 通过。
- Lint：0 errors / 6 warnings / 3 hints；`scripts/build.ps1` 成功。
- APK：`dist/jianji-0.6.1-preview-debug.apk`，27,324,299 字节，SHA-256 `4F3B5F1EFB202C41DE86CE354E54E4601A73FDD2E16636B1907E9456C5A7A4FA`。

### 16.4 边界

- 只实现阅读和快速勾选；新增、编辑、删除事项已由任务 09 实现。
- 没有真机快速点击/加密编辑验收；主机 Robolectric 结果不能替代设备验收。

### 16.5 08-R 加密内存与队列生命周期修复

| 问题 | 修复 |
|---|---|
| 加密勾选后明文残留在 entries | `ChecklistSaveResult` 区分 `stored` 密文投影和 `view` 解锁视图；`applyChecklistEntry` 只把 stored 写入 entries，active 仅在解锁 READ 状态使用 view |
| 锁定/返回/切后台可能取消待办保存 | Controller 改由 RecordState 的 ViewModel scope 持有；锁定/返回/切后台先 `flush()` 队列，完成后才清理敏感内存 |
| 页面销毁关闭队列丢失请求 | ReadScreen 不再 close 页面级 Controller；`close()` 只关闭队列入口，让已入队请求排空；ViewModel 销毁由 ViewModel scope 管理 |
| 异步保存后重新写回明文 | 保存完成时若记录已锁定或 page 不是 READ，只应用 stored 密文投影 |
| 原始语音一直展开 | 阅读页默认折叠，点击按钮展开；不干扰 checkbox |

新增/更新测试：

- 快速勾选后立即离开阅读页，重新打开状态正确；
- 快速勾选后立即锁定，active/entries 无标题/正文/Checklist 明文，重新解锁勾选状态正确；
- entries 保存后始终是 locked/空 title/body/blocks；
- Controller 关闭后已入队请求仍完成；
- 保存失败回滚、原始语音折叠、阅读进度/首页摘要继续通过。

08-R 验证：定向 8/8；全量 35 类 / 122 用例 122/122；Lint 0/6/3；构建成功。

### 16.6 08-R2 保存生命周期与锁定可见性

| 问题 | 修复 |
|---|---|
| 普通记录快速勾选后返回/打开另一条会丢请求 | `back/open/edit/newEntry` 先等待 Controller 队列排空；切换期间到达的打开请求排队，避免用旧 active 打开 |
| 快速勾选后立即编辑读到旧状态 | `edit()` 先 flush，再以更新后的 active 构建编辑器；不会复制旧 Checklist |
| 锁定后明文界面仍等待 flush | 加密锁定/后台先 `hideSensitiveView()`：立即隐藏并禁止新操作，再排空已接受保存；active 直到保存完成才清空 |
| busy/securityBusy 永久忽略锁定 | 锁定请求期间立即设置 `sensitiveHidden` 隐藏明文，同时把锁定排队；操作 finally 后重新触发，结束时清理会话 |
| flush 忽略超时/失败 | `FlushResult` 区分 COMPLETED/FAILED/TIMED_OUT/CANCELLED；超时/取消会记录失败，未成功处理的请求不会标记 SAVED |
| 保存状态不可见/矛盾 | Controller 暴露 `status`，Checklist 阅读页只显示“待办保存中…/待办已保存/待办保存失败”，不再同时显示“已保存到本机”；错误不随页面/锁定静默清除 |

新增测试：

- 快速勾选后立即返回并打开另一条记录，原记录状态正确；
- 快速勾选后立即进入编辑，编辑器拿到最新勾选状态；
- 保存期间切后台，敏感界面立即隐藏，完成后不恢复明文；
- 保存失败时 `flush` 返回 FAILED，状态不误报成功；
- 短超时测试确认 `flush` 返回 TIMED_OUT，不误报完成。

08-R2 验证：定向 13/13；全量 35 类 / 127 用例 127/127；Lint 0/6/3；构建成功。

## 17. 任务 09：待办清单编辑（2026-11-28）

### 17.1 入口与编辑

- 随手记列表头部新增「＋ 待办清单」；原 FAB 仍新建普通随手记，不新增主栏目。
- 新建清单默认一个空分组和一个空事项；标题复用记录标题；空白清单由 Repository 的 `isBlankContent()` 返回 revision 0，不落库。
- `ChecklistEditor` 支持分组名称、事项文字、备注、完成状态、增删分组/事项；原始语音只读且默认折叠。

### 17.2 保存与安全

- 所有修改调用现有 `changed()` debounce 自动保存；使用当前 revision。
- 加密清单继续走 `SecureRecords.saveUnlocked()`，不添加明文数据库列。
- 含 Checklist 的随手记在阅读页隐藏「转成日记」；Repository 继续拒绝转换。
- `SensitiveContentGate` 在 `JianjiApp` 的 READ/EDIT 页面入口统一遮挡敏感内容，后台锁定期间 EditorScreen 不会渲染标题/正文/图片。

### 17.3 测试

- `ChecklistEditingTest` 3 个用例：空白清单不落库与 CRUD/顺序、加密保存与原始文字保留、保存失败保留草稿并报错。
- `ChecklistViewTest` 4 个用例：阅读进度/勾选与原始语音折叠、首页摘要、隐私遮罩、编辑器增删改。
- 定向：7/7。
- 强制全量：37 个测试类 / 135 个用例，135/135 通过。
- Lint：0 errors / 6 warnings / 3 hints；构建成功。
- APK：27,324,299 字节，SHA-256 `4F3B5F1EFB202C41DE86CE354E54E4601A73FDD2E16636B1907E9456C5A7A4FA`。

### 17.4 边界

- 不实现拖拽排序；未新增截止日期、提醒、优先级、标签等。
- 无真机编辑/后台锁定验收；主机 Robolectric 结果不能替代设备验收。

## 18. 任务 09-R：延迟锁定与输入限制（2026-11-29）

### 18.1 延迟锁定

- `clearSensitiveMemory()` 统一清除 `deferredLock`；任何主动结束解锁会话的操作（rekey、改密、解除加密、失败清理）都不会把旧锁请求带到下一次会话。
- 新解锁成功时显式清空旧的 `deferredLock`；`rekeyActive()` 在会话已清理时清理旧请求，在会话仍保留时执行未完成锁定。
- 覆盖 rekey 和改密期间的 `onBackground` 场景，重新解锁后不会被旧请求立即锁定。

### 18.2 输入限制

- 编辑器输入层按 `ChecklistLimits` 拒绝超长输入：分组标题 200、事项文字 500、备注 500 字符。
- 超限时保留原内容并显示明确提示，不静默截断已有有效内容。
- 新增编辑器超限 Compose 测试。

### 18.3 验证

- 定向：`SecurityDeferredLockTest` 2/2、`ChecklistEditingTest` 3/3、`ChecklistViewTest` 5/5，共 10/10。
- 强制全量：37 个测试类 / 135 个用例，135/135 通过。
- Lint：0 errors / 6 warnings / 3 hints；构建成功。
- APK：27,324,299 字节，SHA-256 `4F3B5F1EFB202C41DE86CE354E54E4601A73FDD2E16636B1907E9456C5A7A4FA`。

## 19. 任务 10：AI 整理输出契约（2026-11-29）

- 新增 [10-AI-CONTRACT.md](10-AI-CONTRACT.md)，包含：
  - 严格 JSON Schema（顶层只有 `title/sections/referenceNotes/uncertainItems`，未知字段拒绝）；
  - Prompt 模板（输入作为 `<source>` 数据，不执行其中指令）；
  - 字段类型/长度/数量表，和 `ChecklistLimits` 对齐；
  - 重复任务合并、无任务、研究思路、不确定项、恶意注入、超长/非法 JSON 的测试样例与预期；
  - `referenceNotes`/`uncertainItems` 映射到一个现有 `DocumentBlock.Text` 块，不新增数据库/加密/备份字段；
  - App 自己保存 `sourceText`，AI 不返回 `sourceText`/`completed`/`id`。
- 本步不修改 `AiClient`、`AiViewModel`、`ConnectionStore`、UI，不发送真实 API 请求，不实现任务 11。
- 无源码变更，沿用任务 09-R 的验证：全量 135/135、Lint 0/6/3、构建成功。

## 20. 任务 10-R：契约复审修正（2026-11-29）

- 样例 2 改为三个完全相同的“买牛奶”，只合并为一条；新增 2B“买牛奶；买低脂牛奶”，要求保留两个不同约束。
- 样例 1 明确保留“明天”“三篇”“低脂”等原文已有时间/数量/对象/限定条件；Prompt 同步禁止编造或擅自删除。
- 输入边界从 `<source>{{SOURCE_TEXT}}</source>` 改为 system 规则 + user JSON `{"version":1,"task":"organize_checklist","sourceText":"..."}`；原文中的 `</source>`/`<system>` 只是 JSON 字符串内容。
- 新增包含伪造 `</source>`、`<system>` 和注入文字的测试样例及实际 JSON user message。
- 科研分类改为按语义：明确研究行动（研究正电子 FD、分析电子质子恢复时间、学习 Parker 方程）可以是待办；仅兴趣/猜测进入 referenceNotes，不再凭“研究”二字机械分类。
- 本步只改文档，未改 `AiClient`/`AiViewModel`/`ConnectionStore`/UI，未发送真实请求。

## 21. 任务 10-R2：角色边界修订（2026-11-29）

- 删除“若服务只支持单条消息，把 system 规则和 user JSON 拼接”的降级方案。
- 强制 AI 整理使用独立的 system/user 消息角色，复用现有 `AiClient` 的 `ChatTurn` system/user 能力；无法保留角色分离的服务不启用该功能。
- 明确 JSON 序列化只保护数据结构和字符串边界，不能保证模型免受提示注入；严格解析只校验输出结构，最终把关由预览和人工确认完成。
- 本步只改文档，未修改 `AiClient`、`AiViewModel`、`ConnectionStore` 或 UI，未发送真实请求。

## 22. 任务 11：AI 整理服务接入（2026-11-29）

- 新增 `ChecklistOrganizeService`，复用已保存的 `SavedConnection`、`AiClient`、`DiagnosticTrace`；`AiViewModel` 暴露服务入口，不建立第二套配置系统。
- Chat Completions：system/user 两条独立消息；Responses：system 内容写入 `instructions`，`input` 仅含 user JSON，避免与聊天默认 instructions 冲突。
- 仅处理未锁定、非日记、无 Checklist 的当前随手记文字；图片、其他记录和聊天历史不进入请求。
- 严格解析 10 契约：未知字段、重复键、错误类型、空分组/空事项、超限拒绝；输入超过 10,000 字直接拒绝。
- 支持 consent 服务地址提示、取消、超时、HTTP 错误、空响应、非法 JSON；诊断日志不写密钥、原文或模型内容。
- 定向：`ChecklistOrganizeServiceTest` 12/12；全量：38 类 / 147 用例 147/147；Lint 0/6/3；构建成功。
- APK：27,324,299 字节，SHA-256 `2881F28282072B25163B55809CA4B8492DB7D16C75C201413CF11C1B09843E50`。
- 未完成：任务 12 的预览/确认/保存 UI；本步未发真实 API 请求。

## 23. 任务 11-R：读取线程与授权修复（2026-11-29）

- 响应头等待和正文读取都改到 `Dispatchers.IO`；协程 Job 完成/取消会取消底层 OkHttp Call，覆盖正文读取阶段。
- `withTimeout` 能中断正文读取；取消时正确 close Response，不吞 `CancellationException`。
- 新增 `NETWORK_ERROR`；DNS/连接中断等 IOException 不再归为 `SCHEMA_ERROR`，同时保留 HTTP/TIMEOUT/INVALID_JSON/SCHEMA 区分。
- 新增延迟流式读取线程、正文取消、正文超时、正常关闭和网络失败测试。
- 授权边界已写入 `11-AI整理服务接入.md`：确认地址必须等于实际请求地址；配置变化后重新确认；长期 consent 不能授权任意地址。
- 定向：`ChecklistOrganizeServiceTest` 16/16；全量：38 类 / 151 用例 151/151；Lint 0/6/3；构建成功。
- APK：27,324,299 字节，SHA-256 `B0EA1002F037E32C149A1A75A498C2F3839CA78178210299AC697ED8E6B497FA`。

## 24. 任务 11-R2：及时取消修复（2026-11-29）

- 改用单个 `suspendCancellableCoroutine` 覆盖请求和正文读取；OkHttp 后台回调线程读取响应体，完成后 resume。
- `invokeOnCancellation { call.cancel() }` 在取消进入时立即触发，不再等 Job 完成；`withTimeout` 能中断正文阻塞。
- Response 在正常、异常、取消竞态中关闭；不吞 `CancellationException`；保留 `NETWORK_ERROR` 分类。
- 测试使用 5 秒延迟正文和正文读取开始锁存，验证取消在 1 秒内结束；超时测试同时断言实际耗时。
- 全量：38 类 / 151 用例 151/151；Lint 0/6/3；构建成功。
- APK：27,324,299 字节，SHA-256 `21E5E241ECA204B0DE53BE43082D5DC2899EFEE8914EA62AFCDBE623BE89D0F1`。

## 25. 任务 11-R3：Source.read 锁存修复（2026-11-29）

- 删除读取前钩子；测试用自定义 ResponseBody/Okio Source，在真正的 `Source.read()` 入口释放 CountDownLatch，证明取消发生在正文阻塞期间。
- 取消测试使用 5 秒阻塞正文，要求 Call 取消、协程结束、Response 关闭都在 1 秒内；超时测试同样检查实际耗时。
- `onResponse` 的 `catch (Throwable)` 改为 `catch (Exception)`，避免把 JVM 严重错误当作普通请求失败。
- 全量：38 类 / 149 用例 149/149；Lint 0/6/3；构建成功。
- APK：27,324,299 字节，SHA-256 `4BB6A81B801A1A27258ABC29514CEC9AA2AF1E428909A8AB0D40F73FF66329D7`。

## 26. 任务 11-R4：真实网络延迟测试（2026-11-29）

- 删除 ObservedBody 的 release 锁存及人工释放；使用 MockWebServer `setBodyDelay(5s)` 让真实网络正文迟到。
- ForwardingSource 只在第一次 `Source.read()` 入口释放 bodyStarted，然后直接 `super.read()`，取消/超时测试不再人为放行。
- 取消/超时测试验证 Call 取消、协程结束和 Response 关闭在 1 秒内完成；业务网络实现未改。
- 全量：38 类 / 149 用例 149/149；Lint 0/6/3；构建成功。
- APK 未变：27,324,299 字节，SHA-256 `4BB6A81B801A1A27258ABC29514CEC9AA2AF1E428909A8AB0D40F73FF66329D7`。

## 28. 任务 12–15 功能批次（2026-11-29）

- 12 AI 预览与保存 `42b1c70`：仅普通未加密随手记显示入口；确认服务地址后才请求；预览可编辑，确认后才替换为 Checklist；sourceText 保留，取消/失败/冲突不改原文；空任务不保存。
- 13 搜索数据层 `d3dc1a2`：内存匹配标题、正文、Checklist 分组/事项/备注/原始语音；锁定记录不检查；无 FTS/缓存/网络。
- 14 搜索 UI `c54c394`：首页标题下防抖搜索，结果跨 Tab，显示类型/时间/摘要，点击 `state.open`，清空恢复 pager。
- 15 字数统计 `8504474`：Android ICU grapheme 计数，排除空白，Emoji/旗帜/ZWJ 组合按可见字符；待办编辑显示完成进度。
- 集成检查：AI 保存走现有 revision/persist；搜索点击不绕过锁定边界；字数只读 draft，不改保存逻辑。
- 批次全量：41 类 / 165 用例 165/165；Lint 0/6/3；构建成功。
- APK：27,257,932 字节，SHA-256 `9CE6080665A3C77D30A3E24C1D5C879845416222C349A0FB8261F0F5CD256CB1`。
- 未完成：任务 16–18；无真机验收，AI 服务仍为 MockWebServer 测试。

## 30. 修复批次 12-R/13-R/15-R 与任务 16 文档（2026-11-29）

- 12-R `f71e7ae`：请求前保存并冻结 entryId/revision/localVersion/sourceText/连接快照；统一 `organizeSourceText`；预览保存拒绝草稿、revision、localVersion、配置变化；离开编辑页取消请求；API Key 仅在 ViewModel 私有 pending 配置中；确认文案改为只发送正文。
- 13-R `6f2872a`：`snapshotFlow(query, entries)` + `collectLatest` + 250ms 防抖；entries 内容变化立即触发重算；新增同数量内容刷新 Compose 测试。
- 15-R `5bbd0c2`：SDK 26/35 家庭 Emoji、肤色、旗帜、组合字符测试；NBSP/figure space 等 Unicode 空白明确排除。
- 任务 16：README 更新 AI 整理/搜索/字数及隐私边界；design 增加实现决定；ai-guide 增加连接配置、确认快照、Mock 测试边界；learning 增加快照/刷新/Unicode 经验。
- 任务 17：最终数据见第 31 节；全量 43 类 / 176 用例 176/176；真机未验收。

## 31. 任务 17 主机集成回归（2026-11-30）

- 强制全量：43 类 / 176 用例 176/176，0 失败。
- Lint：0 errors / 6 warnings / 3 hints。
- Debug APK 构建成功：`dist/jianji-0.6.1-preview-debug.apk`，27,457,416 字节，SHA-256 `D896E8C04E49D33B5C3CE12491583B8A154EE023EF33148FCFD620DF0CC96082`。
- 版本：versionCode 12 / versionName `0.6.1-preview`。
- 数据库 schema 无变化：`3af64ff..HEAD` 下 `app/schemas` 与 database 源码无 diff。
- 集成检查：AI、搜索、字数变更未改加密/备份/导出格式；原有功能测试通过。
- 详细报告：[verification-task12-17.md](../../verification-task12-17.md)。
- 真机清单：[PHONE-CHECK-task12-17.md](../../PHONE-CHECK-task12-17.md)；**未执行任务 18 真机验收**。

## 32. 修复批次 12-R2/12-R3/13-R2/15-R2（2026-11-30）

- 12-R2 `9967310`：新增 `OrganizeRequestState` 代次；开始/取消/清理推进代次，旧请求不能写 preview/error/busy；增加 A 取消→B 启动→A 延迟返回测试。
- 12-R3 `4c0113e`：`prepareAiOrganize()` 保存阶段短暂冻结编辑/导航，committedVersion == localVersion 才返回；增加并发编辑测试；网络阶段不冻结。
- 13-R2 `7afc983`：新增 Compose 测试，记录总数不变原地锁定后旧结果/摘要立即移除，记录保持 locked 且标题为空。
- 15-R2 `5914663`：U+0085 NEXT LINE 排除；SDK 26/35 测试。
- 最终结果：43 类 / 176 用例 176/176；Lint 0/6/3；APK 27,457,416 字节，SHA-256 `D896E8C04E49D33B5C3CE12491583B8A154EE023EF33148FCFD620DF0CC96082`。
- 未完成：真实 AI 服务/密钥未联调；任务 18 真机验收未执行；Mock 测试不能替代真实服务/真机。

## 33. 任务 19–27 功能批次（2026-12-04/05）

- 19 `48dafa7`：清理记录菜单/说明，首页放大镜搜索、关闭/返回清空恢复。
- 20 `696b07d`：正文末尾 stats/数据库路径、光标末尾、BringIntoView/IME。
- 21 `c1828aa`：结构化 spans/style，payload 持久化，加密文档 v3，富文本工具栏和 HTML。
- 22 `563440b`：取消图片固定张数限制，待办默认零事项。
- 23 `f55d1c4`：Room 3→4（pin/trash/hint）、schema4、备份4兼容1/2/3。
- 24 `e375a86`：回收站软删除/恢复/永久删除和置顶。
- 25 `2f234d3`：本机密码提示，不进入备份。
- 26 `e4dbc66`：versionCode 13/0.7.0、签名一致、升级说明。
- 27：全量 46 类 / 186 用例 186/186；Lint 0/6/3；APK 27,393,976 字节，SHA-256 `64D01EF8BA2FA3B216BA1500B1EBB83EBB4E5EEC38723728BFF985632F91D637`。
- 未完成：真实 AI 服务/密钥、真实覆盖升级、任务18真机验收；Robolectric/Mock 结果不能替代真机/真实服务。

## 34. 27-R1 审查修复（2026-12-05）

- 生产 Repository 删除残留 12 图限制；真实 Room 测试覆盖 14 图、加密 14 图锁定/解锁、schema4 备份往返。
- 永久删除先提交 DB 事务，再按最新引用删除文件；失败保留可重试清理状态；事务失败/共享附件/密文与 verifier 测试通过。
- `TextBlockCodec` 写入/读取统一 MAX_SPANS 与范围校验，`StrictJson` 拒绝重复/未知/错误类型；非法导入不改现有记录。
- 节标题/引用/编号按当前或选中段落拆分应用，保留文字、span、selection、焦点；编辑/阅读显示连续编号。
- 文档明确普通图片 1GiB 全局上限与单条加密记录 64MiB 解锁上限；补充 debug.keystore 安全备份提醒。
- 最终全量/Lint/APK 数据：47 类 / 196 用例 196/196；Lint 0/6/3；APK 27,603,818 字节，SHA-256 `FCA57D567546C6734A422C3C88D15087269FDE45C731665A26B5D52E649BB934`；签名证书与旧版一致。
- 未完成：真实 Android 真机验收、真实 AI 服务/密钥、真实覆盖升级；不能把 Robolectric/Mock 结果说成真机/真实服务。

## 35. 27-R2 审查修复（2026-12-06）

- 持久化普通图片/密文待清理日志；DB 删除提交后重查记录、加密载荷、verifier 引用再清理；失败跨进程保留，数据管理可重试。
- UI 明确“记录已删除，附件清理待完成”；普通图片与 `.bin` 密文分离处理。
- 有序编号按段独立 block，编辑/阅读连续编号一致，修正多段选择与下一段边界。
- BackupEngine 完整恢复 14 张图片到新 Room 测试。
- 最终 47 类 / 203 用例 203/203；Lint 0/6/3；APK 27,608,456 字节，SHA-256 `BA5C9001C1959437E2FC4F1B9ABCF56E6F93E4BCA1207AF42CBD81AF67F9108F`。
- 未做真机/真实 AI 服务测试。

## 36. 27-R3 审查修复（2026-12-06）

- 清理日志改为 DB 删除前持久化普通/密文候选；临时文件 + fd.sync + 原子替换；不吞异常；损坏或非法日志报错并停止自动删除。
- 重试前重查全部引用；删除成功后才移出日志；UI 显示日志/文件清理失败，cleanupBusy 始终复位。
- 阅读页与编辑页共享旧版多行 ORDERED 段落归一化和连续编号；空白跳过、其他样式结束序列。
- 最终 47 类 / 209 用例 209/209；Lint 0/6/3；APK 27,607,337 字节，SHA-256 `7C560DFDE47000AC571F1B3A46C8FF556F68307CC1794AC9281F8D1C32BC6BA3`。
- 未做真机/真实 AI 服务测试。

## 37. 27-R4 并发安全与编号边界（2026-12-06）

- 普通图片清理日志使用进程级 Mutex，覆盖合并/持久化/DB 删除/引用检查/清理；多实例共用。
- 密文日志 add/cleanup 受 SensitiveOperations.mutex；固定锁顺序；普通图片不处理 `.bin`。
- 回收站永久删除/重试串行，UI busy；并发候选丢失测试通过。
- 有序编号修正空白 NORMAL/HEADING/QUOTE 边界。
- 最终 47 类 / 212 用例 212/212；Lint 0/6/3；APK 27,607,732 字节，SHA-256 `043CCFABFB17CB8E59CB9E653F0DC4A60D2CB6CCB7488A42CCF530B065B8EFB1`。
- 未做真机/真实 AI 服务测试。

## 38. 0.7.1 迁移热修复（2026-12-06）

- 修复生产 factory 漏注册 `MIGRATION_3_4`；新增唯一 `JianjiDatabase.open`，factory 只调用它。
- 真实 schema 3 经生产入口迁移到 4，验证记录、正文、图片引用、加密载荷、verifier、pin/trash/hint 默认值。
- 启动加载失败增加 Log.e 元数据，不记录用户正文、密码、Key、密钥、提示。
- versionCode 14 / 0.7.1-preview；APK 27,358,248 字节，SHA-256 `C12BB475B0685AB4C05E6DDC38ED6027A199221E068BD604BAE7DD2C14C7B03E`；签名与旧版一致。
- 未改 schema 4 SQL、备份/加密格式；未做真机/真实 AI 测试。

## 39. 0.7.6 卡片/待办/导出/桌面组件（2026-12-08）

- 记录卡片长按菜单、三点右对齐、紧凑四行布局、顶部留白缩小。
- 待办复选框首行对齐、左侧缩进、删除备注、分组整行自选颜色、删除确认。
- 移除数据库路径；批量导出支持多选/合并/JSON/TXT/逐条。
- 新增桌面待办小组件（最多5条未完成）。
- 217/217；Lint 0/8/3；APK 28,053,114 字节，SHA-256 `607F81F3F7DFD95E268A8DF52D6CFD720AA7AF296E7CFD2E4D3F1B35263E5B91`。
- 未做真机/组件实际添加验收。

## 40. 未开始

任务 18 真机验收未开始。不能用 Robolectric 替代真实 Android 设备验证；不得宣称真机验收完成。
