# 简记首轮原型 Implementation Plan

**Goal:** 建立可安装的原生 Android 界面原型，交付实际构建证据和后续路线。
**Architecture:** 一个 app module，主题/页面/原型状态分离。当前内存数据将由后续 Repository + Room 替换。
**Tech Stack:** Kotlin 2.1.20、Compose、AGP 8.10.1、Gradle 8.11.1、Robolectric。
**Spec:** `docs/design.md`、`reference/product-spec.html`。

## Global Constraints

- Android 8+；无账号，无网络依赖；不收集真实密钥或密码。
- 保留原项目；新工程独立包名与调试签名。
- 只有真实持久化通过验证后才出现“已保存”。

## 当前交付

- [x] 1. 审查与计划：检查工具与师说参考，保存原始规格及设计决策。
- [x] 2. 工程与页面：Gradle/Manifest/主题/主入口；首页、阅读、编辑、AI、设置及各空状态。
- [x] 3. 主机交互验证：栏目、月份、日期、新建/编辑/删除、锁定隔离；配置不收集秘密；Activity 重建与小屏布局验证。
- [x] 4. 交付：10 项测试通过、Lint 零错误、APK，11 张渲染截图，学习说明、测试报告与变更清单。
- [ ] 设备验收：真机或模拟器的键盘、横屏、字体设置和安装试用。当前 ADB 启动失败，未宣称已测。

## 之后逐阶段交付

| 阶段 | 主要文件范围 | 内容 | 验收方法 |
|---|---|---|---|
| 2 本地记录 | core/database、core/repository、feature/editor | Room、日期唯一、偏好、自动保存 | 事务/日期单测，杀进程、重启、后台、快速输入、旋转设备测试 |
| 3 导出恢复 | core/export、feature/settings | TXT、ZIP、版本 JSON、SAF、冲突预览 | emoji/中文往返、重复导入、坏备份回滚、清除后恢复 |
| 4 加密 | core/security、repository、privacy | 标准认证加密、KDF、锁定、改密 | 错误密码、篡改、数据库残留、换机、超时锁定、改密原子性 |
| 5 AI | core/ai、feature/ai、secure config | 纯聊天后接权限检索，流式、停止、历史 | 401/429/断流/超时、请求内容权限测试、加密排除、密钥脱敏 |
| 6 发布 | resources、docs、build | 图标、无障碍、最终安装包 | 真机全流程、APK 签名、权限检查、版本说明 |

每阶段完成构建、相应测试、记录未验证事项再推进。当前不将后续阶段记为完成。
