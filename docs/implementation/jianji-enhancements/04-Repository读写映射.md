# 任务 04：Repository 待办读写映射

开始前阅读 `DATA-DESIGN.md` 和任务 03 的实际改动。

## 本步目标

让现有 `RecordRepository` 能正确保存、读取和恢复待办内容。不要做 UI。

## 重点文件

- `core/repository/RecordRepository.kt`
- `prototype/DocumentBlock.kt`
- `prototype/Records.kt`
- `core/database/JianjiDatabase.kt`

## 要求

1. 扩展 `load()`：能把数据库中的待办数据恢复为对应内容模型。
2. 扩展 `persist()`：保存分组、事项、完成状态和顺序。
3. 扩展 `restoreBatch()`：恢复待办时保留稳定 ID 和完成状态。
4. 继续使用现有 revision 冲突保护和 Room transaction。
5. 删除记录时，待办相关数据必须随记录正确清理。
6. 锁定记录不得从普通数据库块中读出明文待办。
7. `plainText()` 或等效摘要函数应明确是否包含待办文字、原始语音和补充说明，避免意外泄漏。

## 测试

- 创建并读取待办；
- 修改一个事项的文字；
- 勾选/取消勾选；
- 修改分组和事项顺序；
- 删除待办记录；
- revision 冲突时不覆盖较新的记录；
- 普通日记、普通随手记和图片记录回归通过。

完成后更新进度和学习说明，停止。
