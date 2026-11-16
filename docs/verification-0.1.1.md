# 0.1.1 交互改进验证

2026-11-16，包名和调试签名保持不变，versionCode 2。

## 变化

- 首页顺序为随手记、日记，默认随手记；支持左右滑动与点击标签切换。
- 随手记阅读页“更多 → 转成日记”，可选日期，默认今天；确认后移走原随手记并打开目标日记。
- 目标日期有普通日记时明确确认追加，不覆盖原文；锁定日记禁止追加；未来日期拒绝；重复转换不重复追加。

## 验证

`scripts/build.ps1` 完整执行测试、Lint、APK 构建，退出码 0，BUILD SUCCESSFUL。

15 项测试通过：原有 10 项，加 3 项转换规则测试、2 项 UI 手势/转换流程测试。测试先以尚未实现的转换入口运行，3 项规则测试按预期失败，再实现并运行通过。随后单独运行包含新增转换确认框的 2 项渲染检查，通过并查看截图；当前共 16 个测试用例。

Lint 无错误，保留原有工具版本升级与旧版备份配置的两项提示。独立代码复查未发现需修复的问题。

安装包：`dist/jianji-0.1.1-prototype-debug.apk`。

SHA-256：`11A5E454AE2E297B739127FA765278E7EF92442EE20E14C4641F8B9525BBE343`。

当前仍为内存原型；转换不代表已持久保存。测试是 Robolectric 主机运行，未做真机滑动手感和系统日期选择器的设备验收。

变更文件：HomeScreen.kt、PrototypeState.kt、RecordScreens.kt、新增 ConvertToDiaryDialog.kt；ConversionTest.kt、SwipeConversionFlowTest.kt、ScreenRenderTest.kt；版本配置及学习、设计、验证文档。上轮栏目顺序调整同时保留。
