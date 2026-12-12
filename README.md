# 简记 · Jianji

A local-first Android notebook for diaries, quick notes and checklists.  
本地优先的 Android 日记、随手记与待办应用。

[English](#english) · [中文](#中文)

---

## English

### What is Jianji?

Jianji is a personal Android notebook built with Kotlin and Jetpack Compose. It stores diaries, quick notes, checklists and images locally in Room and a private app directory. There is no account and no cloud sync.

### Features

- Diaries and quick notes, with month browsing and backdated diary entries
- Inline images, rich text (bold, highlight, text color) and dividers
- Checklists with groups, group colors, free-form items and progress; paste a text draft and let AI append organized tasks to the current checklist
- Local full-text search across diaries, quick notes and checklists
- Trash and pinning; permanent delete with a confirmation step
- Optional per-record encryption protecting titles, body and images
- Complete JSON backup/restore with conflict preview, recovery point and readable ZIP/TXT export
- Batch export of selected records as merged or per-record JSON/TXT
- AI chat; AI organize can turn a quick note into a clearer note, a condensed note or a grouped checklist, with preview confirmation
- In AI chat you can explicitly select unencrypted quick notes or diaries as context; encrypted records are never selectable
- DeepSeek-style AI assistant screen: persistent local chat history, Markdown-rendered answers, copy as raw Markdown, and a + menu in the composer for reading records
- Local AI memory: bounded USER/MEMORY files, a memory management screen, system-prompt injection, and opt-in auto-extracted candidates with approve/ignore, a master switch, and conservative similar-memory merging
- Local chat history search with an opt-in switch that sends only a few relevant snippets, never the full history
- Optional separate AI data export/import for memories, pending candidates and chat history; the record backup format is unchanged
- Model discovery: after entering a server URL, search the OpenAI-compatible model list without typing an ID
- Six color themes: Black, Gray, Pine, Warm paper, Favorites, Custom, plus a persisted Day/Night mode
- Read-only home-screen widget for pending checklist items

### Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/en-home-current.png" width="280" alt="Home in English"><br>Home</td>
    <td align="center"><img src="docs/screenshots/en-editor-current.png" width="280" alt="Editor in English"><br>Editor</td>
    <td align="center"><img src="docs/screenshots/en-settings-current.png" width="280" alt="Settings in English"><br>Settings</td>
  </tr>
</table>

> These screenshots are rendered from the current Compose UI with English selected. They are not real-device photos.

### Download

- APK: [`dist/jianji-0.7.64-preview-debug.apk`](dist/jianji-0.7.64-preview-debug.apk)
- Minimum Android 8 (API 26)
- Latest release: [v0.7.64-preview](https://github.com/zhaopw5/jianji/releases/tag/v0.7.64-preview)
- SHA-256: `E113AC30C00FB7A1598EDBA3FD4EA5B4BC34BB55965757C0FAADFE522F4A4373`

This is a **preview debug build**, signed with the project’s debug key. It is not a Play Store release.

### Status and limits

- The UI defaults to **Simplified Chinese**; Settings → Language can switch between Chinese and English. Main screens, dialogs and runtime messages are localized; a few low-level service errors may still show original messages.
- Host tests, lint and the debug APK build pass; real-device behavior and real AI services have not been fully accepted.
- Do not treat host/Robolectric tests as real-phone tests.
- Back up records before upgrading, clearing data or changing phones.

### Build

Requirements: JDK 17+, Android SDK 36, Build Tools 35.0.0.

```powershell
cd C:\Users\zpw\Desktop\myApps\jianji
.\scripts\build.ps1
```

Or use Gradle directly:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The debug keystore is in `.tools/android-user/debug.keystore`. Keep it for upgrade compatibility; do not commit it.

### More documentation

- [AI connection](docs/ai-guide.md) · [diagnostics](docs/diagnostics-guide.md)
- [Backup guide](docs/backup-guide.md) · [encryption guide](docs/encryption-guide.md)
- [Images](docs/images-guide.md) · [learning notes](docs/learning.md)
- [Verification report](docs/verification-task19-27.md)
- [Phone acceptance checklist](docs/PHONE-CHECK-task19-27.md)

---

## 中文

### 简记是什么

简记是一个用 Kotlin + Jetpack Compose 编写的本地优先 Android 笔记应用。日记、随手记、待办、图片保存在本机 Room 数据库和应用私有目录中，不需要账号，也不做云同步。

### 功能

- 日记/随手记，支持按月浏览和补写历史日期
- 正文插入图片、富文本（加粗、高亮、字体颜色）和分割线
- 待办清单：分组、分组颜色、进度和复选框；可粘贴一段待办草稿，让 AI 整理后追加到当前清单
- 本机全文搜索日记、随手记和待办
- 回收站、置顶；永久删除有二次确认
- 逐条加密，保护标题、正文和图片
- 完整 JSON 备份恢复、冲突预览、恢复点和可读 ZIP/TXT 导出
- 多选批量导出，可合并或逐条导出 JSON/TXT
- AI 聊天；AI 整理可选择“精简”“条理清晰”或“待办事项”，都会先预览确认
- AI 聊天可以明确选择未加密的随手记或日记作为上下文；加密记录始终不可选
- DeepSeek 风格 AI 助手界面：本机会话持久化、回答 Markdown 渲染、复制得到 Markdown 原文、聊天框 ＋ 中读取记录
- 本地 AI 记忆：有上限的 USER/MEMORY 文件、记忆管理页、注入聊天系统提示；可选的自动提取候选 + 确认/忽略、记忆总开关、相似记忆自动合并
- 本地历史会话关键词检索；可选开关只把少量相关片段交给 AI，不发送完整历史
- 可选的 AI 数据单独导出/导入：记忆、待确认候选和聊天历史；不改变记录备份格式
- 模型发现：填写服务地址后可搜索/筛选模型 ID，也可不填 Key 尝试匿名模型列表
- 6 套主题：黑色、灰白、松绿、暖纸、收藏、自定义，并支持持久化的白天/黑夜模式
- 只读桌面小组件，显示未完成待办

### 界面预览

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home-current.png" width="280" alt="首页"><br>首页 · 随手记与待办</td>
    <td align="center"><img src="docs/screenshots/editor-current.png" width="280" alt="编辑页"><br>编辑 · 格式工具栏</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/reading-current.png" width="280" alt="阅读页"><br>阅读 · 图文与字体颜色</td>
    <td align="center"><img src="docs/screenshots/settings-current.png" width="280" alt="设置页"><br>设置 · 主题与语言</td>
  </tr>
</table>

> 截图由当前 Compose 界面在主机渲染，不是真机截图。

### 下载

- APK：[`dist/jianji-0.7.64-preview-debug.apk`](dist/jianji-0.7.64-preview-debug.apk)
- 最低 Android 8（API 26）
- 最新 Release：[v0.7.64-preview](https://github.com/zhaopw5/jianji/releases/tag/v0.7.64-preview)
- SHA-256：`E113AC30C00FB7A1598EDBA3FD4EA5B4BC34BB55965757C0FAADFE522F4A4373`

这是**预览版 Debug 包**，使用项目调试签名，不是应用商店版本。

### 当前限制

- 界面默认**简体中文**；设置 → 语言可切换中文/English。主要界面、弹窗和运行时提示已英文化；少量底层服务异常仍可能显示原始消息。
- 主机测试、Lint、Debug 构建通过；真机行为和真实 AI 服务仍未完全验收。
- 不能把 Robolectric/主机测试说成真机测试。
- 升级、清数据或换机前请先导出并核对完整 JSON 备份。

### 构建

需要 JDK 17+、Android SDK 36、Build Tools 35.0.0。

```powershell
cd C:\Users\zpw\Desktop\myApps\jianji
.\scripts\build.ps1
```

或直接使用 Gradle：

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

调试签名位于 `.tools/android-user/debug.keystore`，请保留以便覆盖升级，不要提交。

### 更多文档

- [AI 连接](docs/ai-guide.md) · [诊断日志](docs/diagnostics-guide.md)
- [备份说明](docs/backup-guide.md) · [加密说明](docs/encryption-guide.md)
- [图片说明](docs/images-guide.md) · [学习笔记](docs/learning.md)
- [验证报告](docs/verification-task19-27.md)
- [真机验收清单](docs/PHONE-CHECK-task19-27.md)
