# 简记待办数据模型与产品方案（任务 02）

日期：2026-11-24
任务文件：`02-产品与数据模型方案.md`
状态：**方案已完成，并经用户于 2026-11-24 确认（第 1–7 项全部按推荐）；尚未修改任何 Kotlin 业务代码或数据库。**

本方案以当前 HEAD `45c351c`（0.6.1-preview，Room schema 2，备份格式 2）为准。目标是用最小的跨层改动，让待办进入现有“记录 + 有序内容块”模型，同时不破坏已有日记/随手记、加密记录、备份 1/2 和用户数据。

## 0. 推荐方案一句话

在现有 `DocumentBlock` 中新增 `Checklist` 块，整份清单（分组、事项、完成状态、原始文字、补充说明）作为**一个内容块**保存在 `BlockEntity` 新增的可空 `payload` 列中；不新建待办表、不新建第三个主栏目。普通随手记仍由一个或多个 `Text`/`Picture` 块组成；待办清单就是“包含 `Checklist` 块的随手记”。

推荐理由：

- 保持一条记录、一个事务、一个 revision、一个加密文档、一份备份；不会出现“记录表与待办表”两套顺序和两套事务。
- 一个 Checklist 块完整表达分组和事项，块顺序仍由 `BlockEntity.position` 管；未来若需要文字/图片与清单混排，也不需要第二套排序。
- 现有自动保存、冲突检测、加密解锁、备份恢复、导出可以复用，只在类型分支上扩展。
- `payload` 是可空列，迁移不需要回填；旧文字/图片行保持 `payload = NULL` 即原语义。

## 1. 产品行为

### 1.1 如何区分普通随手记与待办清单

不新增 `RecordEntity.kind` 字段，也不新增第三个主栏目。**是否包含 `DocumentBlock.Checklist` 就是唯一判据**：

- 没有 Checklist 块：普通随手记或日记。
- 有 Checklist 块：待办清单（仍是随手记，`date == null`）。

理由：记录类型是内容结构的派生结果，不是独立身份；派生可以避免“kind 字段与 blocks 不一致”的第二种真相。首页卡片和阅读页通过 `PreviewEntry.hasChecklist()` 判断。

### 1.2 入口与主栏目

- 主栏目仍只有「随手记」「日记」。
- 随手记页增加一个次级入口「＋ 待办清单」（文字按钮，放在列表头部说明附近），点击调用 `RecordState.newChecklist()`，进入编辑器。
- 原有「＋」FAB 继续新建普通随手记。
- 不新增第三个 Tab，不改变默认栏目和左右滑动顺序。

### 1.3 清单结构

一条待办清单由：

- 记录标题（沿用 `RecordEntity.title`）；
- 一个 `Checklist` 块；
- 块内若干分组；每个分组有标题和有序事项；
- 每个事项有稳定 ID、文字、`completed` 状态、可选补充说明（`note`）；
- 可选的 `sourceText`：AI 整理前的原始文字（例如语音转写文字），保留在清单数据内，界面折叠显示。

**v1 限制一条随手记最多一个 Checklist 块。** 这样进度、首页摘要和编辑 UI 都简单；数据结构本身仍允许未来扩展多个。

不加入截止日期、提醒、优先级、负责人、标签、文件夹、云同步、子任务层级、重复规则。

### 1.4 转日记

待办清单是随手记的一种形式。**v1 不提供“待办清单转成日记”**：阅读页对含 Checklist 的记录隐藏「转成日记」，`RecordRepository.convert()` 对源记录含 Checklist 时返回 `NOT_A_NOTE`（或新增明确结果），避免产生“日记里有待办清单”的未定义行为。

这是一个产品行为选择，需要你确认；如果你希望日记也能包含清单，应改为允许转换并保留 Checklist，而不是悄悄丢掉它。

### 1.5 原始语音文字

当前 App 没有语音输入/转写功能，本步不新增录音或语音识别。数据模型先保留槽位：

- `Checklist.sourceText: String?`：AI 整理前的原始文字（转写稿或用户原始输入）。
- 只保存文字，不保存音频文件；不进入图片目录。
- 阅读/编辑页可折叠查看「原始内容」；默认只读，避免与整理后的清单不一致。
- 原始文字与事项一样参与加密、备份、搜索和容量统计。

## 2. 数据模型

### 2.1 Kotlin 类型

在 `prototype/DocumentBlock.kt` 扩展（具体命名可在任务 03 微调）：

```kotlin
sealed interface DocumentBlock {
    val id: String
    data class Text(val text: String = "", override val id: String = UUID.randomUUID().toString()) : DocumentBlock
    data class Picture(val fileName: String, override val id: String = UUID.randomUUID().toString()) : DocumentBlock
    data class Checklist(
        val groups: List<ChecklistGroup> = emptyList(),
        val sourceText: String? = null,
        override val id: String = UUID.randomUUID().toString()
    ) : DocumentBlock
}

data class ChecklistGroup(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val items: List<ChecklistItem> = emptyList()
)

data class ChecklistItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "",
    val completed: Boolean = false,
    val note: String? = null
)
```

约束：

- 块 ID、分组 ID、事项 ID 都满足现有 `BackupLimits.safeId`（`[A-Za-z0-9._-]{1,128}`）；建议统一 UUID。
- 同一 Checklist 内块/分组/事项 ID 不重复；分组/事项顺序就是列表顺序。
- `sourceText` 为 null 或长度受限的字符串；不存音频路径。
- `note` 是事项级可选补充说明；清单级说明可直接用记录中的 Text 块表达。若你希望“清单级备注”成为独立字段，需要在确认时说明，否则 v1 按事项级备注实现。

### 2.2 Checklist JSON（payload）

`BlockEntity.payload` 保存 UTF-8 JSON 字符串，建议由独立纯函数 `ChecklistCodec` 编码/解码，格式固定：

```json
{
  "version": 1,
  "sourceText": null,
  "groups": [
    {
      "id": "3f2c...",
      "title": "购物",
      "items": [
        { "id": "9a1b...", "text": "牛奶", "completed": false, "note": "低脂" }
      ]
    }
  ]
}
```

- 顶层键固定 `version/sourceText/groups`；分组键固定 `id/title/items`；事项键固定 `id/text/completed/note`。未知键拒绝，避免未来字段被旧代码静默丢弃。
- `version` 当前为 1；未来字段变化时升级并保留旧版本读取。
- 空字符串合法（编辑中的空事项），但空清单不产生正式记录，见 2.5。
- `ChecklistCodec.decode` 失败必须抛 `RecordStorageException`/明确异常，不能降级成空 Text。

### 2.3 文本投影

现有 `plainText()` 只拼 Text 块。待办必须进入正文/搜索/容量，建议扩展为一个统一投影：

```kotlin
fun List<DocumentBlock>.plainText(): String
```

规则（按文档顺序）：

- `Text`：原文字。
- `Picture`：不产生文字（与现在一致）。
- `Checklist`：
  - 每个非空分组标题一行；
  - 每个事项一行：`[ ] 文字` 或 `[x] 文字`，有备注时追加 `（备注）`；
  - `sourceText` 非空时追加 `原始内容：...`。
- 只保留非空内容，块之间用空行分隔。

影响范围（任务 04/06 必须一起改）：

- `PreviewEntry.body`、首页卡片摘要、复制全文；
- `RecordRepository` 的标题+正文字符总量、单块文字上限；
- `BackupLimits.validateRecord` 与 `BackupCodec.write` 的总文字上限；
- 搜索文本（见第 8 节）；
- 任务 15 的字数统计可基于同一投影，但计数口径另行定义。

首页卡片可在 `hasChecklist()` 时优先显示“待办 3/7 · 分组名”，不直接展示整段 `body`；数据层仍用统一投影。

### 2.4 `PreviewEntry` 不新增持久字段

`PreviewEntry` 继续由 `RecordEntity + BlockEntity` 投影而来，只增加派生扩展：

```kotlin
fun PreviewEntry.hasChecklist(): Boolean = document().any { it is DocumentBlock.Checklist }
fun PreviewEntry.checklist(): DocumentBlock.Checklist? = document().filterIsInstance<DocumentBlock.Checklist>().firstOrNull()
fun DocumentBlock.Checklist.progress(): Pair<Int, Int> // 已完成 / 有文字或备注的事项；空白占位不计入
```

不新增 `RecordEntity.kind`，避免两套真相。

### 2.5 空记录与空清单

- 新建待办清单默认有一个空分组、一个空事项，方便直接输入。
- 新建记录如果标题为空、所有 Text 为空、所有 Checklist 的事项文字/备注/分组标题/原始文字都为空，则沿用现有规则返回 `revision = 0`，不落正式记录。
- 已有记录把清单全部清空并明确保存时，保留记录（与“清空正文仍保留”一致），由 UI 决定是否允许；不要在 autosave 中自动删除记录。

## 3. Room 设计与迁移

### 3.1 `BlockEntity` 只增加一列

```kotlin
@Entity(primaryKeys = ["recordId", "position"], ...)
data class BlockEntity(
    val recordId: String,
    val position: Int,
    val blockId: String,
    val text: String?,
    val attachmentId: String?,
    val payload: String? = null // Checklist JSON；Text/Picture 为 NULL
)
```

不增加 `kind` 列。块类型由字段组合唯一确定：

- `attachmentId != null && payload == null` → `Picture`
- `payload != null && attachmentId == null` → `Checklist`
- `payload == null && attachmentId == null` → `Text`（`text` 可空，按空文字处理）
- 其他组合（两个都非空）→ 视为损坏，抛异常，不猜。

理由：这是最小迁移；旧文字/图片行 `payload` 为 NULL，无需回填。若未来出现第二种用 payload 的块类型，再单独迁移加显式 `kind`，本步不提前引入默认值和回填风险。

### 3.2 schema 3 与 migration

- `JianjiDatabase` 版本升到 3。
- 新增 `MIGRATION_2_3`：

```sql
ALTER TABLE BlockEntity ADD COLUMN payload TEXT
```

- 不新增表、不改主键、不改索引、不改 `RecordEntity`/`AttachmentEntity`/`PasswordEntity`。
- `RecordState.factory` 同时注册 `MIGRATION_1_2` 与 `MIGRATION_2_3`，1→3 由 Room 顺序执行。
- 导出 `app/schemas/.../3.json`。
- 禁止 `fallbackToDestructiveMigration`。

### 3.3 映射修改点

`RecordRepository` 增加一对私有映射函数，避免三处重复：

- `load()`：按 3.1 规则把 `BlockEntity` 还原为 `Text`/`Picture`/`Checklist`；未知/冲突组合抛 `RecordStorageException`。
- `persist()`：按块类型写 `text`/`attachmentId`/`payload`；Checklist 写 `text = null, attachmentId = null`。
- `restoreBatch()`：复用同一映射；不再只认 Text/Picture。
- `convert()`：复制 Checklist 时重新生成块 ID；分组/事项 ID 可保留（作用域在块内），但复制到另一记录时建议递归生成新 ID，避免跨记录重复。
- 空白判断、文字总量、单块上限都改用新的 `plainText()`/`Checklist` 校验。

### 3.4 迁移测试

任务 03 必须新增：

- schema 2 → 3：已有 Text/Picture 行的内容、顺序、ID 不变，`payload` 为 NULL。
- schema 1 → 3：经 1→2→3，标题/正文/图片保留。
- 新建 Checklist 行 → 读回为 Checklist，分组/事项/完成状态/备注/原始文字一致。
- 损坏 payload（非法 JSON、重复 ID、超限）读取失败且不静默变成 Text。

## 4. 加密序列化

### 4.1 文档格式

`SecureRecords.document()` 当前把标题和 blocks 写成 JSON，块分支只有 text/image。新增：

```json
{ "id": "...", "type": "checklist", "payload": { "version": 1, "sourceText": "...", "groups": [...] } }
```

`unlock()` 增加 `"checklist"` 分支，交给 `ChecklistCodec.decode` 严格解析；键集合不符、ID 非法、超限都拒绝。Checklist 文字、备注、原始文字全部只存在于文档密文中，数据库普通列不保留。

### 4.2 EncryptedPayload 版本

- 现有记录是 `EncryptedPayload.version = 1`，新 App 必须继续读。
- 含 Checklist 的记录使用 `version = 2`；不含 Checklist 的文字/图片记录仍写 1，尽量保持旧 App 可读。
- `EncryptedPayload.parse/validate` 接受 1..2；v1 文档不允许 checklist 类型，v2 允许。
- `SecureRecords.seal()` 根据 `plain.document().any { it is Checklist }` 选择 version。
- `unlock()` 根据 version 校验文档：v1 若出现 checklist 视为损坏。
- AAD 不变：仍绑定 `record.id + ":document"` 与 `record.id + ":image:" + token`。

### 4.3 加密记录中的行为

- 锁定记录的 `RecordEntity.title/BlockEntity` 仍为空；Checklist 只在密文里。
- 解锁后 `draftBlocks` 含有 Checklist；勾选/编辑仍走 `saveUnlocked()`，复用未变化图片的密文逻辑，不新增明文临时文件。
- 搜索、AI、普通 TXT/ZIP 分享继续排除锁定记录；不解密、不建索引。
- `removeEncryption()` 只重命名图片文件；Checklist 原样写回普通块，`payload` 不变。
- `changePassword()`/`rekeyRecord()` 对含 Checklist 的记录同样重加密整个文档，不需要单独处理清单字段。

## 5. JSON 备份兼容

### 5.1 何时写格式 2，何时写格式 3

推荐**按内容条件升级**，不把所有新备份都变成 3：

- 备份中所有记录都不含 Checklist，且所有锁定记录的 `EncryptedPayload.version == 1` → 继续写 `schemaVersion = 2`，旧 App 仍可导入。
- 只要有一条普通记录含 Checklist，或一条锁定记录的 `EncryptedPayload.version >= 2` → 写 `schemaVersion = 3`。

这样普通图文备份不牺牲旧 App 兼容性；含待办的备份明确使用新格式。

### 5.2 格式 3 的块表示

- 普通 Checklist 块：

```json
{
  "id": "...",
  "type": "checklist",
  "payload": {
    "version": 1,
    "sourceText": null,
    "groups": [ ... ]
  }
}
```

- 锁定记录仍只在 `encryptedPayload` 中保存密文，普通 `blocks` 为空；格式 3 只表示该备份可能包含 v2 密文或待办块。

### 5.3 读取兼容

- `BackupCodec.read` 接受 `schemaVersion` 1、2、3。
- 格式 1：无 `encryptedPayload` 字段；格式 2/3：必须存在该字段（可为 null）。
- 格式 2 出现 `"type": "checklist"` 或 v2 密文 → 拒绝（防止伪造/错配）。
- 格式 3 的未知块类型、未知 payload 键、重复 ID、超限 → 拒绝整份备份，事务不提交。
- 旧 App 读到格式 3 会报“版本不支持”；这是预期行为，必须在导入预览中给出可理解错误，不能半套恢复。
- `BackupEngine.equivalent()` 要比较 Checklist 的分组/事项/完成状态/原始文字，否则重复导入会被误判为冲突。
- `BackupEngine.install()` 只重映射图片；Checklist 无附件，原样通过。
- `BackupLimits` 增加清单上限，并让总文字统计包含 Checklist 投影；具体数值见 5.4。

### 5.4 建议上限（任务 03/06 可微调）

- 分组 ≤ 50；事项总数 ≤ 200；
- 分组标题 ≤ 200 字符；事项文字 ≤ 500 字符；事项备注 ≤ 500 字符；
- `sourceText` ≤ 10000 字符；
- 单个 Checklist payload UTF-8 ≤ 1 MiB；
- 一条记录仍最多 12 张图片；Checklist 块在 `MAX_BLOCKS` 中只计 1 块，但事项数受上面的独立上限约束；
- 所有清单文字计入 `MAX_TEXT_CHARS`/`MAX_TOTAL_TEXT_CHARS`，不能只统计 Text 块。

这些数值是防止异常 JSON 和超大清单的保守基线，不是产品承诺；实施时用 `BackupLimits` 常量集中管理并写边界测试。

## 6. 可读导出

`ReadableExport.text()`/`zip()` 仍只处理未锁定记录；遇到 Checklist 时：

- TXT：
  ```
  购物
  [ ] 牛奶（低脂）
  [x] 面包
  ```
  分组标题单独一行；事项带 `[ ]`/`[x]`；备注可放括号内；`sourceText` 放在末尾「原始内容」段。
- HTML：分组用标题，事项用 `<ul><li>`，完成状态用只读 checkbox 或 `[x]` 文本；所有用户文字继续转义。
- 可读 ZIP 的 `skipped-locked.txt` 行为不变；锁定记录不导出任何清单文字。
- 复制全文/单次授权明文 TXT 使用同一渲染规则，避免两套格式。

## 7. 搜索

### 7.1 检索范围

- 普通（未锁定）记录的标题 + `plainText()`（含 Checklist 分组标题、事项、备注、原始文字）。
- 图片不参与 OCR。
- 锁定记录一律排除：查询前过滤 `!entry.locked`；不调用 `SecureRecords`，不建明文索引。

### 7.2 实现层级

v1 建议先做**有界内存搜索**：

```kotlin
fun PreviewEntry.searchableText(): String = title + "\n" + document().plainText()
```

- 查询长度限制（如 ≤ 100 字符）、结果数量限制（如 ≤ 100 条）、大小写不敏感；可后续加日期/栏目过滤。
- 不持久化搜索索引；无 FTS 表，避免为加密记录制造第二份明文。
- 若未来记录量导致卡顿，再评估“只对普通记录建 FTS 表”，并在加密/解除加密时维护；本步不引入。

### 7.3 结果与跳转

- 结果展示记录标题/日期/匹配片段；Checklist 可显示命中的事项行。
- 点击进入阅读页；首版可只打开记录，不做高亮。
- 搜索不得改变记录 revision，不触发保存。

## 8. UI 状态流

### 8.1 新建

```
随手记页「＋ 待办清单」
  → RecordState.newChecklist()
  → PreviewEntry(date=null, blocks=[Checklist(groups=[空分组])])
  → page = EDIT
```

空清单退出不落记录（见 2.5）。

### 8.2 编辑

- `RecordScreens` 的块循环新增 `Checklist` 分支，渲染 `ChecklistEditor`。
- 分组：标题输入、添加/删除分组（删除需确认，避免误删事项）。
- 事项：复选框 + 文字输入 + 备注展开；添加/删除事项；空事项允许存在但不算正文。
- 源文字：折叠区域「原始内容」，默认只读；可复制。
- 所有修改通过 `RecordState` 的纯函数式方法替换 `draftBlocks`，然后调用现有的 `changed()` → 300ms 防抖 → `persistNow()`。
- 事项文字输入需要独立的 `TextFieldValue` 缓存（例如 `draftChecklistValues: Map<itemId, TextFieldValue>`），否则每次重组会丢光标；`focusedTextId` 的现有机制只适用于 Text 块。
- 图片插入仍只针对 Text 块；纯 Checklist 记录没有 Text 块时，图片按钮禁用（本期不要求在清单项里插图）。

### 8.3 阅读与快速勾选

- 阅读页 `ChecklistView`：分组标题、事项、复选框、进度 `已完成/总数`；源文字折叠。
- 普通记录：勾选直接更新 `active` 的 blocks，并用 `repository.save(entry, revision)` 立即提交；失败/冲突显示错误并重新加载，不静默覆盖。
- 锁定记录：
  - 未解锁：复选框只读，显示“解锁后可勾选”；不把状态写回普通表。
  - 已解锁：勾选后走 `SecureRecords.saveUnlocked(...)`（带 session password、unlockedImages），成功后更新 `active`/`entries`；离开页面自动锁定。
- 读模式保存必须单独封装成 `persistChecklistFromRead()`，不能依赖 `changed()`（它只在 `Page.EDIT` 生效）。

### 8.4 `draftBody` 风险

现有 `draftBody` setter 会把所有块替换成一个 `Text`，对 Checklist 记录会**清空清单**。任务 04/08 必须：

- 在 `draftBody` setter 中检查 `draftBlocks.any { it is Checklist }`，有清单时拒绝/忽略并提示“请逐项编辑”；
- 或者新增 `draftPlainText` 仅用于普通记录，Checklist 编辑走专用方法。
- 现有测试使用 `draftBody` 的场景只覆盖普通记录；新增测试要覆盖“Checklist 记录设置 draftBody 不会丢清单”。

### 8.5 AI 整理（与任务 10–12 的接口）

完整契约见 `10-AI-CONTRACT.md`。本步只定数据接口，不实现请求：

- AI 只处理**用户当前主动提交的普通记录文字**；锁定记录不得进入 AI 请求（包括已解锁状态），遵守计划 README 边界 6。
- 输入为用户主动提交的普通记录文字（`plainText()`）；必须使用独立的 system/user 消息角色：system 放固定规则，user message 使用 JSON 封装 `{"version":1,"task":"organize_checklist","sourceText":"..."}`，不拼接 `<source>` 标签；原文中的 `</source>` 等只是 JSON 字符串内容。无法保留角色分离的服务不启用 AI 整理。不发送图片、不读取其他记录。
- 任务 11 已实现 `ChecklistOrganizeService`：Chat Completions 使用 system/user messages；Responses 将 system 内容放入 `instructions`、`input` 仅放 user JSON。`AiViewModel` 只暴露服务入口，不新增配置系统。
- JSON 序列化只保护数据结构和字符串边界，不能保证模型免受提示注入；严格解析负责输出结构校验，预览和人工确认负责最终把关。
- 用户原文中已有的时间、数量、对象和限定条件必须保留，不得编造或擅自删除；只有完全重复的任务才合并，相似但约束不同的任务保留。
- AI 只返回 `title/sections/referenceNotes/uncertainItems`；不返回 `completed`、`sourceText`、ID 或其他字段。
- App 生成 Checklist/Group/Item ID，所有事项 `completed=false`，`note=null`；`sourceText` 由 App 保存原始输入。
- `referenceNotes`/`uncertainItems` 不新增 Checklist 字段，映射为一个现有 `DocumentBlock.Text` 块（带“参考思路/待确认”标题），随普通/加密保存路径处理。
- 输出先解析为 `Checklist` 草稿；任何格式、未知字段或超限都拒绝，不进入数据库；只进入预览状态。
- `sections=[]` 时没有可执行任务，不创建空清单、不自动保存。
- 用户确认后：
  - 新建一条普通随手记并放 Checklist；或
  - 在当前记录上替换/追加 Checklist（需 revision 校验和明确确认）。
- 任何失败/截断/格式不符都不保存；用户可取消。

## 9. 旧类扩展与不重写清单

### 9.1 必须扩展

| 类/文件 | 改动 |
|---|---|
| `prototype/DocumentBlock.kt` | 新增 `Checklist`/`ChecklistGroup`/`ChecklistItem`，扩展 `plainText()`；新增 `hasChecklist()`/`progress()` 等纯函数 |
| `prototype/Records.kt` | 不新增持久字段；可加派生扩展 |
| `core/database/JianjiDatabase.kt` | `BlockEntity.payload`，schema 3，`MIGRATION_2_3` |
| `core/repository/RecordRepository.kt` | load/persist/restore/convert 映射；空白、容量、字数统计改用新投影 |
| `feature/editor/RecordState.kt` | `newChecklist()`、增删改/勾选方法、读模式保存、`draftBody` 防护、AI 预览应用 |
| `feature/editor/RecordScreens.kt` | 编辑/阅读 Checklist 分支 |
| `feature/home/HomeScreen.kt` | 待办入口、卡片进度/摘要 |
| `core/security/SecureRecords.kt` | 文档序列化/反序列化 checklist；payload 版本选择 |
| `core/security/EncryptedPayload.kt` | 接受 version 1..2；v1 禁止 checklist |
| `core/export/BackupCodec.kt` | 格式 3、checklist 读写、严格校验 |
| `core/export/BackupLimits.kt` | 清单上限、总文字统计 |
| `core/export/BackupEngine.kt` | 重复判定 `equivalent()` 支持 checklist |
| `core/export/ReadableExport.kt` | TXT/HTML/ZIP 渲染 checklist |
| `feature/ai/*`（任务 10–12） | 整理请求/预览/确认保存；不改现有聊天行为 |
| 测试 | 迁移、映射、加密、备份、搜索、UI |

建议新增纯文件放 `core/checklist/`：

- `ChecklistCodec.kt`：JSON 编解码与校验，不依赖 Android UI/DB；
- `ChecklistOps.kt`：勾选、增删、进度、递归生成 ID；
- 这样 `RecordState`、`SecureRecords`、`BackupCodec` 共用一套规则，避免三处各自解析。

### 9.2 不重写

- `RecordEntity`、`AttachmentEntity`、`PasswordEntity` 的结构（除 BlockEntity 加一列）。
- `RecordCrypto`、`LocalImages`、`ConnectionStore`、`Diagnostics`。
- `BackupEngine` 的一致快照/恢复点/事务核心；只改 `equivalent()` 和调用编码器的分支。
- 导航/主题/字体/菜单体系；不新增第三个主栏目。
- 不引入第二套数据库、FTS 服务、云同步或新依赖。

## 10. 测试计划（方案层）

任务 03–09 至少覆盖：

1. `ChecklistCodec` 往返、空清单、未知键、重复 ID、超限、损坏 JSON。
2. `DocumentBlock.plainText()` 对 Checklist 的投影（分组、事项、备注、原始文字）。
3. schema 2→3、1→3 迁移保留 Text/Picture；新 Checklist 行往返。
4. Repository load/persist/restore/convert 不丢 Checklist；`draftBody` 不破坏清单。
5. 加密 v1/v2：旧 v1 记录仍解锁；含 Checklist 的记录为 v2；锁定行无明文；搜索/AI 排除。
6. 备份格式 2/3：无清单仍写 2 且旧 App 可读；有清单写 3；新 App 读 1/2/3；损坏/未知类型拒绝；重复导入 Checklist 幂等。
7. 读模式快速勾选：普通记录立即保存、冲突提示；锁定记录未解锁只读、解锁后可保存。
8. 搜索：普通清单事项/原始文字可搜；锁定记录独特字符串不可搜。
9. 字数统计（任务 15）与清单文字口径一致。
10. UI：新建清单、编辑分组/事项、勾选、源文字折叠、空清单不落记录。

## 11. 已确认的决定（2026-11-24）

用户已于 2026-11-24 确认：**第 1–7 项全部按推荐**，没有修改项。以下为任务 03 起的实施依据：

1. 清单只属于随手记；含 Checklist 的记录不提供“转成日记”。任务 04 在 `convert()` 拒绝。
2. 一条随手记最多一个 Checklist 块（v1）；数据结构支持未来扩展多个。Repository 已在 `persist()`/`restoreBatch()` 强制。
3. 补充说明放在事项级（`item.note`）；清单级说明用 Text 块。
4. 入口是随手记页的「＋ 待办清单」文字按钮，不是第三个 Tab，也不改 FAB 语义。
5. AI 整理只处理普通记录；锁定记录即使解锁也不发送到 AI。
6. 备份按内容升级：无清单仍写格式 2（旧 App 可读），含清单写格式 3；含清单的加密记录使用 `EncryptedPayload.version=2`。旧 App 不能读含待办的备份/新加密记录，这是明确的兼容边界。
7. 清单上限按 50 组 / 200 事项 / 事项 500 字 / payload 1 MiB；实施时集中为常量并写边界测试。

## 12. 实施状态

- 任务 03 已实施：`BlockEntity.payload`、schema 3、`MIGRATION_2_3` 和迁移/模型测试完成。
- 任务 04 已实施：Repository `load/persist/restoreBatch` 已映射 Checklist，`plainText()` 已纳入待办文字并测试锁定记录不读普通块。
- 2026-11-26 复审修复：单清单上限、严格 JSON 类型/重复键、UI 未支持提示、`draftBody` 防覆盖、进度排除空白事项。
- 任务 05 已实施：Checklist 进入加密文档；含 Checklist 写 `EncryptedPayload.version=2`，普通图文仍写 1；v1 文档禁止 Checklist，旧 v1 记录继续解锁。
- 任务 05-R 已实施：`ChecklistDocumentRules` 统一普通保存/加密保存/解锁/恢复约束；v2 文档由 `StrictJson` 严格解析；失败保存只清理新生成密文；`encrypt()` 在不可逆清理前做序列化预检查。
- 任务 06 已实施：备份格式 3 支持普通/加密 Checklist；普通图文和 v1 加密仍写格式 2；格式 1/2 继续读并拒绝非法 Checklist/v2；恢复点、撤销、冲突预览、重复导入、附件和事务回滚使用同一格式选择。
- 任务 06-R 已实施：payload 流式读取实时限制 UTF-8 字节/深度；恢复批次统一使用 `recordTextLength`；失败密文清理先查数据库引用，查询不确定时保留。
- 任务 07 已实施：TXT/HTML 统一渲染 Checklist（`[ ]`/`[x]`、分组、备注、原始语音）；HTML 转义且只读；普通分享/可读 ZIP 跳过锁定记录，单次授权范围不变。
- 任务 07-R 已实施：空白占位和空分组不生成 checkbox/空列表；sourceText 末尾空格/换行在 TXT/HTML/复制中保留。
- 任务 08 已实施：阅读页分组复选框/进度/备注/原始语音，已完成删除线；首页只显示清单标题和进度；快速勾选串行保存并带 revision，加密记录走 `saveUnlocked`。
- 任务 08-R 已实施：entries 只保存密文投影，active 仅在解锁阅读时持明文；队列由 ViewModel 持有，锁定/返回/后台先排空；异步保存后若已锁定不写回明文；原始语音默认折叠。
- 任务 08-R2 已实施：flush 明确返回完成/失败/超时/取消；返回/打开/编辑/新建先等待队列；加密锁定先隐藏界面再保存；锁定请求在 busy 时 deferred；阅读页显示真实保存状态。
- 任务 09 已实施：随手记头部「＋ 待办清单」；清单标题/分组/事项/备注增删改走现有自动保存和 revision；加密清单走 `saveUnlocked`；原始语音只读折叠；空白新清单不落库；含清单隐藏「转成日记」；READ/EDIT 入口统一隐私遮罩。
- 任务 09-R 已实施：清理会话时同步清除过期 deferredLock，新解锁不继承旧锁请求；编辑器输入层按 ChecklistLimits 拒绝超长并提示。
- 任务 10 已完成：新增严格 AI 输出契约文档；不接入服务、不改 UI/数据库/加密/备份。
- 任务 10-R 已修正：完全重复/相似任务区分；原文时间数量约束保留；source 改为 system 规则 + user JSON；科研行动与兴趣假设按语义分类。
- 任务 10-R2 已修正：AI 整理必须使用独立 system/user 角色；无法保留角色分离的服务不启用；JSON 序列化只保证结构边界，预览和人工确认负责最终把关。
- 任务 11 已实现：`ChecklistOrganizeService` 复用连接与 AiClient，两协议请求结构、严格解析、取消/超时/HTTP/空响应和诊断隐私测试通过；仍未接入 UI/保存。
- 任务 11-R 已修正：响应正文读取在 IO 线程；取消/超时覆盖读取阶段并正确关闭 Response；IOException 分类为 `NETWORK_ERROR`；授权地址必须与实际请求地址一致，配置变化需重新确认。
- 任务 11-R2 已修正：改为单 continuation + OkHttp 异步回调读取正文；取消进入即 `call.cancel()`，5 秒正文测试在 1 秒内结束；Response 全路径关闭。
- 任务 11-R3 已修正：测试锁存移动到真实 `ResponseBody.Source.read()`，证明取消/超时发生在正文阻塞阶段；回调只捕获 `Exception`。
- 任务 11-R4 已修正：测试改用 MockWebServer 5 秒真实正文延迟，删除人工 release；取消/超时在真实网络读取中验证。
- 任务 12 已实施：普通未加密随手记的 AI 整理入口、确认、可编辑预览和确认后保存；sourceText 与图片保留；取消/失败/冲突不覆盖原文。
- 任务 13 已实施：`LocalSearch` 内存搜索覆盖标题、正文、Checklist 分组/事项/备注/原始语音；锁定记录不进入结果；无 FTS/网络。
- 任务 14 已实施：首页防抖搜索跨 Tab，显示类型/时间/摘要，点击打开，清空恢复原 pager。
- 任务 15 已实施：ICU grapheme 字数统计，空白排除，Emoji/旗帜/组合 Emoji 按可见字符；待办编辑显示完成进度。
- 任务 19–22 已实施：搜索图标、正文末尾统计/路径、光标、富文本 spans/style、取消固定图片张数、待办零默认事项。
- 任务 23 已实施：Room schema 4 新增 `isPinned`、`trashedAt`、`PasswordEntity.hint`；唯一 `MIGRATION_3_4`；备份 schema 4 兼容 1/2/3。
- 任务 24 已实施：`trashedAt` 软删除、回收站恢复/永久删除、`isPinned` 排序；搜索和首页排除回收站。
- 任务 25 已实施：密码提示仅本机明文元数据，不纳入备份，不改变 verifier/KDF。
- 任务 26–27 已实施：versionCode 13、0.7.0-preview、签名一致说明、主机回归。
- 授权约束：`consentConfirmed` 只能绑定当前 `SavedConnection` 的最终 endpoint；Endpoint/Protocol/Model/连接配置变化后必须重新确认，不能用长期布尔值授权任意地址。
- 当前边界：任务 18 真机验收未执行；任务 19–27 主机验证完成，不能宣称真机或真实 AI 服务通过。
- 27-R1 已修正：生产 Repository 不再保留固定 12 张检查；普通记录图片全局容量仍为 1GiB，单条加密记录解锁图片总量仍为 **64MiB**（不是 1GiB），单图仍 20MiB。永久删除改为先提交数据库删除、再按最新引用清理文件，失败进入可重试清理状态。富文本 payload 写入/读取统一严格校验和 MAX_SPANS。节标题/引用/编号按段落拆分应用。
- 27-R2 已修正：普通图片与密文的待清理候选分别持久化到应用私有日志；重启/重建后可重新查询全部记录、加密载荷与 verifier 引用并重试；数据管理提供“重试附件清理”。有序编号每段一个 Text block，编辑/阅读连续编号一致；BackupEngine 完整恢复 14 图测试通过。
- 27-R3 已修正：普通/密文候选在 DB 删除前写入日志；日志使用临时文件 + fsync + 原子替换，损坏/非法日志不当作空集；重试前重查引用，删除成功后才移出日志；阅读页也归一化旧版多行 ORDERED 并按连续编号显示。
- 27-R4 已修正：普通图片日志使用进程级 Mutex 覆盖读改写、DB 删除、引用检查和清理；密文日志 add/cleanup 受 SensitiveOperations.mutex；固定锁顺序；回收站删除/重试串行。有序编号规则明确：空白 NORMAL 跳过不中断，空白 HEADING/QUOTE 及其他样式中断。
- 0.7.1 热修复：生产数据库创建统一为 `JianjiDatabase.open`，注册 1→2、2→3、3→4；真实 schema 3 通过生产入口迁移到 4，旧记录/图片引用/加密载荷/verifier 保留。未修改 schema 4 SQL、备份或加密格式。

- 0.7.6：记录卡片支持长按菜单；待办移除备注展示（note 字段仅为旧数据兼容保留），分组颜色写入 ChecklistCodec v2 可选字段；新增批量导出与桌面只读小组件；未改 Room schema 4、备份 schema 4、加密格式。
