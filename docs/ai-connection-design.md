# AI 导航与真实连接 · 2026-11-17

用户明确要求重组 AI 导航，并支持 Wei-Shaw/sub2api 中转的 Responses API。此次授权将纯聊天与连接配置提前实现；记录持久化与记录检索不顺带接入。

## 页面

移除三点菜单以及“查看加载状态/查看错误状态”开发预览。顶部返回与连接配置；下一行直接显示历史对话/新建对话；中间消息列表，底部输入/发送或停止。加载和错误只在真实请求发生时出现。

配置分为服务预设（DeepSeek / OpenAI / sub2API 或自定义）、协议（Chat Completions / Responses）、服务地址、模型 ID、API Key、目的地址说明、保存配置、真实轻量测试、清除连接。预设只填推荐协议与地址，模型由用户指定。切换预设需清空密钥，防止把旧密钥送到另一服务。只接受 HTTPS，不跟随重定向。

API Key 随连接配置整体经 Android Keystore AES-GCM 加密后原子替换写入 noBackupFilesDir 的加密文件；不写日志，不进入备份。配置修改不影响当前已保存连接，测试使用当前表单；发送前明确显示接收服务与外部传输说明。测试仅发送固定问候，不读取记录；可能消耗少量服务额度。

## 协议

sub2API 路由已核对：/v1/responses、/v1/chat/completions，Bearer API Key。Responses 用 input，Chat 用 messages；请求启用 SSE，Responses store=false。解析实际文本与终止标记，失败/截断不能报告成功。默认超时，限制响应与上下文长度，支持实际取消请求。

当前版本纯文本聊天。会话在 ViewModel 内存中，支持本次运行的历史切换；进程退出后清空，页面明确提示。没有将检索日记或随手记混入请求。配置可持久保留，聊天与记录仍不持久；不得混淆。

## 验收

模拟 HTTP 服务验证两种协议、路径、请求字段、返回文本、错误、截断及重定向；UI 验证入口、配置和无配置状态；原有记录测试保留。真服务器联调需要用户自行填写域名/密钥/允许的模型，不宣称已有成功实测。

来源（2026-11-17 检查）：
- https://github.com/Wei-Shaw/sub2api/blob/main/backend/internal/server/routes/gateway.go
- https://api-docs.deepseek.com/
- https://developers.openai.com/api/reference/resources/responses/methods/create
