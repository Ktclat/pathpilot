# PathPilot

原生 Android AI 路由与共享应用。手机统一管理 Codex 订阅、DeepSeek API 和自定义模型服务，为本机应用和局域网设备提供模型 API 与 MCP 工具入口。

使用 Kotlin、Jetpack Compose 和 Material 3 Expressive。路由服务运行在 Android 前台服务中，日常使用无需 Termux 或命令行。支持 Android 8.0（API 26）及以上，常规安装包仅包含 **ARM64**。

## 功能

| 功能 | 当前实现 |
| --- | --- |
| Codex 订阅 | 浏览器 PKCE 登录与设备代码登录、令牌刷新、获取订阅模型目录、选择共享模型 |
| 多供应商 | DeepSeek 与自定义 OpenAI 兼容 API；获取模型或手动填写模型 ID |
| 模型管理 | 按供应商分组，设置客户端模型名称、上游模型和启用状态 |
| 模型共享 | 本机与局域网地址、多个网络接口选择、独立 `sk-` 密钥、总开关 |
| 模型协议 | Models、Chat Completions、Responses；具体供应商范围见 [API 文档](docs/api.md) |
| MCP | 精选远程预设与自定义连接、获取与选择工具、独立共享服务；实现 MCP 2025-11-25 Streamable HTTP Tools |
| MCP 调用记录 | 本机保存最近 1,000 条工具调用记录，按日期、连接和工具筛选，查看结果与耗时 |
| 统计 | 请求与 Token 趋势、供应商/模型汇总、请求详情；基于本机保留的最近 1,000 条记录 |
| 设置 | 主题内统一设置明暗、Android 12+ 动态取色和五种固定配色；简体中文/English、上游代理 |
| 备份 | `.ppbackup` 口令加密导入导出，恢复预览，可选包含 Codex 登录状态 |

模型和 MCP 分别启停、分别鉴权。MCP 工具由支持 MCP 的客户端调用；模型 API 本身不负责自动执行工具。统计使用上游返回的用量，不推算订阅剩余额度或费用。

## 开始使用

从 [GitHub Actions](https://github.com/Ktclat/pathpilot/actions/workflows/android.yml) 下载正式签名的 `PathPilot-arm64` 产物，或从 [Releases](https://github.com/Ktclat/pathpilot/releases) 下载已发布的 APK。

从旧包名 `dev.pathpilot.app` 迁移时，先在旧 App 的「设置 → 备份」导出，然后安装 `io.github.ktclat.pathpilot` 并导入。两个包可同时安装。需要恢复旧端口及共享密钥时，在导入预览中选择恢复连接设置，再停止旧 App 的共享。此后同包名、同签名且版本码递增的 APK 可覆盖安装。

1. 打开「模型」，点击添加供应商，选择 Codex 订阅、DeepSeek 或自定义来源，完成登录或填写 API Key。
2. 进入供应商，点击「获取模型」并保存所选模型；也可手动添加。该页统一管理供应商配置、共享模型名称和开关。
3. 在「共享」页打开模型共享。手机上的其他应用选择「本机」，电脑等设备选择「局域网」，复制对应地址和访问密钥。
4. 在客户端选择受支持的 OpenAI 兼容接口，填写地址、共享密钥和模型名称。

| 客户端位置 | 模型 Base URL 示例 |
| --- | --- |
| 与 PathPilot 在同一手机 | `http://127.0.0.1:8317/v1` |
| 同一局域网的其他设备 | `http://192.168.1.50:8317/v1`，IP 以手机显示为准 |

「共享」和 MCP 连接详情默认显示本机地址，切到「局域网」后优先显示手机 IP。开启共享后，PathPilot 会在支持 IPv4 组播的 Wi-Fi、热点、网线和 USB 共享接口自动发布同一域名。支持 mDNS 的客户端可从地址菜单选用 `http://pathpilot.local:8317/v1` 或 `http://pathpilot.local:8318/mcp/<连接ID>`。地址变化时只更新受影响的接口。客户端无法解析时，可复制对应网络的 IP。「设置 → 局域网域名（mDNS）」可改名或关闭。

底部导航为「共享、模型、MCP、设置」。供应商与其模型统一放在「模型」页；统计从模型页右上角进入，也可由最近请求和模型记录跳转。

「MCP → 添加连接」提供 Microsoft Learn、OpenAI Docs、Context7、GitHub 四项预设，也可添加自定义连接。前两项直接添加；Context7 填 API Key，GitHub 填 PAT。预设保存后自动获取工具，失败可在连接详情重试。选择工具后开启 MCP 共享。客户端使用 `http://<手机地址>:8318/mcp/<连接ID>` 和 MCP 访问密钥；它与模型 `/v1` 地址是两个入口。操作与兼容范围见 [MCP 文档](docs/mcp-roadmap.md)；手机端 GitHub PAT 配置及工具执行分工见 [在手机上使用 MCP](docs/android-mcp.md)。

「设置 → 上游代理」适用于模型请求、模型目录、Codex 授权/刷新与远程 MCP 请求。手机使用 VPN/TUN 时可保留「跟随系统」；局域网设备经手机调用的上游流量也遵循手机的这套网络配置。局域网互访仍取决于 VPN 的局域网放行设置。

「设置 → 主题」提供跟随系统、浅色、深色，以及动态取色或森林绿、海蓝、紫晶、玫瑰、琥珀五种固定配色。选择后立即应用。

备份包含供应商及密钥、模型路由、应用偏好和 MCP 配置，不含请求历史；Codex 登录状态默认不导出。导入先预览，默认保留目标手机的端口、共享密钥和上游代理，恢复不会启动共享。

## 构建

使用 Android Studio 打开仓库，或配置 JDK 17、Android SDK 37.0 和 Build Tools 36.0.0 后运行：

```sh
./gradlew --no-daemon :core:test :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

本地调试 APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。Gradle、AGP、Kotlin 和依赖版本由仓库固定，CI 使用 [SDK 安装脚本](scripts/setup-ci-android.sh)。Linux 云环境可先运行：

```sh
bash scripts/bootstrap-cloud.sh
source /workspace/toolchains/pathpilot-env.sh
```

## 构建与发布

推送 `main` 或手动运行主线工作流会生成正式签名的 ARM64 Release APK。工作流使用仓库现有的 `KEYSTORE_BASE64` 和 `KEYSTORE_PASSWORD`，校验 APK 签名、证书、包名、版本和架构，并上传 APK、`SHA256SUMS.txt` 和验证报告。PR 运行测试与 Lint。

独立的 [MCP emulator tests](.github/workflows/mcp-history-emulator.yml) 工作流可手动运行，验证设备上的 SQLite 历史存储和 MCP 页面流程，并保存测试记录与截图。

手动构建在 **Actions → Android ARM64 → Run workflow** 中执行。保持 `publish_prerelease=false` 只构建；需要发布时选择 `main` 并启用该选项。工作流先完成验证，再从同一次构建产物创建 GitHub 预发布版，标签自动使用 `v<APK版本>`，例如 `v0.0.2+a1b2c3d`。

还可在 Actions 手动运行 **Android emulator tests**，验证登录、MCP 与 mDNS 共 8 项设备用例并导出实际截图。

应用版本采用 `0.0.x+<实际提交前7位>`，每次新版本只递增第三段，例如 `0.0.3` → `0.0.4`。基础版本和 Android `versionCode` 统一维护在 [version.properties](version.properties)，产物名包含同一版本，例如 `PathPilot-0.0.4+a1b2c3d-arm64.apk`。版本规则与提交要求见 [贡献指南](CONTRIBUTING.md)。交付与验证记录见 [项目状态](docs/project-status.md) 和 [验证记录](docs/validation.md)。

## 文档

| 文档 | 内容 |
| --- | --- |
| [架构](docs/architecture.md) | 模块边界、服务生命周期、配置与数据流 |
| [模型 API](docs/api.md) | 地址、鉴权、接口、供应商兼容与代理 |
| [MCP](docs/mcp-roadmap.md) | 连接与工具共享、协议范围、后续适配 |
| [远程 MCP 预设](docs/mcp-presets.md) | 四项快捷连接、凭据要求、来源与联调记录 |
| [手机 MCP 与 GitHub](docs/android-mcp.md) | GitHub PAT 接入、客户端配置与手机/远程服务分工 |
| [官方 MCP 来源](docs/mcp-catalog-research.md) | 远程目录、认证方式与本地安装方案 |
| [贡献指南](CONTRIBUTING.md) | 开发、测试、截图、版本和提交流程 |
| [项目状态](docs/project-status.md) | 已验证基线、当前工作和待验证项 |
| [验证记录](docs/validation.md) | 构建、CI、设备测试及限制 |
| [实际运行截图](artifacts/screenshots/README.md) | 各轮模拟器截图与原始记录 |
| [开源复用评估](docs/reuse-assessment.md) | RikkaHub、Magpie 等项目的取舍 |
| [设置与 MCP 参考](docs/settings-mcp-reference.md) | CC Switch、Magpie 与 MCP 一手资料 |

项目自有内容使用 [MITNC-1.0](LICENSE)。依赖、图标与参考来源见 [第三方说明](docs/third-party.md)；协作约定见 [AGENTS.md](AGENTS.md)。

本仓库中 Ktclat 有权重新授权的原创内容，自本次变更起采用 [MITNC-1.0](LICENSE)（MIT + NO CLAUDE，排除 Anthropic 及其相关方，不是 OSI 开源许可证）。第三方内容仍适用各自原许可；已按 MIT 发布的历史版本不受影响。
