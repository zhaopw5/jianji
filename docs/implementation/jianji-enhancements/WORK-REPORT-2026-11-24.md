# 简记增量功能工作报告（任务 01–04）

- 报告日期：2026-11-24
- 审查范围：审查者提供的 `docs/implementation/jianji-enhancements/` 指导书中的任务 01–04
- 当前分支：`work/record-encryption`
- 代码提交：`affad7149d874ad9d090ec12246ffe8f7ba141ce`
- 基线提交：`45c351c4ef2b97147e64ec5b5cc21b9f5dd22f5d`
- 仓库：https://github.com/zhaopw5/jianji
- 当前版本：`0.6.1-preview`（versionCode 12，未改版本号）

## 1. 结论

任务 01–04 已完成并推送：

1. **01 基线审查**：确认本地与 GitHub 基线一致，建立可复查的构建/测试结果。
2. **02 产品与数据模型方案**：产出 `DATA-DESIGN.md`，7 项产品/格式决定经用户确认（全部按推荐）。
3. **03 数据模型与 Room migration**：新增 `DocumentBlock.Checklist`、`ChecklistCodec`、`BlockEntity.payload`、Room schema 3 和 `MIGRATION_2_3`。
4. **04 Repository 映射**：`load/persist/restoreBatch` 已支持 Checklist；`plainText()` 明确纳入待办文字；新增 Repository 测试。

**任务 05–18 未开始。** 目前待办只能在 DAO/编解码器/Repository 层读写，还不能从 App UI 创建或查看；加密、备份、导出和 UI 对 Checklist 仍是显式“未实现”保护分支。这不是待办功能已完成，而是按指导书逐任务推进到第 4 步。

## 2. 仓库与提交状态

| 项目 | 值 |
|---|---|
| 分支 | `work/record-encryption` |
| 代码提交 | `affad71`（本报告将另提一个文档提交） |
| 本轮复审修复 | 2026-11-26，随本轮复审提交一并推送 |
| 与远端 | 历史远端为 `9bd0855`；本轮复审修复随后单独提交并推送 |
| 工作区 | 本轮复审修复已提交；根目录计划 ZIP `jianji-enhancement-plan-2026-11-24.zip` 未跟踪 |
| 版本 | `0.6.1-preview`，未改 versionCode/versionName |
| 数据库 | schema 3（从 2 显式迁移） |
| 备份格式 | 仍为 2（待办备份在任务 06 处理） |
| 加密载荷 | 仍为 version 1；待办加密在任务 05 处理 |

指导书目录 `docs/implementation/jianji-enhancements/` 已随代码提交，包括审查者提供的 00–18 文件和本次新增的 `BASELINE.md`、`DATA-DESIGN.md`、`PROGRESS.md`。

## 3. 任务完成情况

| 任务 | 状态 | 主要产出 | 验证 |
|---|---|---|---|
| 01 基线审查 | 完成 | `BASELINE.md` | 基线 77 用例；首次强制全量有 1 次 UI 超时，隔离与第二次全量通过 |
| 02 产品与数据模型方案 | 完成 | `DATA-DESIGN.md`；7 项决定已确认 | 仅设计，无代码/测试 |
| 03 数据模型与迁移 | 完成 | Checklist 类型、Codec、`payload`、schema 3、`MIGRATION_2_3` | 定向 9/9；全量 85/85 |
| 04 Repository 映射 | 完成 | `load/persist/restoreBatch`、`plainText`、Repository 测试 | 定向 5/5；全量 90/90 |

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

> 2026-11-26 复审修复后更新。本轮修复随复审提交一并推送；本节数字来自复审后的强制全量、Lint 和构建。

| 项目 | 结果 |
|---|---|
| 全量单元测试 | 30 类 / 96 用例，96 通过，0 失败 |
| Lint | 0 errors / 6 warnings / 3 hints（既有提示） |
| `assembleDebug` | BUILD SUCCESSFUL |
| APK | `dist/jianji-0.6.1-preview-debug.apk`，27,300,451 字节，SHA-256 `1CB73EED3DA45D6ED84601D29BB6CE0B5F0C48B41BD1FD1EC71EBDF99D38ABA7` |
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
- 测试：`ChecklistModelTest`、`ChecklistMigrationTest`、`RecordRepositoryChecklistTest`、`ChecklistSafetyTest`、`SecurityMigrationTest`。
- 文档：`BASELINE.md`、`DATA-DESIGN.md`、`PROGRESS.md`、`docs/learning.md`。

## 10. 已知边界与风险（请审查者重点看）

1. **功能尚未端到端可用**：没有待办 UI、没有加密/备份/导出支持；任务 05–08 未开始。不能把本报告理解为“待办功能完成”。
2. **保护分支是刻意失败**：加密/备份/导出遇 Checklist 会抛错；编辑/阅读页已改为明确的“尚未实现”提示，不再静默留空。请检查这些分支是否只影响 Checklist、不影响旧 Text/Picture。
3. **备份/加密格式尚未升级**：当前备份仍写格式 2，加密仍为 payload v1；待办备份/加密是任务 05/06 的内容。设计文档中的格式 3 与 payload v2 尚未实现。
4. **旧 App 兼容**：任务 03/04 没有改变 schema 2 旧记录的读取；旧 App 仍能读普通备份/普通加密记录。含 Checklist 的数据目前无法通过 App 备份/加密，因此还谈不上旧 App 兼容。
5. **draftBody 已加保护**：含 Checklist 时 setter 拒绝整段替换并设置明确错误；真正的 Checklist 编辑接口仍待任务 08/09。
6. **进度规则已明确**：`progress()` 只统计有文字或备注的事项；空白占位不计入分母。该规则已写入代码注释、设计文档和测试。
7. **测试稳定性**：任务 01 曾出现一次 10 秒 UI 等待超时，隔离和第二次全量通过；本轮全量 96/96 通过，但 UI 等待抖动仍需在任务 17 前继续观察。
8. **未做真机**：所有结果为主机 Robolectric/构建；没有手机安装、迁移、选择器或性能证据。

## 11. 审查建议

建议对照 `affad71` 提交和本轮复审修复提交检查：

- `3.json` 是否只多出 `payload`，旧表/索引是否未变；
- `MIGRATION_2_3` 是否只 `ALTER TABLE ADD COLUMN`，无回填/清库；
- `ChecklistCodec` 是否真正拒绝重复键、数字冒充字符串和 `version` 非 1 的情况；
- `RecordRepository.toBlock/toEntity` 是否覆盖所有字段组合，未知组合是否失败；
- `plainText()` 是否把原始文字/备注纳入正文，以及锁定记录是否确实跳过普通块；
- `RecordRepositoryChecklistTest` 是否覆盖创建、修改、勾选、排序、恢复、冲突、删除、单清单上限和旧记录回归；
- `SecureRecords.encrypt()` 是否在 `finishPendingCleanup()`/`clearControlledCopies()` 之前拒绝 Checklist；
- `RecordScreens` 的 Checklist 分支是否有明确提示，`draftBody` 是否拒绝覆盖，`progress()` 是否排除空白事项；
- 加密/备份/导出/UI 的保护分支是否只对 Checklist 生效，是否会在任务 05–08 被正确替换。

## 12. 复审修复（2026-11-26）

审查者指出 6 个问题；本轮只做修复，不开始任务 05–18。修复随本轮复审提交一并推送。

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
- `ChecklistSafetyTest`（新增）：
  - 在三个受清理目录放哨兵文件，确认 Checklist 加密失败不会删除它们；
  - 通过 `RecordState` 验证 `draftBody` 不会替换 Checklist。
- 定向：4 个测试类、19 个用例，19/19 通过。
- 强制全量：30 个测试类、96 个用例，96/96 通过。
- Lint：0 errors / 6 warnings / 3 hints；`scripts/build.ps1` 成功。
- 定向测试第一次有 1 个断言失败：我用 `JSONObject.put("version", 1.0)` 造样例，`org.json` 把它序列化成 `1`，解析器接受后断言未抛错；改成 `1.5` 后通过。这是测试样例构造问题，不是解析器把 `1.0` 当成了合法版本。

## 13. 未开始

任务 05–18 均未开始。下一步按指导书是任务 05（加密序列化兼容）；在用户明确指定前不自动实施。
