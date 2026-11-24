# 简记协作约定

- 用户希望学会如何开发及选择理由，完成实际工作并维护 docs/learning.md。
- 产品基线见 reference/product-spec.html；当前阶段与明确限制见 docs/design.md、README.md。
- 原生 Kotlin + Compose；独立于相邻师说项目，不修改相邻源码。构建工具可临时复用 app-timeline/.tools。
- 0.4.0 起正式图文记录由 Room 与永久私有附件目录保存。内存 PrototypeState 仅在测试源码，不能恢复到 APK。0.6.1已实现逐条认证加密预览，并补齐加密编辑插图、逐条改用统一密码、单次授权明文TXT导出；限制与验收见docs/encryption-guide.md、docs/verification-0.6.1.md，不能宣称第三阶段完整验收。0.5.0 实现完整 JSON 图文备份与冲突恢复、可读 ZIP/TXT；容量与设备验收边界见 docs/backup-guide.md。
- 0.2.0 已按用户要求接入真实纯聊天与安全连接存储；见 docs/ai-guide.md。AI 不读取日记/随手记，不能把真实 API 回复误说成演示，也不能把模拟服务测试说成用户 sub2API 实测。
- 后续 Room、备份、加密、AI 按规格逐阶段落地；数据库不得破坏性迁移，导入先校验后事务，加密必须保护标题与正文。
- 构建入口 scripts/build.ps1；交付前读取测试、Lint 与构建真实结果。电脑渲染不能声称手机实测。
- .tools/android-user/debug.keystore 是本项目调试升级签名，保留，不提交；local.properties、.tools、dist 不纳入版本控制。

- 0.3.0 按用户要求支持日记/随手记文字图片交错。见 docs/images-guide.md；0.4.0 图片使用永久目录，不进入 AI 或日志。后续持久化/备份/加密必须同时覆盖块顺序与图片文件。

- 用户已于 2026-11-18 确认第一阶段手机测试完成并授权阶段 B；阶段 A 的主机证据见 docs/verification-0.4.0.md。阶段 B 实施设计见 docs/backup-design.md。

- 加密维护操作与备份串行；锁定数据的标题/正文/图片不能进入普通保存或日志。Room schema2和备份格式2均需兼容已有数据。不得恢复解密临时文件方案。
