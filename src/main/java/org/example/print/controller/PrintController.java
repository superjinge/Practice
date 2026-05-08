package org.example.print.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.print.PrintService;
import org.example.print.pdf.PuppeteerService;
import org.example.print.pdf.PuppeteerUnavailableException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.Collections;
import java.util.Map;

/**
 * 统一打印 Controller。
 *
 * <ul>
 *   <li>{@code POST /print/preview}      — FreeMarker 渲染 HTML，供前端 iframe 预览 + {@code window.print()}</li>
 *   <li>{@code POST /print/pdf}          — Puppeteer 生成 PDF 二进制流，前端新标签页打开</li>
 *   <li>{@code POST /print/silent-print} — Puppeteer 生成 PDF 后服务端用 {@code lp} 命令推送到打印机，零弹窗</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/print")
@RequiredArgsConstructor
public class PrintController {

    private final PrintService printService;
    private final PuppeteerService puppeteerService;

    /**
     * 获取本机可用打印机列表，代理自 Puppeteer Node.js 服务的 /printers 接口。
     *
     * <p>前端直接跨域调用 3000 端口会被浏览器 CORS 策略拦截，
     * 统一通过此端点转发，前端只与 8080 通信。</p>
     *
     * @return { "printers": [...], "defaultPrinter": "..." }
     */
    @GetMapping("/printers")
    public ResponseEntity<?> printers() {
        try {
            Map<String, Object> result = puppeteerService.listPrinters();
            return ResponseEntity.ok(result);
        } catch (PuppeteerUnavailableException e) {
            log.warn("[PrintController] 获取打印机列表失败: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Collections.singletonMap("error", e.getMessage()));
        }
    }

    /**
     * 统一打印预览接口，返回渲染后的 HTML 字符串。
     */
    @PostMapping("/preview")
    public ResponseEntity<Map<String, Object>> preview(@RequestBody @Valid PrintPreviewRequest request) {
        String html = printService.preview(
                request.getTemplateCode(),
                request.getHosnum(),
                request.getParams());
        return ResponseEntity.ok(Collections.singletonMap("html", html));
    }

    /**
     * Puppeteer PDF 生成接口，返回 PDF 二进制流（浏览器新标签页打开或下载）。
     *
     * <pre>
     * POST /print/pdf
     * { "templateCode": "LAB_REPORT", "hosnum": "001", "params": {"count":50},
     *   "paperSize": "A4", "orientation": "portrait", "margin": "15mm" }
     * </pre>
     */
    @PostMapping("/pdf")
    public ResponseEntity<?> pdf(@RequestBody @Valid PrintPdfRequest request) {
        String html = printService.preview(
                request.getTemplateCode(),
                request.getHosnum(),
                request.getParams());

        try {
            byte[] pdf = puppeteerService.renderPdf(
                    html,
                    request.getPaperSize(),
                    request.getOrientation(),
                    request.getMargin());

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            // 使用标准 inline 格式，让浏览器直接预览而不是下载
            headers.add(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"print.pdf\"");
            return new ResponseEntity<>(pdf, headers, HttpStatus.OK);

        } catch (PuppeteerUnavailableException e) {
            log.warn("[PrintController] Puppeteer 服务不可用: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Collections.singletonMap("error", e.getMessage()));
        }
    }

    /**
     * 静默打印接口：服务端生成 PDF 后通过 {@code lp} 命令直接推送到指定打印机，全程零弹窗。
     *
     * <p>前端调用此接口后即可显示"打印成功"提示，无需任何浏览器打印对话框。
     * 适用于医院内网打印场景：护士站、检验科等配置好打印机名称后一键打印。</p>
     *
     * <pre>
     * POST /print/silent-print
     * { "templateCode": "LAB_REPORT", "hosnum": "001", "params": {"count":50},
     *   "paperSize": "A4", "orientation": "portrait", "margin": "15mm",
     *   "printerName": "HP_LaserJet_Ward3"  // 留空则使用系统默认打印机
     * }
     * </pre>
     *
     * @return { "success": true, "jobInfo": "request id is ...", "printer": "HP_..." }
     */
    @PostMapping("/silent-print")
    public ResponseEntity<Map<String, Object>> silentPrint(@RequestBody @Valid SilentPrintRequest request) {
        String html = printService.preview(
                request.getTemplateCode(),
                request.getHosnum(),
                request.getParams());

        try {
            Map<String, Object> result = puppeteerService.silentPrint(
                    html,
                    request.getPaperSize(),
                    request.getOrientation(),
                    request.getMargin(),
                    request.getPrinterName());
            return ResponseEntity.ok(result);

        } catch (PuppeteerUnavailableException e) {
            log.warn("[PrintController] Puppeteer 服务不可用: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Collections.singletonMap("error", e.getMessage()));
        }
    }
}
