# 任务 03：待办数据模型与 Room migration

开始前必须阅读并遵循已确认的 `DATA-DESIGN.md`。

## 本步目标

只完成数据模型和数据库迁移，不实现 UI、AI 或搜索。

## 重点文件

- `core/database/JianjiDatabase.kt`
- `prototype/DocumentBlock.kt`
- `prototype/Records.kt`
- `app/schemas/com.zpw.jianji.core.database.JianjiDatabase/`

## 要求

1. 在现有记录模型上扩展，不新建第二套日记/随手记数据库。
2. 保留 `DocumentBlock.Text` 和 `DocumentBlock.Picture` 的既有语义。
3. 增加待办分组和事项的数据结构，事项必须有稳定 ID、文字和完成状态。
4. 如果需要增加 `BlockEntity` 字段，必须提供默认值，使旧记录迁移后仍被解释为原有文字或图片块。
5. 数据库版本按实际情况递增，提供 schema 2 到新版本的显式 Migration。
6. 更新 Room schema 导出文件。
7. 不修改现有加密算法、备份格式和 UI。

## 测试

- schema 2 旧数据库迁移后，日记和随手记数量、标题、正文、图片顺序保持不变；
- 旧 TEXT / IMAGE block 映射不变；
- 新 Checklist 数据能创建、读取；
- 分组顺序、事项顺序、稳定 ID 和完成状态可正确表示。

## 验收

Migration 测试通过；没有 destructive migration；没有清空数据库；原有测试不因模型重构而被删除。

完成后更新进度和学习说明，停止。
