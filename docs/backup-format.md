# 简记 JSON 备份格式 1

UTF-8 JSON，根字段严格为 schemaVersion=1、appVersion、exportedAt（UTC epoch millis）、records、attachments。不支持旧有示例 HTML 当备份，不接收未知版本或未知字段。

records 每项：id（稳定记录 ID）、date（ISO 日期或 null）、title、createdAt、updatedAt、revision、locked=false、blocks。块按数组顺序：文字块 {id,type:"text",text}，图片块 {id,type:"image",fileName}。正文不另存一份，恢复时从块生成。

attachments 每项：fileName（UUID.jpg/png）、bytes、sha256（小写十六进制）、data（字符串数组）。每个 data 元素独立 Base64 编码最多48KiB原始字节，因此单字符串最多65536字符。解码时顺序拼接各块，不可直接把带填充的编码字符串拼起来后解一次。

JSON 写入/读取逐块处理图片，整个图片不需要成为一个超长字符串。总记录与块有显式上限；读取 JSON 的单字符串长度同样受限。图片要同时满足长度、SHA-256、PNG/JPEG实际类型和像素边界。拒绝多余/缺少附件、重复记录ID、重复日记日期、重复字段、非法路径、非法UTF8及截断文档。

恢复保留记录ID、日期、创建/修改时间、文字与块顺序。为防覆盖本机图片，同一备份内的附件映射到新生成的私有文件名；内容哈希不变。revision 为本机并发控制计数，替换时可能增大；幂等比较忽略该计数，并比较实际图文内容和时间。

数据库 schema 本轮仍为1，没有破坏性迁移。数据库与文件不是一个事务：文件先验证并暂存/安装，数据库一次事务切换；失败留下的无引用新文件延迟回收，绝不覆盖旧图片。恢复点为同格式完整 JSON。

未来加密格式需升级备份 schema 并定义密文/salt/nonce/KDF 元数据；当前 locked=true 的完整备份与恢复明确拒绝，可读 ZIP 跳过锁定记录并列清单。API Key、密码、聊天和诊断日志不在此格式中。

单个文字块还限制为 UTF-8 最多1MiB，避免超大数据库行无法放入 Android CursorWindow；总文字限制不代表允许把所有文字都放进同一个块。

## 格式2（0.6.0）

新导出 schemaVersion=2，仍兼容读取格式1。每条记录新增 encryptedPayload（普通记录为null）；加密记录 locked=true，title为空、blocks为空，encryptedPayload保存文档及各图片的CipherEnvelope和token，不带明文。附件允许UUID.bin密文，校验长度/SHA256/算法参数；无需密码即可完整恢复密文，查看时必须原密码。文件重命名只改变存储引用，不改变用于认证的记录ID与图片token。API Key与本机默认密码验证设置不随记录备份导出。可读ZIP仍跳过加密记录。
