# 任务 12–17 集成验证报告（2026-11-29）

## 范围

本报告覆盖任务 12–15 的新功能、12-R/13-R/15-R 修复、任务 16 文档同步和任务 17 主机集成回归。没有执行任务 18 真机验收。

## 环境

- 分支：`work/record-encryption`
- 基线：`d8c8c50`
- 主机：Windows + Robolectric/JVM 单元测试
- 构建：`scripts/build.ps1`（JDK/SDK/Gradle 复用相邻 `.tools`）
- 版本：`versionCode 12`，`versionName 0.6.1-preview`
- 数据库 schema：沿用 `JianjiDatabase` 版本 3；本批未改 `app/schemas` 或数据库源码（`git diff d8c8c50..HEAD -- app/schemas ...` 为空）。

## 实际结果

| 项目 | 结果 |
|---|---|
| 强制全量单元测试 | **43 个测试类 / 176 用例，176/176 通过，0 失败** |
| Lint | **0 errors / 6 warnings / 3 hints** |
| Debug APK | **BUILD SUCCESSFUL** |
| APK 路径 | `dist/jianji-0.6.1-preview-debug.apk` |
| APK 大小 | **27,457,416 字节** |
| APK SHA-256 | **`D896E8C04E49D33B5C3CE12491583B8A154EE023EF33148FCFD620DF0CC96082`** |

## 新增/修复功能验证

### AI 整理（12 / 12-R）

- 入口只对普通未加密随手记显示。
- 确认文案与实际请求一致：只发送正文，不发送标题、图片或其他记录。
- 请求前保存草稿，冻结 `entryId/revision/localVersion/sourceText` 与连接快照。
- 预览可编辑；确认后走现有 `persistNow`/revision 保存。
- 取消、失败、空任务、草稿修改、revision/localVersion 变化、连接配置变化都拒绝旧结果覆盖。
- `sourceText` 由服务与 UI 共用的 `organizeSourceText()` 提取，空白 Text 块过滤；图片位于开头/中间/结尾的测试通过。
- API Key 不进入 `AiOrganizeConsent`、Compose 或测试快照；配置比较只保留私有 pending 配置。
- 离开编辑页会取消请求并清理预览。
- 主机测试使用 MockWebServer；**不是真实 AI 服务或真机测试**。

### 搜索（13 / 13-R / 13-R2 / 14）

- 标题、正文、Checklist 分组/事项/备注/原始语音可搜；中文子串、英文大小写不敏感。
- 锁定记录不进入结果，不读取/索引明文。
- 首页结果跨 Tab；显示类型/时间/摘要；点击走 `state.open`；清空恢复 pager。
- `snapshotFlow(query, entries)` + `collectLatest` + 250ms 防抖；同数量内容变化和锁定变化会刷新结果；原地锁定测试确认旧标题/摘要/结果数量立即消失。

### 字数（15 / 15-R / 15-R2）

- Android ICU grapheme；空白（含 NBSP、figure space、U+0085 NEXT LINE）排除；标点、数字、Emoji 计数。
- SDK 26 与 35 的家庭 Emoji、肤色 Emoji、旗帜 Emoji、组合字符测试通过。
- 待办编辑显示完成进度。

### 请求代次与快照稳定性（12-R2 / 12-R3）

- 每个 AI 请求有代次；取消/清理推进代次，旧请求延迟结束时不能覆盖新请求的 busy/error/preview。
- `prepareAiOrganize()` 保存期间短暂冻结编辑/导航；只有 `committedVersion == localVersion` 才返回快照；网络请求阶段不冻结，继续用 revision/localVersion 检测。
- 确定性测试覆盖 A 取消→B 启动→A 延迟结束，以及保存中尝试修改正文。

## 集成检查

- 原有日记/随手记/Checklist 创建、编辑、勾选、删除走现有测试。
- revision 冲突、自动保存、删除、转日记走现有测试。
- JSON 备份/恢复、TXT/ZIP 导出、加密/解锁/改密/解除走现有测试。
- AI 普通聊天、连接配置和诊断走现有测试。
- 新增功能未修改数据库 schema、加密、备份或导出格式。

## 未完成 / 不可宣称

- **未做真实 AI 服务实测**：AI 整理只经 MockWebServer；未用用户 sub2API、真实模型或真实密钥。
- **未做真机验收**：搜索键盘/字体放大、AI 确认交互、Emoji 输入、图片选择器、锁屏/超时等仍需真机验证。
- 任务 18 真机验收未执行；任务 17 不能替代任务 18。
- 搜索仍是内存扫描，未引入 FTS；本批未做超大数据性能实测。
- Lint 的 6 个 warning / 3 个 hint 为既有问题，未隐藏或删除。

## 主机验证边界

Robolectric/MockWebServer 结果只证明 JVM 上的逻辑、UI 语义和请求结构；不能证明真实设备渲染、软键盘遮挡、真实网络、真实 AI 上游或系统选择器行为。
