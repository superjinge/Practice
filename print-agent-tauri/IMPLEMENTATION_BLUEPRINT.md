# Print Agent 实施蓝图（Go + Rust/Tauri）

本文档用于承接当前阶段的统一目标，覆盖本地 API、SDK、安装、自启、健康检查、自动更新和医院现场运维。

## 1) localhost API 规范

- 基础地址：`http://127.0.0.1:{port}`（默认 `17890`，可由 `PRINT_AGENT_PORT` 覆盖）
- 健康检查：`GET /health` → `{ "ok": true }`
- 打印机列表：`GET /printers` → `{ "printers": ["..."], "defaultPrinter": "..." }`
- 直接打印：`POST /v1/print-pdf`
  - `Content-Type: application/pdf` + 二进制 PDF
  - 或 JSON：`{ "pdf_base64": "...", "printer_name": "可选" }`
- 拉取并打印：`POST /v1/fetch-and-print`
  - 入参建议：`url`、`method`、`headers`、`json_body`、`printer_name`
  - 统一错误结构：`{ "error": "..." }`

## 2) Print SDK 设计

- 目标：让 HIS/浏览器端只关心一套接口，不关心 Go/Rust 实现差异
- 形态：
  - JS SDK（浏览器端）：封装 `health / printers / printPdf / fetchAndPrint`
  - Java SDK（后端可选）：封装与 Agent 的重试、超时和错误分类
- SDK 默认策略：
  - 超时：10s（`health/printers`）、120s（打印）
  - 重试：仅 `health/printers` 可重试，打印请求默认不自动重试
  - 错误码映射：网络不可达、参数错误、上游失败、打印失败分层返回

## 3) Agent 自动安装方案

- Windows：
  - 首选 Inno Setup（已具备脚本骨架）
  - 安装内容：Agent exe + 启动脚本 + 可选 SumatraPDF
  - 安装后动作：可选创建开机自启、可选添加防火墙规则
- macOS：
  - `pkg` 或 `dmg`，安装到 `/Applications` 或固定目录
  - 首次运行引导授权（如打印权限、网络权限）
- 验收标准：
  - 安装后 30 秒内 `GET /health` 可达
  - 卸载后自启项、快捷方式、临时文件可清理

## 4) Windows/mac 开机启动

- Windows：`HKCU\Software\Microsoft\Windows\CurrentVersion\Run`
- macOS：`LaunchAgents`（当前用户）优先于全局 `LaunchDaemons`
- 自启约束：
  - 仅单实例运行（启动前清理旧进程或加互斥锁）
  - 启动失败写入 launcher 日志
  - 提供“禁用自启”可视化入口（安装器或托盘设置）

## 5) 浏览器检测 Agent 最佳实践

- 页面加载后先探活：`GET /health`
- 建议探测窗口：2~5 秒，失败给出“下载/启动 Agent”引导
- HTTPS 页面调用 HTTP localhost 可能被混合内容策略拦截：
  - 建议同协议部署、企业策略放行、或桌面壳内调用
- 浏览器端不要死循环重试打印，避免重复出纸

## 6) Tauri/Go health check 示例

- Tauri（Rust）：
  - 启动时日志打点：端口、后端地址、bind 成功/失败
  - 托盘“状态：运行中”展示端口信息
- Go：
  - 同步保留 `GET /health` 语义，便于统一探测
- 建议新增（下一步）：
  - `GET /ready`：检查打印机枚举可用性 + 依赖可执行文件可用性

## 7) 自动更新设计

- 版本源：内部 HTTPS 更新清单（含渠道 `stable/beta`）
- 更新包：
  - Windows：安装包增量/全量
  - macOS：签名包，保持可追溯
- 策略：
  - 默认静默下载、用户空闲时安装
  - 打印任务进行中禁止重启升级
  - 回滚：安装后 health 连续失败触发回退

## 8) PrintJob 数据结构（建议统一）

```json
{
  "job_id": "uuid",
  "source": "his-web",
  "patient_id": "optional",
  "printer_name": "optional",
  "paper_size": "A4",
  "orientation": "portrait",
  "copies": 1,
  "requested_at": "2026-05-08T10:00:00+08:00",
  "trace_id": "optional",
  "payload": {
    "type": "pdf_base64|fetch",
    "url": "optional",
    "pdf_base64": "optional"
  }
}
```

- 最低要求：`job_id`、`payload`、`requested_at`
- 建议日志字段：`job_id`、`trace_id`、`printer_name`、`result`

## 9) 最小可行安装包结构

- Windows：
  - `rust-agent.exe` 或 `print-agent.exe`
  - `start-*.bat` + `start-*-hidden.vbs`
  - `SumatraPDF/`（可选）
  - `logs/`（运行时创建）
- macOS：
  - `PrintAgent.app`
  - `Contents/MacOS/` 主程序
  - `Contents/Resources/` 默认配置与图标

## 10) 医院现场运维最佳实践

- 网络：
  - 固定放行 `127.0.0.1:{port}`
  - 若含后端访问，明确白名单与代理策略
- 监控：
  - 每 60 秒本地 health 探测
  - 关键错误（打印失败、上游超时）计数并告警
- 排障 SOP：
  1. 看 launcher 日志是否拉起
  2. 看 agent 内部日志是否 bind 成功
  3. 手动调用 `/health`、`/printers`
  4. 做一次“测试打印”验证链路
- 变更管理：
  - 先灰度一个科室，再全院放量
  - 每次升级保留回退包
