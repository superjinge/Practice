# print-agent-go

本机 **系统托盘 + 127.0.0.1 HTTP** 打印代理，与仓库内 Java `POST /print/pdf` 配合：代理从后端拉取 PDF，再在本机静默送打印机（**macOS 用 `lp`，Windows 用 SumatraPDF 静默送打**）。

## 平台支持（已对齐 Win + macOS）

| 平台 | 打印能力 | 说明 |
|------|----------|------|
| macOS | ✅ | 通过系统 `lp` / CUPS 静默打印 |
| Windows | ✅ | 通过 SumatraPDF 命令行静默打印（支持内置或 `PRINT_AGENT_SUMATRA`） |

## 依赖

- Go 1.22+
- **macOS**：需开启 CGO（系统托盘与原生链路）；Xcode Command Line Tools
- **Windows**：托盘同样依赖 CGO；静默打印需 [SumatraPDF](https://www.sumatrapdfreader.org/)

## 构建

```bash
cd print-agent-go
go mod tidy
go build -o print-agent .
```

## macOS 安装包（DMG）

仓库默认只提供了 Windows 打包脚本；如果你直接分发 `.app` 或普通目录，安装界面不会显示 `Applications` 文件夹。  
可使用下面脚本生成带 `Applications` 快捷方式的标准 DMG：

```bash
./scripts/macos/package-go-agent.sh
```

可选覆盖参数（用于 CI 或发版）：

- `APP_VERSION`：覆盖 `CFBundleShortVersionString`（默认自动用 `git describe --tags --always --dirty`）
- `APP_BUILD_NUMBER`：覆盖 `CFBundleVersion`（默认自动用 `git rev-list --count HEAD`）
- `ICON_SOURCE`：覆盖图标来源（默认 `print-agent-tauri/src-tauri/icons/icon.icns`，存在则自动注入到 app）

输出产物：

- `dist/go-agent-macos/Go Print Agent.app`
- `dist/go-agent-macos/go-print-agent-macos.dmg`

## 环境变量

| 变量 | 含义 | 默认 |
|------|------|------|
| `PRINT_AGENT_PORT` | 监听端口 | `17890` |
| `PRINT_AGENT_BACKEND` | 解析相对 `url` 时的上游根地址（仅当 `fetch-and-print` 里 `url` 不是 `http(s)://` 完整 URL） | `http://127.0.0.1:8080` |
| `PRINT_AGENT_SUMATRA` | Windows 下 SumatraPDF 可执行文件路径 | 可选（未设置则自动找内置/系统 PATH） |

### `PRINT_AGENT_BACKEND` 与跨机部署

Agent 跑在**客户端机器 B** 上，只负责本地打印。若业务在**服务器 A**，页面在 B 的浏览器里打开时，`fetch-and-print` 请求体里应使用**完整 URL**（例如 `https://his.example.com/print/pdf` 或 `http://192.168.1.10:8080/print/pdf`），此时 Agent **不会**去连 `127.0.0.1:8080`，`PRINT_AGENT_BACKEND` 对该次请求无影响。  
只有当你传**相对路径**（如 `print/pdf`）时，才会用 `PRINT_AGENT_BACKEND` 拼成完整地址；那时应把环境变量配成**真实可达**的业务根地址（例如内网 IP 或域名），而不是写死本机 `127.0.0.1`，除非 Spring 确实跑在 B 上。

## 日志

- 日志目录：可执行文件同级 `logs/`
- 日志文件：`logs/go-agent.log`
- 关键日志点：启动配置、`/printers`、上游拉取、PDF 解析、Sumatra 调用结果

Windows 下 SumatraPDF 查找顺序：
1. `PRINT_AGENT_SUMATRA`
2. 程序目录 `./SumatraPDF/SumatraPDF.exe`
3. 程序目录 `./SumatraPDF.exe`
4. 系统 `PATH` 中的 `SumatraPDF.exe`

## HTTP 接口

- `GET /health` → `{ "ok": true, "service": "print-agent-go", "version": "..." }`
- `GET /ready` → 运行时与打印机枚举检查（与 Rust 端语义对齐）
- `GET /printers` → `{ "printers": [...], "defaultPrinter": "..." }`
- `POST /v1/print-pdf`  
  - JSON：`{ "pdf_base64": "...", "printer_name": "可选" }`  
  - 或 `Content-Type: application/pdf` 原始体，可选查询参数 `?printer=名称`
- `POST /v1/fetch-and-print`：向 Java 请求 PDF 再本机打印  

```json
{
  "url": "http://127.0.0.1:8080/print/pdf",
  "method": "POST",
  "headers": { "Authorization": "Bearer ..." },
  "json_body": {
    "templateCode": "LAB_REPORT",
    "hosnum": "001",
    "params": { "count": 50 },
    "paperSize": "A4",
    "orientation": "portrait",
    "margin": "15mm"
  },
  "printer_name": ""
}
```

`url` 也可写相对路径（如 `print/pdf`），会与 `PRINT_AGENT_BACKEND` 拼接。

浏览器页面在 **HTTPS** 下调用 `http://127.0.0.1` 可能被混合内容策略拦截，需同协议页面、浏览器策略或扩展放行。

## 与 HIS 集成思路

1. 页面 `fetch('http://127.0.0.1:17890/v1/fetch-and-print', { method: 'POST', body: JSON.stringify({...}) })`
2. 或由后端下发临时 PDF URL，页面改调 `/v1/print-pdf` 传 base64
