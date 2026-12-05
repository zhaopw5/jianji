# 简记 0.7.0-preview 安装与升级说明

## 版本

- applicationId：`com.zpw.jianji`
- versionCode：`13`（必须大于旧版 12，Android 才判定为升级）
- versionName：`0.7.0-preview`（只用于显示，不能代替 versionCode）
- 最低 Android：8（API 26）

## 签名

- 继续使用项目 `.tools/android-user/debug.keystore`，不重新生成、不替换。
- **必须单独备份 debug.keystore**：它是覆盖升级的身份凭据，丢失后将无法生产可覆盖安装的更新。
- debug.keystore 不能提交 GitHub，也不能放进公开备份；它不是应用数据，但泄露签名私钥会让他人伪造同包名 APK。
- 旧版 `dist/jianji-0.6.1-preview-debug.apk` 的证书 SHA-256：
  `673ed9c2a6ec675610f57a719a344e4cf98b4b203484530dbfed98fcfb557df5`
- 新版构建后应使用 `apksigner verify --print-certs` 核对证书 SHA-256 与旧版一致；不一致时停止安装，不要用卸载旧版来绕过。

## 安装

Android 通过 **applicationId + 签名证书 + 更高的 versionCode** 识别覆盖升级。正常覆盖安装会保留应用私有数据库、图片目录、加密密文和连接配置。

建议步骤：

1. 在旧版中导出完整 JSON 备份并确认可读取。
2. 在电脑核对 APK SHA-256 与发布记录一致。
3. 手机已连接 ADB 时：
   `adb install -r .\dist\jianji-0.7.0-preview-debug.apk`
4. 打开 App。首次启动由 Room 执行 `MIGRATION_3_4`：旧记录默认不置顶、不在回收站，旧密码 verifier 不变、提示为 NULL。
5. 检查原有记录、图片、加密解锁、备份和搜索。

## 数据风险

- **卸载应用可能清除应用私有数据**；不要用卸载/重装来测试升级。
- 不要清空数据库来绕过 Room migration。
- 升级前仍应保留外部 JSON 备份；备份不包含 API Key、聊天历史、密码提示或诊断日志。
- 如签名不一致而无法覆盖安装，说明 APK 来自不同签名环境，应回到原签名构建；不要删除用户数据强行安装。
