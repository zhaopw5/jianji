# 简记新增功能实施进度

开始日期：2026-11-24
当前分支：`work/record-encryption`
开始时 HEAD：`45c351c4ef2b97147e64ec5b5cc21b9f5dd22f5d`
代码提交：`affad7149d874ad9d090ec12246ffe8f7ba141ce`
工作报告提交：`af7d9721fc9373e9d2af830be1405a46162a6d96`
复审修复：2026-11-26，已推送
任务 05：2026-11-26 已完成
任务 05-R：2026-11-26 复审修复完成（已推送）
任务 06：2026-11-26 已完成
任务 06-R：2026-11-27 复审修复完成
任务 07：2026-11-27 已完成
任务 07-R：2026-11-28 复审修复完成
任务 08：2026-11-28 已完成
任务 08-R：2026-11-28 复审修复完成
任务 08-R2：2026-11-28 保存生命周期复审修复完成（随本轮提交推送）

## 任务状态

| 任务 | 状态 | 完成日期 | 相关提交 | 测试结果 |
|---|---|---|---|---|
| 01 基线审查 | 已完成 | 2026-11-24 | 文档并入 `affad71` | 强制全量 77/77 通过；首次全量出现 1 次 UI 等待超时，隔离重跑通过 |
| 02 数据模型方案 | 已完成（用户已确认） | 2026-11-24 | 文档并入 `affad71` | 仅设计，无代码改动；未运行测试 |
| 03 Room 模型迁移 | 已完成 | 2026-11-24 | `affad71` | 定向 9/9；全量 85/85；Lint 0/6/3；构建成功 |
| 04 Repository 映射 | 已完成 | 2026-11-24 | `affad71` | 定向 5/5；全量 90/90；Lint 0/6/3；构建成功 |
| 复审修复（01–04） | 已完成 | 2026-11-26 | 本轮复审提交 | 定向 19/19；全量 96/96；Lint 0/6/3；构建成功 |
| 05 加密兼容 | 已完成 | 2026-11-26 | 本轮任务 05 提交 | 任务 05 初次：定向 4/4；全量 31 类 / 97 用例 97/97 |
| 05-R 复审修复 | 已完成 | 2026-11-26 | 本轮 05-R 提交 | 定向 5 类 / 21 用例 21/21；全量 31 类 / 100 用例 100/100；Lint 0/6/3；构建成功 |
| 06 JSON 备份恢复 | 已完成 | 2026-11-26 | 本轮任务 06 提交 | 定向 18/18；全量 32 类 / 106 用例 106/106 |
| 06-R 复审修复 | 已完成 | 2026-11-27 | 本轮 06-R 提交 | 定向 4 类 / 25 用例 25/25；全量 32 类 / 109 用例 109/109；Lint 0/6/3；构建成功 |
| 07 TXT/ZIP 导出 | 已完成 | 2026-11-27 | 本轮任务 07 提交 | 定向 ReadableChecklistExportTest 3/3；全量 33 类 / 112 用例 112/112 |
| 07-R 复审修复 | 已完成 | 2026-11-28 | 本轮 07-R 提交 | 定向 ReadableChecklistExportTest 5/5；全量 33 类 / 114 用例 114/114；Lint 0/6/3；构建成功 |
| 08 待办阅读与勾选 | 已完成 | 2026-11-28 | 本轮任务 08 提交 | 定向 ChecklistReadingTest 3/3 + ChecklistViewTest 2/2；全量 35 类 / 119 用例 119/119 |
| 08-R 复审修复 | 已完成 | 2026-11-28 | 本轮 08-R 提交 | 定向 ChecklistReadingTest 6/6 + ChecklistViewTest 2/2；全量 35 类 / 122 用例 122/122；Lint 0/6/3；构建成功 |
| 08-R2 保存生命周期修复 | 已完成 | 2026-11-28 | 本轮 08-R2 提交 | 定向 ChecklistReadingTest 11/11 + ChecklistViewTest 2/2；全量 35 类 / 127 用例 127/127；Lint 0/6/3；构建成功 |
| 09 待办编辑 | 已完成 | 2026-11-28 | 本轮任务 09 提交 | 定向 ChecklistEditingTest 3/3 + ChecklistViewTest 4/4；全量 36 类 / 132 用例 132/132；Lint 0/6/3；构建成功 |
| 09-R 延迟锁定与输入限制 | 已完成 | 2026-11-29 | 本轮 09-R 提交 | 定向 SecurityDeferredLockTest 2/2 + ChecklistEditingTest 3/3 + ChecklistViewTest 5/5；全量 37 类 / 135 用例 135/135；Lint 0/6/3；构建成功 |
| 10 AI 输出契约 | 已完成 | 2026-11-29 | 本轮契约文档 | 文档契约；8 组样例；无源码/测试变更；沿用 09-R 全量 135/135 |
| 10-R 契约复审修正 | 已完成 | 2026-11-29 | 本轮 10-R 文档提交 | 重复/近似任务样例、时间约束、JSON source 边界、科研分类修正；文档-only；沿用 135/135 |
| 10-R2 角色边界修订 | 已完成 | 2026-11-29 | 本轮 10-R2 文档提交 | 删除单消息降级；强制 system/user 角色分离；明确 JSON 序列化不防注入；文档-only；沿用 135/135 |
| 11 AI 服务接入 | 已完成 | 2026-11-29 | 本轮任务 11 提交 | 定向 ChecklistOrganizeServiceTest 12/12；全量 38 类 / 147 用例 147/147；Lint 0/6/3；构建成功 |
| 11-R 读取线程与授权修复 | 已完成 | 2026-11-29 | 本轮 11-R 提交 | 定向 ChecklistOrganizeServiceTest 16/16；全量 38 类 / 151 用例 151/151；Lint 0/6/3；构建成功 |
| 11-R2 及时取消修复 | 已完成 | 2026-11-29 | 本轮 11-R2 提交 | 单 continuation 读取；正文读取取消 <1s；全量 151/151；Lint 0/6/3；构建成功 |
| 11-R3 Source.read 锁存修复 | 已完成 | 2026-11-29 | 本轮 11-R3 提交 | 测试锁存移至 Source.read；取消/超时实际耗时 <1s；全量 149/149；Lint 0/6/3；构建成功 |
| 11-R4 真实网络延迟测试 | 已完成 | 2026-11-29 | 本轮 11-R4 提交 | 删除人工 release；MockWebServer 5 秒正文延迟；定向 14/14；全量 149/149；构建成功 |
| 12 AI 预览与保存 | 已完成 | 2026-11-29 | `42b1c70` | 定向 ChecklistEditingTest 5/5 + ChecklistViewTest 7/7；批次全量 165/165 |
| 13 搜索数据层 | 已完成 | 2026-11-29 | `d3dc1a2` | 定向 LocalSearchTest 5/5；批次全量 165/165 |
| 14 搜索 UI | 已完成 | 2026-11-29 | `c54c394` | 定向 HomeSearchTest 2/2；批次全量 165/165 |
| 15 字数统计 | 已完成 | 2026-11-29 | `8504474` | 定向 CharacterCountTest 5/5；批次全量 165/165 |
| 12-R AI 一致性与生命周期 | 已完成 | 2026-11-29 | `f71e7ae` | 请求前保存+快照；sourceText 统一；过期/配置变化拒绝；密钥不进入 UI |
| 13-R 搜索刷新 | 已完成 | 2026-11-29 | `6f2872a` | snapshotFlow + collectLatest + 250ms；同数量内容变化刷新 |
| 15-R 字素兼容性 | 已完成 | 2026-11-29 | `5bbd0c2` | SDK 26/35 家庭/肤色/旗帜/组合字符；NBSP 排除 |
| 12-R2 AI 请求代次 | 已完成 | 2026-11-30 | `9967310` | 代次隔离；A 取消后不能改写 B 的 busy/error/preview |
| 12-R3 稳定快照 | 已完成 | 2026-11-30 | `4c0113e` | 保存期间冻结编辑；committedVersion == localVersion 才返回快照 |
| 13-R2 锁定搜索刷新测试 | 已完成 | 2026-11-30 | `7afc983` | 总数不变、原地锁定后摘要/结果数量立即消失 |
| 15-R2 U+0085 | 已完成 | 2026-11-30 | `5914663` | NEXT LINE 按 Unicode 空白排除；SDK 26/35 测试 |
| 16 文档同步 | 已完成 | 2026-11-29 | `b86719a` | README/design/ai-guide/learning/PROGRESS 更新 |
| 17 集成回归 | 已完成（主机） | 2026-11-30 | `3af64ff` 及本批 | 全量 43 类 / 176 用例 176/176；Lint 0/6/3；APK `D896E8C0…96082`；schema 无变化；真机未验收 |
| 18 真机验收 | 未开始 | | | 清单已准备，不能用 Robolectric 替代 |
| 19 界面清理与搜索入口 | 已完成 | 2026-12-04 | `48dafa7` | 清理菜单/说明；放大镜搜索；HomeSearchTest 4/4 |
| 20 编辑器布局与光标 | 已完成 | 2026-12-04 | `696b07d` | 正文末尾统计/路径、光标末尾、BringIntoView；定向通过 |
| 21 富文本工具栏 | 已完成 | 2026-12-04 | `c1828aa` | 结构化 spans/style、加密 v3、HTML；RichTextTest 4/4 |
| 22 图片限制与待办默认项 | 已完成 | 2026-12-04 | `563440b` | 取消12张限制、清单零默认事项；定向通过 |
| 23 Room 3→4 与备份4 | 已完成 | 2026-12-04 | `f55d1c4` | schema4、MIGRATION_3_4、备份兼容1/2/3；迁移/往返测试通过 |
| 24 回收站与置顶 | 已完成 | 2026-12-04 | `e375a86` | 软删除/恢复/永久删除、共用附件保护、置顶；TrashPinTest 2/2 |
| 25 密码提示 | 已完成 | 2026-12-04 | `2f234d3` | hint本机明文、单独设置、解锁主动查看；PasswordHintTest 1/1 |
| 26 安装更新与数据迁移 | 已完成 | 2026-12-04 | `e4dbc66` | versionCode 13/0.7.0、签名说明、升级文档 |
| 27 最终集成回归 | 已完成（主机） | 2026-12-05 | 本轮文档 | 全量 46 类 / 186 用例 186/186；Lint 0/6/3；APK `64D01E…D637`；真机未验收 |
| 27-R1 审查修复 | 已完成（主机） | 2026-12-05 | 本轮独立提交 | 全量 47 类 / 196 用例 196/196；Lint 0/6/3；APK `FCA57D…B934`；真机未验收 |
| 27-R2 清理/编号/恢复修复 | 已完成（主机） | 2026-12-06 | 本轮独立提交 | 全量 47 类 / 203 用例 203/203；Lint 0/6/3；APK `BA5C90…108F`；真机未验收 |
| 27-R3 清理日志/旧版编号修复 | 已完成（主机） | 2026-12-06 | `1ef1db3`、`bdcc18f` | 全量 47 类 / 209 用例 209/209；Lint 0/6/3；APK `7C560D…6BA3`；真机未验收 |
| 27-R4 并发安全/编号边界修复 | 已完成（主机） | 2026-12-06 | `bb5b83e`、`2778443` | 全量 47 类 / 212 用例 212/212；Lint 0/6/3；APK `043CCF…EFB1`；真机未验收 |
| 0.7.1 迁移热修复 | 已完成（主机） | 2026-12-06 | `73a406c` | 生产工厂注册3→4；真实 schema3迁移；全量212/212；APK `EA2E24…AC6D`；versionCode14 |
| 0.7.6 卡片/待办/导出/组件 | 已完成（主机） | 2026-12-08 | 本轮提交 | 全量 47 类 / 217 用例 217/217；Lint 0/8/3；APK `607F81…5B91`；真机未验收 |

## 最近一次执行记录

### 0.7.6 卡片/待办/导出/桌面组件

- 记录卡片支持长按菜单（置顶/删除到回收站）；三点固定右对齐；卡片标题1行+正文2行+日期时间1行；缩小顶部空白。
- 待办：复选框首行顶部对齐、左侧缩进8dp；删除备注功能；分组标题整行着色并可自选6色；删除事项/分组增加确认。
- 移除数据库路径显示；新增批量导出（多选、可选合并、JSON/TXT、合并/逐条）。
- 新增“简记待办”桌面小组件，显示最多5条未完成事项。
- 最终：217/217；Lint 0/8/3；APK 28,053,114 字节，SHA-256 `607F81F3F7DFD95E268A8DF52D6CFD720AA7AF296E7CFD2E4D3F1B35263E5B91`；schema/备份/加密格式未变。
- 真机与桌面组件实际添加未验收。

### 0.7.1 迁移热修复

- 生产 `RecordState.factory` 漏注册 `MIGRATION_3_4`，导致 0.6.1 schema 3 数据库在 0.7.0 无法打开。
- 新增唯一 `JianjiDatabase.open` 创建入口，注册 1→2、2→3、3→4；factory 改为调用它。
- 真实 schema 3 测试通过生产入口打开，验证记录/正文/图片引用/加密载荷/verifier 保留，pin=false、trash=NULL、hint=NULL。
- `load()` 失败增加 Log.e（仅异常元数据/堆栈，不含正文、密码、Key、密钥、提示），用户仍只看到通用提示。
- versionCode 14 / 0.7.1-preview；未改 schema 4 SQL、备份/加密格式。
- 最终：212/212；Lint 0/6/3；APK 27,358,248 字节，SHA-256 `C12BB475B0685AB4C05E6DDC38ED6027A199221E068BD604BAE7DD2C14C7B03E`；签名与旧版一致；真机未验收。

### 27-R4 并发安全与编号边界修复

- 普通图片日志使用进程级 Mutex，覆盖读改写、DB 删除、引用检查和清理；多个 Repository 实例共用。
- 密文日志 add/cleanup 受 SensitiveOperations.mutex 保护；固定锁顺序；普通图片不处理 `.bin`。
- 回收站永久删除/重试串行，UI busy 状态；Repository 自身仍保证安全。
- 并发删除、删除与重试、密文并发候选、重建恢复、verifier 保留测试通过。
- 有序编号规则修正：空白 NORMAL 跳过不中断；空白 HEADING/QUOTE 及其他样式中断。
- 最终：47 类 / 212 用例 212/212；Lint 0/6/3；APK 27,607,732 字节，SHA-256 `043CCFABFB17CB8E59CB9E653F0DC4A60D2CB6CCB7488A42CCF530B065B8EFB1`；签名一致；schema/备份/加密格式未变。
- 真机与真实 AI 仍未验收。

### 27-R3 审查修复批次

- 清理日志：普通/密文候选均在 DB 删除前持久化；临时文件 + fsync + 原子替换；不再吞异常；损坏/非法日志抛错并停止自动删除；重试重查引用；UI 显示日志/清理失败并确保 cleanupBusy 复位。
- 旧版编号：阅读页也归一化多行 ORDERED block，与编辑页共用连续编号；空白跳过、其他样式结束序列；JSON 恢复后一致。
- 最终：47 类 / 209 用例 209/209；Lint 0/6/3；APK 27,607,337 字节，SHA-256 `7C560DFDE47000AC571F1B3A46C8FF556F68307CC1794AC9281F8D1C32BC6BA3`；签名与旧版一致；schema/备份/加密格式未变。
- 真机与真实 AI 仍未验收。

### 27-R2 审查修复批次

- 清理闭环：普通图片与密文分别持久化待清理日志；DB 提交后重查引用再删；失败可跨重启重试；数据管理显示状态/重试；UI 区分“记录已删除、附件清理待完成”。
- 富文本编号：多段选择拆成每段独立 ORDERED block；编辑/阅读连续编号一致；结尾边界不误格式化；重开归一化多行 ORDERED。
- 恢复测试：Schema 4 导出后经 BackupEngine.prepare/apply 恢复 14 张图片到新 Room，验证顺序与 SHA-256。
- 最终：47 类 / 203 用例 203/203；Lint 0/6/3；APK 27,608,456 字节，SHA-256 `BA5C9001C1959437E2FC4F1B9ABCF56E6F93E4BCA1207AF42CBD81AF67F9108F`；签名与旧版一致；schema/备份/加密格式未变。
- 真机与真实 AI 仍未验收。

### 27-R1 审查修复批次

- 删除生产 RecordRepository 残留的 12 张图片限制；新增真实 Room 14 图、加密 14 图/解锁、schema4 备份往返测试。
- 永久删除改为数据库事务先提交，再查引用清文件；失败保留 pending cleanup，可重试；增加事务失败/共享图片/密文与 verifier 安全测试。
- TextBlockCodec 写入/读取统一 MAX_SPANS、范围、StrictJson 严格字段/类型校验；2000 span 与非法导入测试。
- 节标题/引用/编号按当前/选中段落拆分应用，编辑/阅读显示连续编号，保留选区/span/文字；不新增 schema/payload 版本。
- 文档明确普通图片 1GiB 全局上限与单条加密记录 64MiB 上限不同；补充 keystore 备份提醒。
- 最终全量/Lint/APK：**47 类 / 196 用例 196/196；Lint 0/6/3；APK 27,603,818 字节，SHA-256 `FCA57D567546C6734A422C3C88D15087269FDE45C731665A26B5D52E649BB934`；签名与旧版一致。**
- 真机与真实 AI 仍未验收。

### 任务 19–27：编辑器升级、回收站、置顶、密码提示与交付

- 19 界面清理/搜索图标；20 正文末尾统计与路径、光标；21 结构化富文本；22 取消12张限制/清单零默认项；23 Room 3→4 + 备份4；24 回收站/置顶；25 密码提示；26 versionCode 13/升级说明；27 主机回归。
- 最终：46 类 / 186 用例 186/186；Lint 0/6/3；Debug APK 27,393,976 字节，SHA-256 `64D01EF8BA2FA3B216BA1500B1EBB83EBB4E5EEC38723728BFF985632F91D637`；签名与旧版一致。
- 真机验收、真实 AI 服务和真实覆盖升级仍未执行；不得把 Robolectric/MockWebServer 结果说成真机/真实服务。
- 验证报告：[verification-task19-27.md](../../verification-task19-27.md)；真机清单：[PHONE-CHECK-task19-27.md](../../PHONE-CHECK-task19-27.md)；升级：[upgrade-0.7.0.md](../../upgrade-0.7.0.md)。

### 修复批次 12-R2/12-R3/13-R2/15-R2 与文档清理

- 12-R2 `9967310`：`OrganizeRequestState` 代次保护；开始/取消/清理都会推进代次，只有当前代次能写 preview/error/busy；确定性 A 取消→B 启动→A 延迟返回测试通过。
- 12-R3 `4c0113e`：`prepareAiOrganize()` 在保存快照期间短期冻结编辑和导航，`committedVersion == localVersion` 才返回；网络请求期间不冻结，继续依靠 revision/localVersion 拒绝旧结果；并发编辑测试通过。
- 13-R2 `7afc983`：记录总数不变、原地加密锁定后，首页旧结果/标题/摘要和结果数量及时消失；状态行保持 locked、标题为空；没有解锁或读取明文。
- 15-R2 `5914663`：U+0085 NEXT LINE 与 NBSP/figure space 同样排除，SDK 26/35 测试通过。
- 任务 16：标记已完成；README/design/ai-guide/learning/进度已同步。
- 任务 17：主机集成验证完成；全量 43 类 / 176 用例 176/176，Lint 0/6/3，Debug APK 构建成功，schema 无变化。
- 任务 18：未开始；真机验收清单已准备，不能用 Robolectric 代替。
- 明确未完成：真实 AI 服务/真实密钥未联调；真机键盘、字体放大、Emoji 输入、图片选择器、锁屏/超时未验收。

### 修复批次 12-R/13-R/15-R 与任务 16

- 12-R `f71e7ae`：请求前 `persistNow`，冻结 entryId/revision/localVersion/sourceText/连接快照；共享 `organizeSourceText` 过滤空 Text；预览保存校验快照；配置变化拒绝；离开编辑页取消并清理旧预览；API Key 不进入 Compose。确认文案改为只发送正文。
- 13-R `6f2872a`：首页搜索用 `snapshotFlow(query, entries)` + `collectLatest` + 250ms 防抖；额外监听 entries 内容立即失效旧结果；新增同数量内容更新测试。
- 15-R `5bbd0c2`：SDK 26 与 35 字素测试；NBSP/figure space 等 Unicode 空白不计。
- 任务 16：同步 README、design、ai-guide、learning、PROGRESS/WORK-REPORT；明确 Mock 测试不等于真实 AI/真机。
- 任务 17：主机集成验证完成，全量 43 类 / 176 用例 176/176；Lint 0/6/3；Debug APK 构建成功；数据库 schema 无变化；真机验收仍未执行。
- 验证报告：[verification-task12-17.md](../../verification-task12-17.md)；真机清单：[PHONE-CHECK-task12-17.md](../../PHONE-CHECK-task12-17.md)。

### 任务 12–15 功能批次

- 任务 12：普通随手记的 AI 整理入口、服务地址确认、可编辑预览、确认后保存；取消/失败不改原文，sourceText 保留，空任务不落库。commit `42b1c70`。
- 任务 13：纯内存本地搜索，覆盖日记/随手记/Checklist/原始语音/备注，锁定记录排除，不做 FTS/网络。commit `d3dc1a2`。
- 任务 14：首页标题下防抖搜索，结果跨 Tab，显示类型/时间/摘要，点击打开，清空恢复原 pager。commit `c54c394`。
- 任务 15：Android ICU grapheme 字数统计，排除空白，Emoji/旗帜/组合 Emoji 按可见字符；待办编辑显示完成进度。commit `8504474`。
- 批次强制全量：41 类 / 165 用例 165/165；Lint 0/6/3；构建成功。
- 集成检查：搜索点击走 `state.open`，AI 保存走现有 revision/persist，字数只读 draft；未改数据库/加密/备份协议。
- 未完成：任务 16–18；无真机验收。

### 任务 11-R4 / 真实网络延迟测试

- 删除 ObservedBody 的 release 锁存和所有人工释放逻辑。
- 使用 MockWebServer `setBodyDelay(5s)` 让真实网络正文迟到；包装 ForwardingSource 只在第一次 `Source.read()` 入口释放 bodyStarted，然后直接调用 `super.read()`。
- 取消/超时测试不再主动放行读取；确认 bodyStarted 后取消，验证 Call 取消、协程结束、Response 关闭均在 1 秒内。
- 业务网络实现未改。
- 测试：定向 14/14；全量 38 类 / 149 用例 149/149；Lint 0/6/3；构建成功。
- 未增加 UI/保存，未开始任务 12。

### 任务 11-R3 / Source.read 锁存修复

- 删除读取前的 `onBodyReadStarted` 测试钩子；测试改用自定义 ResponseBody/Okio Source，在真正的 `Source.read()` 入口释放锁存，证明取消发生在正文阻塞期间。
- 取消测试使用 5 秒阻塞正文，要求 Call 取消、协程结束、Response 关闭均在 1 秒内；超时测试同时检查实际耗时。
- `onResponse` 的 `catch (Throwable)` 改为 `catch (Exception)`，JVM 严重错误不再被当作普通请求失败。
- 保留现有 suspendCancellableCoroutine 读取架构、协议、错误分类和 AI 配置。
- 测试：定向 14/14；全量 38 类 / 149 用例 149/149；Lint 0/6/3；构建成功。
- 未增加 UI/保存，未开始任务 12。

### 任务 11-R2 / 及时取消修复

- 重做读取：单个 `suspendCancellableCoroutine` 覆盖请求和正文读取；OkHttp 后台回调线程读完正文后再 resume。
- 取消时 `invokeOnCancellation { call.cancel() }` 立即触发，不再等 Job 完成；超时同样能中断正文阻塞。
- Response 在正常、异常、取消竞态中关闭；不吞 CancellationException，保留 NETWORK_ERROR 分类。
- 测试使用 5 秒延迟正文和“正文读取已开始”锁存，取消在 1 秒内完成；超时测试同时检查实际耗时。
- 测试：定向 16/16；全量 38 类 / 151 用例 151/151；Lint 0/6/3；构建成功。
- 本步未修改协议/提示词/配置，未增加 UI，未开始任务 12。

### 任务 11-R / 读取线程与授权修复

- 响应头等待和正文读取统一在 IO 线程执行；协程完成/取消会取消底层 OkHttp Call，覆盖正文读取阶段。
- 超时通过 withTimeout 取消读取，网络 IOException 分类为 `NETWORK_ERROR`；保留 HTTP/TIMEOUT/INVALID_JSON/SCHEMA 区分。
- Response 正常关闭，取消竞态下也会 close；不吞 CancellationException。
- 新增延迟流式读取线程、正文取消、正文超时、正常关闭、网络失败测试。
- 文档补充授权边界：确认地址必须等于实际请求地址；配置变化后必须重新确认，长期 consent 不能授权任意地址。
- 测试：定向 16/16；全量 38 类 / 151 用例 151/151；Lint 0/6/3；构建成功。
- 本步未增加 UI/保存，未开始任务 12。

### 任务 11 / AI 整理服务接入

- 新增 `ChecklistOrganizeService`（core/ai）：复用 `SavedConnection`、`AiClient`、`DiagnosticTrace`；`AiViewModel` 增加服务入口，不建立第二套配置。
- Chat Completions 发送 system/user 两条消息；Responses 使用 system 内容作为 `instructions`，`input` 只含 user JSON，避免与聊天默认 instructions 冲突。
- 只接受未锁定、无 Checklist 的随手记文字；不发送图片、其他记录或聊天历史；加密记录即使解锁也拒绝。
- 严格 JSON 解析复核契约：未知字段、重复键、错误类型、空分组/空事项、超限均拒绝；原文超 10,000 直接拒绝，不截断。
- 支持请求取消、超时（withTimeout + cancel）、HTTP 错误、空响应和非法 JSON；请求前通过 `requestNotice`/consent 告知服务地址。
- 新增 MockWebServer 测试：两种协议请求 JSON、成功、非法 JSON、重复键、HTTP、超时、取消、长度/加密、诊断日志隐私。
- 测试：定向 12/12；全量 38 类 / 147 用例 147/147；Lint 0/6/3；构建成功。
- 未完成：任务 12 UI/预览/保存；未发真实 API 请求。

### 任务 10-R2 / 角色边界修订

- 删除“服务只支持单条消息时把系统规则和用户 JSON 拼接”的降级方案。
- 明确 AI 整理必须使用独立的 system/user 消息角色，复用现有 `AiClient` 的 `ChatTurn` system/user 能力；无法保留角色分离的服务不启用该功能。
- 明确 JSON 序列化只保护结构和字符串边界，不能保证不受提示注入；严格解析负责结构，预览和人工确认负责最终把关。
- 本步只改文档，未修改业务代码，未开始任务 11。

### 任务 10-R / 契约复审修正

- 完全重复任务样例改为“买牛奶”×3；新增“买牛奶；买低脂牛奶”样例，明确相似任务不合并、保留不同约束。
- 样例 1 保留“明天”等原文已有时间/数量/对象/限定条件；Prompt 明确不得编造或擅自删除。
- source 输入改为 system 规则 + user JSON（`sourceText` JSON 转义），不再用 `<source>` 标签；新增包含 `</source>`、伪造标签和注入文字的样例。
- 科研分类修正：明确提出的研究行动可为待办；仅兴趣/猜测进入 referenceNotes，不再按“研究”一词机械分类。
- 本步仅改文档，不改 `AiClient`/`AiViewModel`/`ConnectionStore`/UI，不发送真实 API 请求，不开始任务 11。

### 任务 10 / AI 整理输出契约

- 新增 [10-AI-CONTRACT.md](10-AI-CONTRACT.md)：JSON Schema、Prompt 模板、严格解析规则、字段限制、测试样例和预期结果。
- 契约明确：AI 不返回 `completed/sourceText/id`；App 初始化 `completed=false`，并自行保存原始输入。
- `referenceNotes`/`uncertainItems` 通过一个现有 `DocumentBlock.Text` 块映射，不新增数据库/加密/备份字段。
- 分类区分可执行任务、研究思路和不确定内容；覆盖重复合并、无任务、恶意提示注入、超长/非法 JSON。
- 本步只写文档，未修改 `AiClient`/`AiViewModel`/`ConnectionStore`/UI，未发送真实 API 请求，未开始任务 11。

### 任务 09-R / 延迟锁定与输入限制

- 所有主动清理会话的安全操作（rekey、改密、解除加密、失败清理）统一清除过期 deferredLock；新解锁清空旧请求，避免旧锁作用于下一次会话。
- `ChecklistEditor` 输入层限制：分组标题 200、事项文字 500、备注 500 字符；超限拒绝本次输入并显示明确提示，不截断已有内容。
- 新增 `SecurityDeferredLockTest`（rekey/改密期间后台锁定不残留）和编辑器超限 UI 测试。
- 测试：定向 10/10；全量 37 类 / 135 用例 135/135；Lint 0/6/3；构建成功。
- 未完成：任务 11–18；无真机验收。

### 任务 09 / 待办清单编辑

- 随手记列表头部新增「＋ 待办清单」，不新增主栏目，不改变原 FAB。
- `RecordState.newChecklist()` 默认一个空分组、一个空事项；标题沿用记录标题；空白新清单不落库。
- 新增 `ChecklistEditor`：编辑清单标题/分组名称、增删分组、增删事项、事项文字/备注、勾选完成；原始语音只读折叠。
- 所有编辑走现有 debounce 自动保存和 revision；加密记录继续 `SecureRecords.saveUnlocked()`。
- 含 Checklist 的记录在阅读页隐藏「转成日记」；Repository 的既有拒绝逻辑保留。
- `SensitiveContentGate` 在页面入口统一覆盖 READ/EDIT，后台锁定时 EditorScreen 也不会渲染标题/正文/图片；新增 Compose 遮罩测试。
- 新增 `ChecklistEditingTest`（空白新清单、CRUD/顺序、加密保存、保存失败保留草稿）和编辑器/隐私遮罩 Compose 测试。
- 测试：定向 7/7；全量 36 类 / 132 用例 132/132；Lint 0/6/3；构建成功。
- 未完成：任务 11–18；无真机验收。

### 任务 08-R2 / 保存生命周期与锁定可见性修复

- `flush()` 返回 `COMPLETED/FAILED/TIMED_OUT/CANCELLED`，不再忽略 `withTimeoutOrNull` 结果；Controller 暴露 `status`，阅读页显示保存中/已保存/保存失败，失败信息不随页面切换或锁定静默清除。
- `back()`、`open()`、`edit()`、`newEntry()` 先等待已入队待办完成再切换；切换期间到达的打开请求会排队，避免用旧 active 读取/编辑。
- 加密记录锁定/切后台时先 `sensitiveHidden` 立即隐藏明文并禁用操作，再排空已接受的保存；完成后才清 session/active。`busy/securityBusy` 期间的锁定请求立即隐藏并 deferred，不会永久丢弃。
- `flush` 超时/取消/未成功处理的请求都会记录失败，不会误标 SAVED；Checklist 阅读页统一显示待办保存状态，不再同时显示“已保存到本机”。
- 新增测试：快速勾选后返回并打开另一条、立即编辑等待最新状态、后台锁定立即隐藏、保存失败/队列失败不误报成功。
- 测试：定向 13/13；全量 35 类 / 127 用例 127/127；Lint 0/6/3；构建成功。
- 未完成：任务 09；无真机验收。

### 任务 08-R / 加密内存与队列生命周期修复

- `entries` 始终保存密文投影；`active` 仅在解锁阅读期间持有明文。`saveChecklist()` 返回 `ChecklistSaveResult(stored, view)`，`applyChecklistEntry()` 只把 `stored` 写入 entries。
- 锁定/返回/切后台时先 `checklistController.flush()`，等当前队列保存完成；保存期间不允许新勾选，完成后才 `clearSensitiveMemory()` 并恢复密文投影。
- `ChecklistController` 改由 `RecordState` 的 ViewModel scope 持有，ReadScreen 不再创建页面级 scope 或 close；队列关闭时让已入队请求继续排空。
- 异步保存完成后若记录已锁定或页面已离开，只应用密文投影，不把明文写回 active/entries。
- 原始语音记录默认折叠，点击“显示原始语音记录”展开；不干扰勾选。
- 新增/更新测试：快速勾选后离开页面、快速勾选后立即锁定、entries 密文投影、关闭队列排空、故障回滚、原始语音折叠。
- 测试：定向 8/8；全量 35 类 / 122 用例 122/122；Lint 0/6/3；构建成功。
- 未完成：任务 09 的新增/编辑/删除事项；无真机验收。
- 状态：随本轮 08-R 提交推送。

### 任务 08 / 待办阅读与快速勾选

- 新增独立 `feature/checklist/`：`ChecklistReadView` 分组显示复选框、事项、备注、进度和原始语音；已完成事项使用删除线和低饱和度文字。
- 首页卡片 `ChecklistCardSummary` 只显示清单标题/完成进度，不展开事项。
- `ChecklistController` 用串行 Channel 队列处理快速点击；每个请求使用当前 active revision，普通记录走 `RecordRepository.save`，加密记录走 `SecureRecords.saveUnlocked`，不写普通明文块。
- 保存失败清空乐观覆盖并显示明确错误；界面回到上次保存状态。
- 新增 `ChecklistReadingTest`（普通、快速连续勾选、新 State 重读、加密保存、故障回滚）和 `ChecklistViewTest`（阅读进度/勾选、首页摘要）。
- 测试：定向 5/5；全量 35 类 / 119 用例 119/119；Lint 0/6/3；构建成功。
- 未完成：任务 09 的新增/编辑/删除事项、任务 11–18；无真机验收。
- 状态：随本轮任务 08 提交推送。

### 任务 07-R / 可读导出边界修复

- `readable.checklistText()` 和 HTML 使用与 `Checklist.progress()` 相同的 `ChecklistItem.hasContent()`：文字或备注至少一项非空；空白占位不生成 `[ ]`、checkbox 或列表。
- 无标题且无有效事项的分组跳过；有标题但无有效事项只保留标题，不生成空 `<ul>`。
- 不再对包含原始语音的整个 TXT 结果 `trimEnd()`；sourceText 末尾空格和换行原样保留。
- 新增测试：空白占位不生成 TXT/HTML checkbox、空分组无空标题/列表、仅备注事项计入、source 末尾空白保留；原有 TXT/HTML/复制/图片顺序测试继续通过。
- 测试：定向 `ReadableChecklistExportTest` 5/5；全量 33 类 / 114 用例 114/114；Lint 0/6/3；构建成功。
- 状态：随本轮 07-R 提交推送。

### 任务 07 / TXT 与 ZIP 可读导出

- `ReadableExport` 统一渲染 Checklist：TXT 使用 `[ ]`/`[x]`、分组标题、备注和“原始语音记录”；图片占位和块顺序保持。
- ZIP 的 HTML 对标题、分组、事项、备注、原始文字全部 HTML 转义；使用只读 `<input type="checkbox" disabled>`，无 JavaScript、无外部资源。
- 复制全文改用 `ReadableExport.copyText()`；普通 TXT、系统分享、单次授权明文 TXT 复用 `ReadableExport.text()`；批量可读 ZIP 继续过滤 `locked` 记录，包括内存中已解锁的加密记录。
- 新增 `ReadableChecklistExportTest`：中文/英文/换行/特殊字符、HTML 注入、勾选状态、备注、原始文字、图片顺序、锁定记录排除。
- 任务 17/18 已记录 16MiB 恢复边界的 Robolectric/Windows 环境限制；留待最终回归和真机验收。
- 测试：定向 ReadableChecklistExportTest 3/3；全量 33 类 / 112 用例 112/112；Lint 0/6/3；构建成功。
- 未完成：任务 08/09 的待办 UI；无真机验收。
- 状态：随本轮任务 07 提交推送。

### 任务 06-R / 备份安全复审修复

- `BackupCodec.readJsonValue()` 改为有界构建：复用 `ChecklistLimits.MAX_PAYLOAD_BYTES` 和 `MAX_JSON_DEPTH`，在读取每个片段时检查 UTF-8 字节数和嵌套深度，不再等整段 payload 构造完才校验。
- `RecordRepository.restoreBatch()` 的最终文字容量改用 `BackupLimits.recordTextLength()`，与普通保存、加密和备份使用同一口径；新增共享 `requireRestoreTextCapacity()` 边界测试。
- `SecureRecords.cleanupFailedSeal()` 删除前查询数据库实际引用；查询失败或状态不确定时保留文件。`saveUnlocked()`、`rekeyRecord()`、`changePassword()` 的失败清理统一走该逻辑。
- 新增清理保护测试：数据库仍引用的密文保留、无引用新密文可回收、引用查询失败时保留；保留已有事务回滚测试。
- 测试：定向 4 类 / 25 用例 25/25；强制全量 32 类 / 109 用例 109/109；Lint 0/6/3；构建成功。
- 未完成：任务 07 可读 ZIP/TXT 的 Checklist 渲染、任务 08/09 UI；无真机验收。
- 状态：随本轮 06-R 提交推送。

### 任务 06 / JSON 备份恢复兼容

- `BackupCodec` 新增格式 3：普通 Checklist 块写入 `type=checklist` 的 `payload`；含普通 Checklist 或 v2 加密记录的备份写 `schemaVersion=3`，普通图文和 v1 加密记录仍写 2。
- 读取接受格式 1/2/3；格式 1/2 出现 Checklist 或 v2 加密载荷直接拒绝；格式 3 继续兼容旧普通记录、v1 密文和附件。
- Checklist payload 复用 `ChecklistCodec` 严格解析；`BackupCodec` 的流式读取会保留重复字段，再交给严格解析器，不另写一套验证逻辑。
- `BackupLimits` 统一普通/加密/恢复容量：文字总量包含 Checklist 的完整显示文字，单条记录、加密保存、恢复点和撤销使用同一口径；保留旧超限记录可缩小保存的既有处理。
- `BackupEngine` 的 `equivalent()` 支持 Checklist 和 v2 版本；冲突预览、重复导入、恢复点、撤销恢复和附件重映射均兼容格式 3。
- 新增 `ChecklistBackupTest`：普通清单格式3往返、加密清单 v2 密文/附件/解锁、格式2拒绝、旧格式1/2回归、重复导入、冲突预览、恢复点/撤销、事务回滚、严格重复字段、容量包含 Checklist。
- 测试：定向 5 类 / 18 用例 18/18；强制全量 32 类 / 106 用例 106/106；Lint 0/6/3；构建成功。
- 未完成：任务 07 可读 ZIP/TXT 的待办渲染、任务 08/09 UI；无真机验收。
- 状态：随本轮任务 06 提交推送。

### 任务 05-R / 加密安全复审修复

- 中文数据库明文扫描改为 UTF-8 字节序列匹配，并增加阳性对照：加密前同一方法必须在 DB/WAL 中检出全部标记，加密后检不出。
- `SecureRecords.saveUnlocked()` 失败清理只删除 `newPayload` 中不在 `currentPayload` 里的新密文；复用图片密文不再被误删。
- 新增事务故障注入测试：SQLite `BEFORE UPDATE` 触发器让 `sealBatch` 失败，验证原记录、原图片密文和原清单都可完整解锁，且无新密文遗留。
- 新增 `ChecklistDocumentRules`：普通保存、加密保存、解锁、备份恢复共用单 Checklist、仅随手记、ID 和上限规则；`saveUnlocked` 的多清单路径测试通过。
- v2 文档改用 `StrictJson` 严格解析，不再先经宽松 `JSONObject`；新增重复字段、错误类型、v1 Checklist 降级拒绝测试。
- `encrypt()` 将记录合法性、容量和序列化预检查移到 `finishPendingCleanup()`/`clearControlledCopies()` 之前；新增预检查失败保护目录的测试。
- 测试：定向 5 类 / 21 用例 21/21；强制全量 31 类 / 100 用例 100/100；Lint 0/6/3；构建成功。
- 未完成：任务 06 备份格式 3、任务 07 可读导出、任务 08/09 UI；无真机安全验收。
- 任务 06 追加提醒：含 v2 加密记录的备份必须用格式 3；恢复点、撤销恢复、重复导入检测、导入预览和事务恢复都要兼容格式 3，格式 2 遇到 v2 必须拒绝（详见 `06-JSON备份恢复兼容.md`）。
- 状态：随本轮 05-R 提交推送。

### 任务 05 / 加密序列化兼容

- `SecureRecords.document()` 新增 Checklist 分支，写入 `{"id","type":"checklist","payload":{...}}`；`unlock()` 用 `ChecklistCodec.decode()` 严格解析，v1 文档若出现 Checklist 直接拒绝。
- `SecureRecords.seal()` 按内容选择版本：无 Checklist 仍写 `EncryptedPayload.version=1`，含 Checklist 写 `version=2`；AES-GCM、PBKDF2 600000、AAD 和密钥管理均未改动。
- `EncryptedPayload` 接受并保留 version 1..2；修复 `parse()` 曾把版本丢回默认 1 的问题（测试发现）。
- 新增 `EncryptedChecklistTest`：
  - Checklist v2 加密/锁定/解锁往返，分组顺序、勾选、备注、原始语音一致；
  - 普通数据库表、WAL/SHM、`encryptedPayload` 不含待办明文；
  - 错误密码、密文篡改失败；v1 文档禁止 Checklist；
  - 修改内容、改密、解除加密路径保留 Checklist。
- `SecureRecordsTest` 增加 v1 TEXT/IMAGE 断言；现有错误密码、改密、解除加密测试继续通过。
- 测试：定向 4/4；强制全量 31 类 / 97 用例 97/97；Lint 0/6/3；构建成功。
- 未完成：任务 06 JSON 备份格式 3、任务 07 可读导出、任务 08/09 UI；备份/导出当前仍不能完整处理待办；无真机安全验收。
- 状态：随本轮任务 05 提交推送。

### 2026-11-26 / 审查问题修复

- 修复 1：`SecureRecords.encrypt()` 在 `finishPendingCleanup()` 和 `clearControlledCopies()` 之前拒绝 Checklist；`seal()` 在写任何密文前再次拒绝。
- 修复 2：`RecordRepository.persist()` 和 `restoreBatch()` 强制一条随手记最多一个 Checklist。
- 修复 3：`ChecklistCodec.decode()` 改为严格 JSON 解析，拒绝重复键、数字冒充字符串、错误布尔值、非 1 版本和非法 JSON。
- 修复 4：`RecordScreens` 的编辑/阅读 Checklist 分支改为明确的“尚未实现”提示，不再 `Unit` 留空。
- 修复 5：`RecordState.draftBody` 检测到 Checklist 时拒绝整段替换并给出明确错误。
- 修复 6：`Checklist.progress()` 只统计有文字或备注的事项，空白占位不计入分母。
- 测试：定向 4 类 / 19 用例 19/19；强制全量 30 类 / 96 用例 96/96；Lint 0/6/3；构建成功。
- 说明：定向测试第一次有 1 个断言因 `JSONObject` 把 `1.0` 序列化成 `1` 而误判，改用 `1.5` 后通过；不是产品失败。
- 状态：只做复审修复，没有开始任务 05–18；修复随本轮复审提交一并推送。

### 任务 04 / Repository 待办读写映射

- 实际修改：
  - `prototype/DocumentBlock.kt`：`plainText()` 纳入 Checklist 的分组标题、事项、备注和原始文字；新增 `displayText()` 与 `isBlankContent()`。
  - `core/repository/RecordRepository.kt`：新增 `BlockEntity.toBlock()`/`DocumentBlock.toEntity()`；`load/persist/restoreBatch` 支持 Checklist；保存前校验 Checklist、空清单不落库、待办只能用于随手记、拒绝待办转日记。
  - `RecordRepositoryChecklistTest`（新增）：创建/读取、改文字、勾选、分组/事项重排、restoreBatch 保 ID、revision 冲突、删除、空清单、日记拒绝、锁定行不读普通块。
- 测试命令：
  - `:app:testDebugUnitTest --tests com.zpw.jianji.RecordRepositoryChecklistTest`
  - `:app:cleanTestDebugUnitTest :app:testDebugUnitTest`
  - `.\scripts\build.ps1`
- 测试结果：
  - 定向：5/5 通过（首次有一个测试断言写错“只反转分组未反转事项”，修正断言后通过，不是产品失败）。
  - 强制全量：29 个测试类、90 个用例，90 通过，0 失败/错误/跳过。
  - Lint：0 errors / 6 warnings / 3 hints。
  - 构建：BUILD SUCCESSFUL；APK 27,224,128 字节，SHA-256 `8B635954BB97CA6E426204638D45B74AF6D92F25DD9208BB5451DC7FFF5CE579`（版本仍 0.6.1）。
- 未解决问题：
  - 加密、备份、导出、UI 遇 Checklist 仍是显式未实现保护分支（任务 05–08）。
  - 未做设备测试；待办还不能从 App UI 创建/查看。
  - `draftBody` 直接替换所有块的风险仍留给任务 08/09 防护。
- 是否允许进入下一步：允许进入任务 05；等待用户明确指定任务文件，不自动开始。

### 任务 03 / 待办数据模型与 Room migration

- 实际修改：
  - `prototype/DocumentBlock.kt`：新增 `Checklist`/`ChecklistGroup`/`ChecklistItem` 和 `progress()`。
  - `core/checklist/ChecklistCodec.kt`（新增）：JSON 编解码、稳定 ID、顺序、完成状态、备注、原始文字和上限校验。
  - `core/database/JianjiDatabase.kt`：`BlockEntity.payload` 可空列；schema 3；`MIGRATION_2_3`。
  - `feature/editor/RecordState.kt`：注册 1→2→3 迁移。
  - `BackupCodec`/`ReadableExport`/`SecureRecords`/`RecordScreens`/`RecordRepository.convert`：为 sealed 类型增加**显式未实现保护分支**，避免静默丢弃待办；不是功能实现，任务 05–08 会替换。
  - `app/schemas/.../3.json`：Room 导出的 schema 3。
  - 测试：`ChecklistModelTest`、`ChecklistMigrationTest`；`SecurityMigrationTest` 补注册 2→3。
- 测试命令：
  - `:app:testDebugUnitTest --tests com.zpw.jianji.ChecklistModelTest --tests com.zpw.jianji.ChecklistMigrationTest --tests com.zpw.jianji.SecurityMigrationTest`
  - `:app:cleanTestDebugUnitTest :app:testDebugUnitTest`
  - `.\scripts\build.ps1`
- 测试结果：
  - 定向：9/9 通过（模型 5、迁移 3、旧 schema1 迁移 1）。
  - 强制全量：28 个测试类、85 个用例，85 通过，0 失败/错误/跳过。
  - Lint：0 errors / 6 warnings / 3 hints（与 01 相同的既有提示）。
  - 构建：BUILD SUCCESSFUL；APK `dist/jianji-0.6.1-preview-debug.apk`，27,224,128 字节，SHA-256 `BFD82762B3C6EDF007E7EE4C4B1BE1432BA116DF0C6B965CB792C5BBE7A28884`（版本号未改，仍 0.6.1）。
- 未解决问题：
  - Repository 的 `load/persist/restoreBatch` 尚未把 `payload` 映射成 `Checklist`（任务 04）；在此之前待办数据只能通过 DAO/编解码器读写，UI/加密/备份/导出会显式拒绝。
  - 待办 UI、AI、搜索、字数统计仍未实现。
  - 无真机；本步只验证主机数据库迁移。
- 是否允许进入下一步：允许进入任务 04；等待用户明确指定任务文件，不自动开始。

### 任务 02 / 产品与数据模型方案

- 实际修改：新增 `DATA-DESIGN.md`；更新本 `PROGRESS.md` 与 `docs/learning.md`。未修改业务代码、数据库、版本号、APK 或签名。
- 测试命令：无（本步只做设计，没有代码改动；当前代码仍是任务 01 的 0.6.1 基线）。
- 测试结果：不适用；任务 01 记录的强制全量 77/77、Lint 0/6/3 仍是当前代码的有效基线。
- 未解决问题：无（第 1–7 项已于 2026-11-24 由用户全部按推荐确认）。
- 是否允许进入下一步：允许进入任务 03；等待用户明确指定任务文件，不自动开始。

### 任务 01 / 当前仓库基线审查

- 实际修改：新增 `BASELINE.md`、本 `PROGRESS.md`；更新 `docs/learning.md`。未修改业务代码。
- 测试命令：
  - `.\scripts\build.ps1`
  - `gradle --no-daemon :app:cleanTestDebugUnitTest :app:testDebugUnitTest`（使用 build.ps1 相同的 JDK/Gradle/缓存环境）
- 测试结果：
  - 构建脚本：BUILD SUCCESSFUL（1m10s；test 任务为 UP-TO-DATE，因此另做强制重跑）。
  - 第一次强制全量：77 个用例，1 个失败（`PrototypeFlowTest.draftIsSavedBeforeReturningToList`，10 秒 Compose 等待超时）。
  - 同用例隔离重跑：通过。
  - 第二次强制全量：26 个测试类、77 个用例，77 通过，0 失败/错误/跳过。
  - Lint：0 errors / 6 warnings / 3 hints。
- 未解决问题：
  - UI 测试在整包负载下有一次 10 秒等待超时，暂记为测试稳定性问题，后续 UI 任务需观察。
  - 无真机、未执行 androidTest；KDF/低内存/锁屏/异常中断仍待设备验收。
  - 待办/搜索/字数统计尚无任何实现；数据模型与备份兼容问题见 `BASELINE.md` 第 5、6 节。
- 是否允许进入下一步：允许进入任务 02（仅方案设计）；等待用户安排，不自动开始。
