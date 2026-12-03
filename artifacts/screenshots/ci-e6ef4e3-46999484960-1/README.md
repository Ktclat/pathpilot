# Android emulator results

Source: `e6ef4e384bdf3865ff1103f540ed5d734e5a1134`

Local fixtures only; no real account authorization.

| Suite | Expected | Passed | Failed | Skipped | Not finished |
| --- | ---: | ---: | ---: | ---: | ---: |
| codex-login | 3 | 3 | 0 | 0 | 0 |
| mcp-ui | 1 | 1 | 0 | 0 | 0 |
| mcp-sqlite | 3 | 3 | 0 | 0 | 0 |
| mdns-ui | 1 | 1 | 0 | 0 | 0 |

Overall: passed.

Raw instrumentation, crash/events logs, APK hashes and original screenshots accompany this report.

## mDNS 验证

- [模型共享](screenshots/internal/51-mdns-model-url.png)与 [MCP 共享](screenshots/internal/52-mdns-mcp-url.png)均使用真实 Android 界面和前台服务。用例验证两个服务同时注册、切换 IP 入口、保存自定义域名，以及关闭 mDNS 后两个 HTTP 服务仍在线。
- [设置弹窗](../ci-188f82b-46932877776-1/screenshots/internal/53-mdns-settings.png)为上一个批次的稳定原图。两个批次的生产代码相同，差异仅为 MCP 通知跳转用例的等待方式。
- 本地 JVM 共 207 项测试通过，Lint 0 错误。另用真实 UDP 组播查询验证不同 IPv4 绑定返回相同域名的新地址，并用同一 URL 经实际 RouterServer 请求模拟模型上游。关闭 mDNS 后查询不再收到 A 记录。该协议测试使用 Linux 接口，Windows 与实体手机换 IP 的组合尚待实测。
- [首轮 CI](https://github.com/Ktclat/pathpilot/actions/runs/46932746450)在解析 Kotlin 插件时失败，未执行设备用例。[第二轮](https://github.com/Ktclat/pathpilot/actions/runs/46932877776)的 mDNS 用例通过，MCP 通知跳转用例在切换窗口时失败。修正等待后，本批次 8 项均通过。
