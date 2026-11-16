# 0.1.2 设置入口与滑动指示条

2026-11-16；versionCode 3，包名与签名不变。

- 首页右上角三点菜单改为矢量齿轮，点击直接进入设置，读屏名称为“设置”。
- 下划线位置直接使用 currentPage + currentPageOffsetFraction。移除等待 settledPage 的延迟和默认指示条的第二次动画，标签选中状态跟随 currentPage。
- 新建按钮使用当前可见页确定记录类型。

验证：scripts/build.ps1 成功，17 项测试全部通过，Lint 0 errors（保留原有两项提示），APK 构建成功。新增“手指仍按住时下划线已经移动且未跳到终点”的回归测试，修复前按预期失败，修复后通过。已有双向滑动、点击标签、设置导航、转换与小屏流程通过。

已查看原生渲染首页齿轮截图；尚未进行真机滑动手感验收。当前仍为内存原型。

APK：dist/jianji-0.1.2-prototype-debug.apk

SHA-256：33581BC88EAF351F85392F0B95CE32F055FB8A77F650960C3D3A84E5E5345408
