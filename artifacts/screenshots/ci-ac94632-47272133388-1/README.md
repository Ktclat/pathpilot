# Android emulator results

Source: `ac94632c1b05c11fe3d674250fe0643d8c31708e`

Local fixtures only; no real account authorization.

| Suite | Expected | Passed | Failed | Skipped | Not finished |
| --- | ---: | ---: | ---: | ---: | ---: |
| codex-login | 3 | 3 | 0 | 0 | 0 |
| mcp-ui | 1 | 1 | 0 | 0 | 0 |
| mcp-sqlite | 3 | 3 | 0 | 0 | 0 |
| mdns-ui | 1 | 1 | 0 | 0 | 0 |

Overall: passed.

Raw instrumentation, crash/events logs, APK hashes and original screenshots accompany this report.

## 局域网访问验证

Android 15 模拟器用 OkHttp 默认解析器请求 `http://pathpilot.local:8317/v1/models`，携带共享密钥后收到 HTTP 200。MCP 客户端通过 `http://pathpilot.local:8318/mcp/mdns-fixture` 完成 Streamable HTTP 初始化。用例也覆盖 `127.0.0.1`、局域网 IPv4、主机名修改和关闭域名后回到 IP。

另外使用隔离的 Linux 网络命名空间验证两条独立链路。两个客户端分别用 UDP 临时端口和标准 UDP 5353 查询 mDNS，再以解析结果访问同一个 `pathpilot.local` URL。两条链路都返回各自的 IPv4 地址，模型生成和 MCP 初始化请求均返回 HTTP 200。逐条断开或更换 IP 后，受影响的链路重新应答新地址，另一条链路的发布器保持运行。也覆盖了仅开启模型、仅开启 MCP、同时开启和关闭 mDNS。

网络命名空间使用虚拟以太网模拟不同链路。真实手机的 Wi-Fi、热点、USB、VPN 组合以及 Windows 客户端仍需实机验收。Android 系统解析器在 VPN 或移动数据连接上不查询 `.local`，客户端可使用对应链路的直接 IP。[Android DNS Resolver](https://source.android.com/docs/core/ota/modular-system/dns-resolver#mdns-local-resolution)

## Android 运行截图

- [模型本机地址](screenshots/internal/51-model-loopback.png)
- [模型局域网 IP](screenshots/internal/52-model-lan-ip.png)
- [模型局域网域名](screenshots/internal/53-model-mdns.png)
- [MCP 本机地址](screenshots/internal/54-mcp-loopback.png)
- [mDNS 设置](screenshots/internal/55-mdns-settings.png)
