# print-agent-tauri

**Tauri 2** 版本机打印代理：系统托盘 + 内嵌 **Axum** HTTP（默认 `127.0.0.1:17890`），HTTP 路由与 `print-agent-go` 对齐，便于 HIS 只对接一种本地协议。

## 平台支持（已对齐 Win + macOS）

| 平台 | 打印能力 | 说明 |
|------|----------|------|
| macOS | ✅ | 通过系统 `lp` / CUPS 静默打印 |
| Windows | ✅ | 通过 SumatraPDF 命令行静默打印（支持内置或 `PRINT_AGENT_SUMATRA`） |

## 前置条件

- Node.js + npm
- [Rust stable](https://rustup.rs/)（含 `cargo`）
- 平台依赖见 [Tauri 前置要求](https://v2.tauri.app/start/prerequisites/)

## 开发与构建

```bash
cd print-agent-tauri
npm install
npm run tauri dev
```

发布构建：

```bash
npm run tauri build
```

## 环境变量

与 Go 版相同：

| 变量 | 默认 |
|------|------|
| `PRINT_AGENT_PORT` | `17890` |
| `PRINT_AGENT_BACKEND` | `http://127.0.0.1:8080` |
| `PRINT_AGENT_SUMATRA` | （可选）Windows 下 SumatraPDF 路径；未设置时自动找内置/系统 PATH |

## 日志

- 日志目录：可执行文件同级 `logs/`
- 日志文件：`logs/rust-agent.log`
- 关键日志点：HTTP 启动、`/printers` PowerShell 查询、上游响应判定、Sumatra 调用结果

## 托盘菜单（当前实现）

- `状态：运行中`：展示 Agent 监听地址（`127.0.0.1:PORT`）
- `打印机管理`：打开系统打印机管理面板
- `查看日志`：在系统文件管理器中定位日志文件
- `测试打印`：生成一页测试 PDF 并走本地默认打印机
- `重启服务`：拉起新进程后退出当前进程
- `退出`：关闭 Agent

Windows 下 SumatraPDF 查找顺序：
1. `PRINT_AGENT_SUMATRA`
2. 程序目录 `./SumatraPDF/SumatraPDF.exe`
3. 程序目录 `./SumatraPDF.exe`
4. 系统 `PATH` 中的 `SumatraPDF.exe`

## HTTP 接口

- `GET /health`
- `GET /ready`（运行时依赖与打印机枚举检查）
- `GET /printers`
- `POST /v1/print-pdf`（JSON 或 `application/pdf` 原始体，`?printer=` 可选）
- `POST /v1/fetch-and-print`（请求 Java `POST /print/pdf` 等返回 PDF 的接口，再在本机送打）

错误返回包含：

```json
{ "error": "...", "errorCode": 500 }
```

## Browser SDK（初版）

- 文件：`sdk/print-agent-browser.js`
- 说明：`sdk/README.md`
- 提供统一能力：`detect / health / ready / printers / printPdf / fetchAndPrint`

## 图标

已放入最小占位 `src-tauri/icons/icon.png`。正式发布前建议执行：

```bash
npm run tauri icon path/to/your-1024.png
```

以生成各平台所需尺寸。

## 与 Go 版如何选

- 追求 **最小依赖、单二进制、无 WebView**：用 `print-agent-go`。
- 需要 **自带简单配置页 / 与桌面壳深度集成**：用本 Tauri 工程（托盘菜单可打开隐藏主窗口）。
