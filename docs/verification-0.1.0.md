# 0.1.0 原型验证记录

时间：2026-11-16（北京时间）。交付范围是阶段 0 审查和阶段 1 界面原型；V1.0 后续业务功能未验收。

## 最终结果

运行 `scripts/build.ps1`，最终 `BUILD SUCCESSFUL`，退出码 0。包含 `testDebugUnitTest`、`lintDebug`、`assembleDebug`。10 项测试全部通过。Lint 0 errors、2 warnings：一项提示可升级 Gradle（本轮保持已验证组合），一项建议补充旧版 Android 的 fullBackupContent 配置（当前 allowBackup=false，原型不持久存储用户记录；后续数据阶段一起验证各 Android 版本的备份策略）。

APK：`dist/jianji-0.1.0-prototype-debug.apk`。

SHA-256：`BCF22DF94DCC71613E7C5ACFDCAC722EF538B854E3D003995E6740C718EA012F`。

apksigner 验证通过，调试签名。aapt 检查未包含 INTERNET、存储、相机、通讯录等权限，仅 AndroidX 生成的本应用动态接收器签名权限。

## 已验证的行为

- 新空白草稿退出不会生成记录；已有记录可明确清空。
- 相同日记日期复用记录；随手记编辑保留 ID 与创建时间。
- 在历史月份写今天的日记，返回后展示正确月份。
- 上海时区跨午夜，新建采用新日期，正在编辑的旧记录日期不变。
- 锁定示例没有明文标题/正文，不能进入编辑。
- 新随手记输入并返回，在当前进程列表可见，未出现“已保存”假提示。
- 删除需要确认，取消不会删除。
- 320dp 小屏、1.5 倍字体下首页主要入口可见且未超出横向边界。
- 411dp 屏幕页面流程：列表、空态、阅读、编辑、锁定、随手记、AI、配置、设置、数据、隐私。
- Activity 重建后记录编辑文字仍在；这不是进程死亡恢复测试。
- AI 发送操作明确反馈未接入、不发送，不伪造模型回答。
- 生成 11 张 Android 原生渲染截图，人工查看首页/编辑/阅读/AI/设置拼图。
- 单独代码复查发现并修正月份返回位置与跨午夜日期两个问题，复查通过。

## 验证中修复的问题

1. 测试默认窗口较矮，锁定列表项尚未组成；测试改为先滚动找到项目，再点击验证隔离。
2. 师说字体为专用字符子集，不覆盖简记全部标题；换完整 Noto Serif SC，并在 APK 保留 OFL 许可。
3. `windowLightNavigationBar` XML 属性要求 API 27，而项目最低 API 26；移除该属性，由兼容的 edge-to-edge 配置管理系统栏。
4. 增加 Android 12+ 数据提取规则，关闭自动云备份与设备迁移内容，避免后续隐私数据被默认带走。

## 仍未验证及不支持

- ADB 服务启动失败，未连接真机；SDK 目录无模拟器与系统镜像。本轮没有设备安装、系统输入法、真实横屏、系统字体设置、锁屏或强制停止测试。
- Robolectric 的主机渲染和 Activity 重建不能替代这些设备测试。截图不是浏览器模拟图，也不是真机截图。
- 原型文字只有内存态，关闭进程即重置。没有 Room 自动保存与迁移，没有持久记住上次栏目。
- TXT/ZIP/JSON、真实加密、密码修改、API 配置安全存储、真实 AI 请求与会话持久化均待实现。
- 构建工具报告本机 `.android/analytics.settings` 不可写的统计初始化提示；不影响构建结果。未改全局设置。

## 变更范围

- 工程：Gradle Wrapper/配置、构建脚本、独立 Manifest/包名/图标/许可。
- 界面：ui 主题/路由/公共组件；feature/home、feature/editor、feature/ai、feature/settings。
- 原型状态：prototype/PrototypeState.kt。
- 测试：PrototypeStateTest、PrototypeFlowTest、ScreenRenderTest、SmallScreenTest。
- 资料：原始 HTML、师说参考截图、审查/设计/计划/学习/验证文档与界面截图。

相邻师说源码未修改。没有发布、推送或远程创建仓库。
