# Android emulator results

Source: `85b8de211ca8cff2caff77bc15e1df671794217f`

Local fixtures only; no real account authorization.

| Suite | Expected | Passed | Failed | Skipped | Not finished |
| --- | ---: | ---: | ---: | ---: | ---: |
| codex-login | 3 | 3 | 0 | 0 | 0 |
| mcp-ui | 1 | 1 | 0 | 0 | 0 |
| mcp-sqlite | 3 | 3 | 0 | 0 | 0 |
| mdns-ui | 1 | 1 | 0 | 0 | 0 |

Overall: passed.

Raw instrumentation, crash/events logs, APK hashes and original screenshots accompany this report.

## 共享地址截图

- [模型 · 本机](screenshots/internal/51-model-loopback.png)
- [模型 · 局域网 IP](screenshots/internal/52-model-lan-ip.png)
- [模型 · 已注册的域名](screenshots/internal/53-model-mdns.png)
- [MCP · 本机](screenshots/internal/54-mcp-loopback.png)
- [mDNS 设置](screenshots/internal/55-mdns-settings.png)

设备用例从回环地址和手机 IPv4 地址鉴权访问 `/v1/models`，同时验证域名选择、改名、停用后回退到 IP。另用独立的 UDP mDNS 客户端验证了重绑 IP 后的 A 记录及同一 URL 的模型请求。RikkaHub 与 Windows 实机未参与这批测试。
