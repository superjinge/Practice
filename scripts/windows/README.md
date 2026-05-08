# Windows Packaging Scripts

用于生成可分发的 Windows 本地打印代理目录（可选内置 SumatraPDF）。

## Go 代理打包

```powershell
cd scripts/windows
powershell -ExecutionPolicy Bypass -File .\package-go-agent.ps1 `
  -SumatraExe "C:\tools\SumatraPDF.exe"
```

输出默认在 `dist\go-agent-win`，包含：

- `print-agent.exe`
- `start-go-agent.bat`
- `SumatraPDF\SumatraPDF.exe`（如果传了 `-SumatraExe`）

## Rust 代理打包（server_only）

```powershell
cd scripts/windows
powershell -ExecutionPolicy Bypass -File .\package-rust-agent.ps1 `
  -SumatraExe "C:\tools\SumatraPDF.exe"
```

输出默认在 `dist\rust-agent-win`，包含：

- `rust-agent.exe`（来自 `server_only`）
- `start-rust-agent.bat`
- `SumatraPDF\SumatraPDF.exe`（如果传了 `-SumatraExe`）

## 日志与排障

`start-go-agent.bat` / `start-rust-agent.bat` 会自动创建 `logs\` 并写入：

- `go-agent-launcher.log` / `rust-agent-launcher.log`（启动器日志）
- `go-agent-vbs.log` / `rust-agent-vbs.log`（`start-*-hidden.vbs` 执行日志）
- `go-agent-stdout.log` / `rust-agent-stdout.log`（进程标准输出/错误）
- Go 可执行文件内部日志：`go-agent.log`
- Rust 可执行文件内部日志：`rust-agent.log`

健康检查失败时，优先看 launcher 日志能否看到 `start command issued`，再看 stdout/internal 日志中的报错。

说明：`start-*-hidden.vbs` 采用“直接拉起 exe 并重定向 stdout/stderr”的方式，避免某些系统上 `vbs -> bat` 链路失效。

## Sumatra 查找顺序（代码已支持）

1. 环境变量 `PRINT_AGENT_SUMATRA`
2. 程序目录 `.\SumatraPDF\SumatraPDF.exe`
3. 程序目录 `.\SumatraPDF.exe`
4. 系统 PATH 中的 `SumatraPDF.exe`

## Inno Setup 安装包

先完成上面的打包脚本，确保有以下目录：

- `dist\go-agent-win`
- `dist\rust-agent-win`

然后用 Inno Setup 编译：

```powershell
cd scripts/windows
iscc .\installer-go.iss
iscc .\installer-rust.iss
```

输出在：

- `dist\installer\print-agent-go-setup.exe`
- `dist\installer\print-agent-rust-setup.exe`

安装器能力：

- 安装代理可执行文件
- 可选开机自启（`HKCU\Software\Microsoft\Windows\CurrentVersion\Run`）
- 可选添加防火墙入站规则（Go: `17890`，Rust: `17891`）
- 卸载时自动清理防火墙规则与开机启动项
