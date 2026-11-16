# 简记协作约定

- 用户希望学会如何开发及选择理由，完成实际工作并维护 docs/learning.md。
- 产品基线见 reference/product-spec.html；当前阶段与明确限制见 docs/design.md、README.md。
- 原生 Kotlin + Compose；独立于相邻师说项目，不修改相邻源码。构建工具可临时复用 app-timeline/.tools。
- 原型数据是内存样例，绝不将其描述为已持久保存、真加密或真实 AI 结果。
- 后续 Room、备份、加密、AI 按规格逐阶段落地；数据库不得破坏性迁移，导入先校验后事务，加密必须保护标题与正文。
- 构建入口 scripts/build.ps1；交付前读取测试、Lint 与构建真实结果。电脑渲染不能声称手机实测。
- .tools/android-user/debug.keystore 是本项目调试升级签名，保留，不提交；local.properties、.tools、dist 不纳入版本控制。
