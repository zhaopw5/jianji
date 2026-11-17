# 0.2.0 AI 连接与导航验证

日期：2026-11-17。用户确认使用 Wei-Shaw/sub2api，已查阅其路由源码、OpenAI Responses 文档及 DeepSeek 官方调用文档。

## 交付

移除 AI 三点菜单及开发状态预览；历史/新建直接可见，连接配置独立。支持 DeepSeek/OpenAI/sub2API 预设，协议可选择。实际 HTTPS 请求、连接测试、保存/清除加密连接、纯聊天、停止请求、本次运行会话切换可用。

## 验证结果

scripts/build.ps1 退出 0，BUILD SUCCESSFUL；28 项测试全部通过。Lint 0 errors、2 项原有提示。APK 签名验证通过。

- 模拟 HTTP 服务：Responses SSE、Chat SSE、JSON 回复，Unicode、多行 data、Bearer/路径/字段，截断与错误、HTTP 401、重定向拒绝、2MiB 限制、取消。
- URL：根地址补 /v1、保留路径前缀、拒绝 HTTP/查询串/协议路径不匹配。
- 配置存储：保存读取往返、完整配置和密钥无明文、重复保存密文变化、损坏拒绝读取、清除。
- UI：删除演示菜单，历史/新建/配置入口，未发送输入取消确认后保留，中转预设与最终请求地址，无配置/未授权不发送。
- 保留全部记录、转换、滑动指示条、小屏测试与页面渲染。
- 已查看 AI/配置截图。独立代码审查发现消息条数边界和新回复滚动问题，已修复并复查。

初次测试两项因 Robolectric 默认 SDK 与主机 JDK 文件描述符接口不兼容，固定与项目一致的 SDK35。另发现 Android AtomicFile 在 Windows 主机覆盖时静默留下 .new 文件；改为同步临时文件并显式原子替换，失败抛出错误，不误报保存成功。修改后重复保存测试通过。

## 未验证/限制

未持有用户真实 sub2API 域名、密钥和模型权限，未进行真实服务器联调；不能宣称对该部署已实测可用。Android Keystore 与文件系统行为仍需真机验证。

单个已保存连接；聊天文本完成后一次显示（底层请求支持 SSE）；不支持工具调用、图片或附件。历史会话内存保存，退出清空。原始记录仍为内存原型，AI 不读取它们。所有加密记录继续排除。未实现记录的真正加密/持久化/备份。

APK：dist/jianji-0.2.0-preview-debug.apk

SHA-256：383CDD90BAA47408D01F3F4EFCDEB1DAECD0570BE363223BFEBEB6073C4C7BDA

主要文件：core/ai/{AiProtocol,AiClient,ConnectionStore}.kt；feature/ai/{AiViewModel,AiScreens}.kt；ui/JianjiApp.kt、Manifest、Gradle；协议/网络/存储/导航测试及使用说明。新增 INTERNET 权限用于明确发起的聊天或测试，不后台读取记录。
