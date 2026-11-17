# 简记

把日常写下来，也留住偶然的念头。

原生 Android 项目，Kotlin + Jetpack Compose。产品需求保存在 [原始规格](reference/product-spec.html)，已参考本机「师说」源码与截图。

## 当前交付：0.3.0 预览版

包含日记/随手记首页、月份浏览、历史日期补写入口、阅读与试写、删除确认、锁定状态，以及 AI 对话、配置、历史、设置、数据管理、隐私说明。

**这是可安装的界面原型，不能作为正式记录工具。** 内容仅在本次进程中保留。关闭进程后，试用文字消失、示例重置；不会显示持久化成功。记录加密、导出和恢复尚未接入。AI 现支持真实纯聊天、连接测试与加密配置保存；不读取记录。对话历史仅本次运行有效。

新增：主页左右滑动切换随手记/日记；随手记 → 更多 → 转成日记，可选日期，已有日记时确认追加，成功后移走原随手记。

首页右上角使用齿轮图标，点击直接进入设置。

## 查看与试用

- 安装包：`dist/jianji-0.3.0-preview-debug.apk`，最低 Android 8。
- 界面截图：`docs/screenshots/overview.png`（电脑上 Android 渲染，不是真机截图）。
- Android Studio 打开整个 `jianji` 目录。
- 包名 `com.zpw.jianji`，与师说独立，可同时安装。

## 学着继续做

先读 [学习说明](docs/learning.md)，再读 [审查报告](docs/audit.md) 与 [分阶段计划](docs/superpowers/plans/2026-11-16-prototype.md)。当前设计决策见 [design.md](docs/design.md)，实际检查结果见 [验证报告](docs/verification-0.3.0.md)。

下一阶段接入 Room 数据库、自动保存、退出重启恢复与栏目偏好；随后实现导出恢复、逐篇加密，完善 AI 记录授权与历史持久化。

## 构建

本机 PowerShell：

```powershell
cd C:\Users\zpw\Desktop\myApps\jianji
.\scripts\build.ps1
```

脚本运行测试、Lint 和调试 APK 构建；临时复用相邻 app-timeline/.tools 下已有的 JDK/SDK/Gradle，不改其源码。若已正确配置 JAVA_HOME、ANDROID_HOME，则可使用自己的工具。Gradle 和依赖首次下载需要网络。

其他电脑安装 JDK 17+、SDK 36、Build Tools 35.0.0 后运行 `./gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`。macOS/Linux 使用 `bash gradlew`。

调试签名位于本项目 `.tools/android-user/debug.keystore`，请保留以便后续覆盖升级；不要提交它。当前为个人试用包，不是商店发布包。

AI 使用与 sub2API 配置步骤见 [AI 连接说明](docs/ai-guide.md)。

连接失败时：连接配置右上角 → 导出日志 → 选择 TXT 保存位置。详见 [诊断日志说明](docs/diagnostics-guide.md)。

日记和随手记可在光标处插入图片，文字与图片交错排列，见 [图片使用说明](docs/images-guide.md)。图文记录仍仅本次运行保留。
