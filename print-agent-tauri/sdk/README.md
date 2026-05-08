# Print Agent Browser SDK（初版）

零依赖浏览器端 SDK，用于统一调用本地 `localhost` Agent。

## 引入

```html
<script src="./print-agent-browser.js"></script>
```

引入后可直接使用全局 `PrintAgentClient`。

## 快速开始

```html
<script>
  async function run() {
    const detected = await PrintAgentClient.detect({ ports: [17890, 17891] });
    if (!detected.ok) {
      console.error('Agent 未就绪：', detected.error);
      return;
    }

    const client = new PrintAgentClient({ baseUrl: detected.baseUrl });
    const health = await client.health();
    const printers = await client.listPrinters();
    console.log(health, printers);
  }
  run();
</script>
```

## API

- `new PrintAgentClient({ baseUrl, timeoutMs })`
- `client.health()` → `GET /health`
- `client.ready()` → `GET /ready`
- `client.listPrinters()` → `GET /printers`
- `client.printPdfBase64(pdfBase64, printerName?)` → `POST /v1/print-pdf`
- `client.printPdfBytes(arrayBuffer, printerName?)` → `POST /v1/print-pdf`
- `client.fetchAndPrint(payload)` → `POST /v1/fetch-and-print`
- `PrintAgentClient.detect({ ports, timeoutMs })`

## 错误建议

- 网络不可达：通常是 Agent 未启动、端口不对、或浏览器策略拦截。
- `ready` 失败：通常是本机打印运行时未就绪（如 Windows 缺 Sumatra / macOS 缺 CUPS）。
- 打印接口建议由业务侧做“用户确认后再重试”，避免重复出纸。
