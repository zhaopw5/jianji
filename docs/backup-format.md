# 简记 JSON 备份格式 1/2/3

UTF-8 JSON，根字段严格为 schemaVersion=1、2 或 3，appVersion、exportedAt（UTC epoch millis）、records、attachments。不支持旧有示例 HTML 当备份，不接收未知版本或未知字段。

records 每项：id（稳定记录 ID）、date（ISO 日期或 null）、title、createdAt、updatedAt、revision、locked=false、blocks。块按数组顺序：文字块 {id,type:"text",text}，图片块 {id,type:"image",fileName}。正文不另存一份，恢复时从块生成。

attachments 每项：fileName（UUID.jpg/png）、bytes、sha256（小写十六进制）、data（字符串数组）。每个 data 元素独立 Base64 编码最多48KiB原始字节，因此单字符串最多65536字符。解码时顺序拼接各块，不可直接把带填充的编码字符串拼起来后解一次。

JSON 写入/读取逐块处理图片，整个图片不需要成为一个超长字符串。总记录与块有显式上限；读取 JSON 的单字符串长度同样受限。图片要同时满足长度、SHA-256、PNG/JPEG实际类型和像素边界。拒绝多余/缺少附件、重复记录ID、重复日记日期、重复字段、非法路径、非法UTF8及截断文档。

恢复保留记录ID、日期、创建/修改时间、文字与块顺序。为防覆盖本机图片，同一备份内的附件映射到新生成的私有文件名；内容哈希不变。revision 为本机并发控制计数，替换时可能增大；幂等比较忽略该计数，并比较实际图文内容和时间。

当前数据库 schema 3 与备份格式独立；数据库与文件不是一个事务：文件先验证并暂存/安装，数据库一次事务切换；失败留下的无引用新文件延迟回收，绝不覆盖旧图片。恢复点为同格式完整 JSON。

格式2 引入 encryptedPayload 与密文附件；当前 locked=true 的完整备份/恢复支持 v1/v2，可读 ZIP 跳过锁定记录并列清单。API Key、密码、聊天和诊断日志不在此格式中。

单个文字块还限制为 UTF-8 最多1MiB，避免超大数据库行无法放入 Android CursorWindow；总文字限制不代表允许把所有文字都放进同一个块。

## 格式2（0.6.0）

新导出 schemaVersion=2，仍兼容读取格式1。每条记录新增 encryptedPayload（普通记录为null）；加密记录 locked=true，title为空、blocks为空，encryptedPayload保存文档及各图片的CipherEnvelope和token，不带明文。附件允许UUID.bin密文，校验长度/SHA256/算法参数；无需密码即可完整恢复密文，查看时必须原密码。文件重命名只改变存储引用，不改变用于认证的记录ID与图片token。API Key与本机默认密码验证设置不随记录备份导出。可读ZIP仍跳过加密记录。

## 格式3（待办，2026-11-26）

`schemaVersion=3` 用于承载 Checklist 或 `EncryptedPayload.version=2`。根字段、记录字段、附件字段与格式2相同；读取器接受 1、2、3。

- 普通 Checklist 块：

```json
{ "id": "...", "type": "checklist", "payload": { "version": 1, "sourceText": "...", "groups": [...] } }
```

payload 与数据库 `BlockEntity.payload` 同构，由 `ChecklistCodec` 严格校验；分组/事项 ID、顺序、完成状态、备注和原始语音都保留。流式读取 payload 时按 UTF-8 字节和嵌套深度实时检查 `ChecklistLimits.MAX_PAYLOAD_BYTES`/`MAX_JSON_DEPTH`，不先构造超限字符串。

- 含 Checklist 的锁定记录仍是 `locked=true`、title/blocks 为空，只保存 `encryptedPayload` 密文和必要算法元数据；备份中不得出现清单明文。
- 普通图文记录和原有 v1 加密记录继续写格式2；只要有一条普通 Checklist 或 v2 加密记录，整份备份用格式3。
- 格式1/2 读取时出现 Checklist 或 v2 加密载荷必须拒绝；格式3 仍兼容格式1/2 的普通记录、v1 密文和附件。
- 备份的 `BackupLimits` 文字总量包含 Checklist 的完整显示文字；普通保存、加密保存、恢复点和撤销恢复使用同一套容量/单清单规则。恢复批次的最终总量也通过 `BackupLimits.recordTextLength()` 校验。
- 内部恢复点、撤销恢复、冲突预览、重复导入和事务恢复都使用同一格式选择；恢复点内容含 Checklist 时自然写格式3。
- 旧格式中没有 Checklist，按原有 TEXT/IMAGE/v1 语义恢复；不改变加密算法或数据库 schema。

## 测试覆盖（格式3）

`ChecklistBackupTest` 覆盖：普通 Checklist 导出/导入、分组/事项顺序与完成状态、备注和原始语音；加密 Checklist 的格式3密文、附件重映射和原密码解锁；格式2 拒绝 Checklist/v2；格式1/2 旧样例继续读取；重复导入、冲突预览、恢复点/撤销、事务回滚、严格重复字段和容量包含 Checklist。

格式3 仍是完整 JSON 备份的契约，不是可读 ZIP/TXT 格式；可读导出的待办支持属于任务07。
