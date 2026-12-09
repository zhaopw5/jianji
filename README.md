# 简记

把日常写下来，也留住偶然的念头。

原生 Android 项目，Kotlin + Jetpack Compose。产品需求保存在 [原始规格](reference/product-spec.html)，已参考本机「师说」源码与截图。

## 界面预览

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home-current.png" width="280" alt="首页与记录卡片"><br>首页 · 随手记与待办</td>
    <td align="center"><img src="docs/screenshots/editor-current.png" width="280" alt="编辑页与工具栏"><br>编辑 · 标题、正文与格式工具栏</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/reading-current.png" width="280" alt="阅读页"><br>阅读 · 图文与字体颜色</td>
    <td align="center"><img src="docs/screenshots/settings-current.png" width="280" alt="设置页"><br>设置 · 主题与分组颜色图标</td>
  </tr>
</table>

> 截图由当前 Compose 界面在主机渲染生成，用于说明界面结构，不是真机截图；真机测试仍需按验收清单执行。

## 当前交付：0.7.24 预览版

包含日记/随手记首页、月份浏览、历史日期补写入口、阅读与试写、删除确认、锁定状态，以及 AI 对话、配置、历史、设置、数据管理、隐私说明。

**日记和随手记已接入 Room 本地保存，文字、图片和排列顺序不再随进程结束消失。** 编辑器显示“保存中 / 已保存 / 保存失败”，只有实际提交成功才显示已保存。首次启动为空白；未自动生成示例。用户已确认第一阶段手机测试完成。

已提供完整 JSON 图文备份、冲突预览恢复、恢复点、可读 ZIP 与 TXT 分享，详见 [备份使用说明](docs/backup-guide.md)。已支持逐条加密日记与随手记的标题、正文和图片；普通记录在备份中仍为明文，加密记录保留密文；清空或换机前请先核对导出文件可恢复。AI 支持真实纯聊天、连接测试和安全配置保存；纯聊天不读取记录，对话历史仍仅本次运行保留。新增的「AI 整理」只在用户确认后发送当前普通随手记的**正文文字**，不发送标题、图片或其他记录，结果必须预览并再次确认才保存。搜索完全在本机内存进行，锁定记录不进入结果；AI 与搜索都不改变加密、备份、导出格式。

0.6.1 补齐加密编辑：解锁后可以直接插入新图片（系统选择器返回后需再次输入密码，图片直接加密，不落明文临时文件）；保存文字时复用未变化图片的密文，并清理被替换的旧密文。导入的其他密码记录可在解锁后“改用当前统一密码”，批量改密遇到混合密码组会整体拒绝并提示。解锁记录新增“单次授权导出明文 TXT”，确认后授权一次、导出即失效。

加密编辑支持新增图片：选择图片期间应用自动锁定，返回后再次输入密码，图片在内存处理后直接加密。普通记录图片总量受 1GiB 全局上限约束；**单条加密记录解锁图片总量仍为 64MiB**，单图 20MiB，这是内存安全边界，不等于全局 1GiB。密码至少 10 字符，KDF 与低内存设备仍需真机验收。

新增：主页左右滑动切换随手记/日记；随手记 → 更多 → 转成日记，可选日期，已有日记时确认追加，成功后移走原随手记。

编辑普通随手记时可点「AI 整理」：先确认目标服务地址，确认后先保存当前草稿；预览可修改后再保存为待办清单；取消、失败、配置变化或原记录 revision/localVersion 变化都不会让旧结果覆盖原文。首页标题下方的放大镜可展开跨日记、随手记和待办搜索，记录内容变化会重新计算；锁定记录不显示。编辑器正文末尾显示字数、待办进度；编辑支持加粗、高亮、字体颜色和分割线。记录支持收进回收站与置顶，设置中可配置本机密码提示。

当前是 0.7.24 预览版：任务 19–27 的主机测试、Lint 与 Debug 构建已通过，但真机交互、覆盖升级和真实 AI 服务仍未验收。0.7.1 修复了 0.7.0 生产数据库工厂漏注册 3→4 迁移导致旧 schema 3 无法打开的问题；不删除或重建用户数据。主机结果见 [任务 19–27 验证报告](docs/verification-task19-27.md)，真机步骤见 [验收清单](docs/PHONE-CHECK-task19-27.md)，升级说明见 [升级/迁移说明](docs/upgrade-0.7.1.md)。

首页右上角使用齿轮图标，点击直接进入设置。

## 查看与试用

- 安装包：`dist/jianji-0.7.24-preview-debug.apk`，最低 Android 8。
- 界面截图：见上方“界面预览”，图片位于 `docs/screenshots/`（当前 Compose 界面主机渲染，不是真机截图）。
- Android Studio 打开整个 `jianji` 目录。
- 包名 `com.zpw.jianji`，与师说独立，可同时安装。

## 学着继续做

先读 [学习说明](docs/learning.md)，再读 [审查报告](docs/audit.md) 与 [分阶段计划](docs/superpowers/plans/2026-11-17-completion-roadmap.md)。当前设计决策见 [design.md](docs/design.md)，实际检查结果见 [验证报告](docs/verification-0.6.1.md)。

用户已确认第二阶段测试完成。第三阶段当前为加密预览：解锁后支持文字修改、插入/移除图片，64MiB 图片总量上限；不同原密码的导入记录可在解锁后逐条改用当前统一密码，批量改密要求当前密码能解锁全部记录。真机锁屏、超时、插入图片选择器往返、密码派生性能和故障演练仍待验收，不能称为V1.0。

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

日记和随手记可在光标处插入图片，文字与图片交错排列，见 [图片使用说明](docs/images-guide.md)。图文记录自动保存到本机。旧版遗留图片可在设置 → 数据管理恢复；旧版未保存文字无法恢复。

加密使用、安全边界与手机试验见 [加密说明](docs/encryption-guide.md)。加密/改密会清理应用内部明文恢复点、分享缓存与旧预览图片，操作前有明确确认；外部明文备份和相册原图需自行保管。
