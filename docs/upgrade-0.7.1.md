# 0.7.1-preview 迁移热修复说明

## 问题

0.7.0 生产 `RecordState.factory` 在创建 Room 数据库时只注册了：

- `MIGRATION_1_2`
- `MIGRATION_2_3`

但数据库版本已升到 4，旧 0.6.1 用户数据库是 schema 3。Room 打开时找不到 3→4 迁移，导致数据库无法打开；App 显示“本地记录未能读取，请重试；不会清空原数据。”

## 修复

- 新增唯一生产数据库创建入口 `JianjiDatabase.open(context, name)`。
- 该入口注册 `MIGRATION_1_2`、`MIGRATION_2_3`、`MIGRATION_3_4`，并保留原有 `synchronous=FULL` / `secure_delete=ON` 回调。
- `RecordState.factory` 改为调用 `JianjiDatabase.open`，不再单独维护迁移列表。
- `RecordState.load()` 失败时用 `Log.e` 记录异常类型和堆栈，但不记录正文、密码、API Key、密钥或密码提示；用户只看到通用安全提示。
- 版本：versionCode **14**，versionName **0.7.1-preview**。
- 未修改 schema 4 的迁移 SQL、备份 schema、加密格式或 debug.keystore。

## 迁移测试

`SecurityMigrationTest` 使用真实 schema 3 数据库，通过生产 `JianjiDatabase.open` 打开并验证：

- schema 版本变为 4；
- 旧记录标题、正文、图片引用和加密载荷保留；
- `PasswordEntity.verifier` 保留，hint 为 NULL；
- `isPinned=false`、`trashedAt=NULL`；
- 没有 destructive migration。

## 安装

```powershell
adb install -r .\dist\jianji-0.7.1-preview-debug.apk
```

- applicationId：`com.zpw.jianji`
- versionCode：14
- 签名证书 SHA-256：`673ed9c2a6ec675610f57a719a344e4cf98b4b203484530dbfed98fcfb557df5`
- APK SHA-256：`EA2E241EFECE84D582AAC92EE360502622963331A2087EDE073755D736E8AC6D`

不要卸载旧版、不要清除应用数据、不要删除现有数据库。覆盖安装前仍建议先导出完整 JSON 备份。
