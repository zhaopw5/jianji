# 任务 19–27 集成验证报告

日期：2026-12-06
分支：`work/record-encryption`
基线：`9a4ed16`（任务 19–27 已分任务提交）

## 主机结果

| 项目 | 结果 |
|---|---|
| 强制全量单元测试 | **47 个测试类 / 212 用例，212/212 通过，0 失败** |
| Lint | **0 errors / 6 warnings / 3 hints** |
| Debug APK | **BUILD SUCCESSFUL** |
| 版本 | versionCode **14**，versionName **0.7.1-preview** |
| APK | `dist/jianji-0.7.1-preview-debug.apk` |
| 大小 | **27,358,248 字节** |
| SHA-256 | **`C12BB475B0685AB4C05E6DDC38ED6027A199221E068BD604BAE7DD2C14C7B03E`** |
| 签名证书 SHA-256 | **`673ed9c2a6ec675610f57a719a344e4cf98b4b203484530dbfed98fcfb557df5`**（与 0.6.1 旧 APK 相同） |
| applicationId | `com.zpw.jianji` |

## 覆盖范围

- 0.7.1 迁移热修复：生产 `JianjiDatabase.open` 注册 3→4；真实 schema 3 旧数据迁移；factory 与测试共用入口。
- 27-R4：清理日志进程级互斥、密文/普通分离、UI 串行；并发删除/重试候选保护；空白样式编号边界。
- 27-R3：清理日志先写后删/原子持久化/损坏检测/重试引用检查；旧版多行 ORDERED 阅读与编辑统一编号。
- 27-R2：持久化附件/密文清理与重试、跨重启恢复；多段有序编号边界；BackupEngine 14 张图片完整恢复到新 Room。
- 27-R1：生产 Repository 14 图、加密 14 图锁定/解锁、schema4 14 图备份；永久删除事务顺序/故障注入；TextBlockCodec 严格校验；段落级样式；文档容量边界修正。
- 界面清理、搜索图标与返回/清空。
- 正文末尾字数/进度、实际数据库路径、光标末尾与 BringIntoView。
- 富文本加粗/高亮/编号/引用/标题，普通/加密/HTML/备份持久化。
- 取消 12 张图片固定限制；13+ 图片保存与备份容量边界。
- Room 3→4（pin/trash/hint）真实迁移，备份 schema 4 兼容 1/2/3。
- 回收站软删除/恢复/永久删除与共用附件保护；置顶排序/持久化。
- 密码提示（本机明文元数据、不进入备份）。
- versionCode 13、签名一致、覆盖安装说明。

## 未完成/不可宣称

- **未做真实 Android 真机验收**；Robolectric 结果不能替代手机键盘、字体放大、Emoji 输入、图片选择器和覆盖安装。
- **未做真实 AI 服务联调**；相关测试仍为 MockWebServer。
- 未做升级到 0.7.0 的真实覆盖安装实测；迁移测试是主机 Room 测试。
- 软键盘遮挡、动态光标跟随、富文本选区工具栏体验需真机确认。
- 未执行任务 18 真机验收清单；任务 27 只准备清单。

## 升级注意

- 保留 `.tools/android-user/debug.keystore`；新版证书与旧版一致。
- 覆盖安装使用 `adb install -r`，不要卸载旧版；先导出完整 JSON 备份。
- 首次启动 Room 执行 3→4；旧记录默认不置顶、不在回收站、密码提示为 NULL。
- 备份 schema 4 包含富文本、置顶和回收站状态；不含 API Key、聊天历史、密码提示。
