# 0.1.3 菜单视觉统一

2026-11-16，versionCode 4。

- 菜单统一采用 QuietMenu / QuietMenuItem：米白背景、1dp 浅色边框、14dp 圆角、3dp 阴影、关闭色调叠加，16sp 正文字体。
- 记录页与 AI 页共用；删除项用低饱和红色与细线分组，其余操作保持不变。
- 补齐主题的 surfaceContainer 等浮层颜色，避免默认紫灰色出现在菜单和弹窗中。

验证：scripts/build.ps1 构建成功，17 项测试全部通过；Lint 0 errors、2 项原有提示。原有转换、删除确认、切页与设置导航测试通过。通过 WindowInspector 单独截取菜单窗口，人工查看 docs/screenshots/13-more-menu.png，确认配色、圆角、文字与分隔线正常。未做真机视觉验收。

安装包：dist/jianji-0.1.3-prototype-debug.apk

SHA-256：4F074E79D0E3E543189AC162BC06C6E2342198A807FA609B4D1B4E457663ECA6

当前仍为内存原型；未改变保存、加密、联网能力。
