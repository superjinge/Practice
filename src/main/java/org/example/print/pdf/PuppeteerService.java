package org.example.print.pdf;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * 调用本地 Puppeteer Node.js 服务将 HTML 转换为 PDF 二进制流。
 *
 * <p>Puppeteer 服务地址通过 {@code print.puppeteer.url} 配置，默认 {@code http://localhost:3000}。
 * 服务需单独启动：{@code cd puppeteer-service && npm install && node server.js}</p>
 *
 * <p>核心优势：
 * <ul>
 *   <li>真实 Chromium 渲染，完整支持 CSS（含 table-header-group 表头重复）</li>
 *   <li>原生页码支持：第 N 页 / 共 M 页</li>
 *   <li>客户端零安装，PDF 直接从服务端生成并下发</li>
 * </ul></p>
 */
@Slf4j
@Service
public class PuppeteerService {

    @Value("${print.puppeteer.url:http://localhost:3000}")
    private String puppeteerUrl;

    private final RestTemplate restTemplate;

    public PuppeteerService(RestTemplateBuilder builder) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(10))
                .setReadTimeout(Duration.ofSeconds(60))   // Puppeteer 启动 + 渲染需要一定时间
                .build();

        // 默认 ByteArrayHttpMessageConverter 只支持 application/octet-stream，
        // 需额外添加 application/pdf 以正确解析响应体
        this.restTemplate.getMessageConverters().stream()
                .filter(c -> c instanceof ByteArrayHttpMessageConverter)
                .findFirst()
                .ifPresent(c -> ((ByteArrayHttpMessageConverter) c).setSupportedMediaTypes(
                        Arrays.asList(
                                MediaType.APPLICATION_OCTET_STREAM,
                                new MediaType("application", "pdf"),
                                MediaType.ALL
                        )
                ));
    }

    /**
     * 获取 Puppeteer 服务所在机器的 CUPS 打印机列表。
     *
     * @return { "printers": [...], "defaultPrinter": "..." }
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> listPrinters() {
        try {
            Map<String, Object> result = restTemplate.getForObject(
                    puppeteerUrl + "/printers", Map.class);
            return result != null ? result : new HashMap<>();
        } catch (RestClientException e) {
            log.error("[PuppeteerService] 获取打印机列表失败: {}", e.getMessage());
            throw new PuppeteerUnavailableException(
                    "Puppeteer 服务不可达，请确认已启动：cd puppeteer-service && node server.js", e);
        }
    }

    /**
     * 将渲染好的 HTML 通过 Puppeteer 转换为 PDF。
     *
     * @param html        完整的 HTML 字符串（FreeMarker 已渲染）
     * @param paperSize   纸张尺寸，如 A4 / A5 / Letter
     * @param orientation 打印方向，portrait / landscape
     * @param margin      页边距 CSS 值，如 15mm
     * @return PDF 二进制内容
     * @throws PuppeteerUnavailableException 当 Puppeteer 服务不可达时抛出
     */
    public byte[] renderPdf(String html, String paperSize, String orientation, String margin) {
        Map<String, Object> body = new HashMap<>();
        body.put("html", html);
        body.put("paperSize", paperSize);
        body.put("orientation", orientation);
        body.put("margin", margin);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        log.info("[PuppeteerService] 开始生成 PDF，paperSize={}, orientation={}", paperSize, orientation);

        try {
            byte[] pdf = restTemplate.exchange(
                    puppeteerUrl + "/render-pdf",
                    HttpMethod.POST,
                    new HttpEntity<>(body, headers),
                    byte[].class
            ).getBody();

            log.info("[PuppeteerService] PDF 生成成功，大小: {} bytes", pdf != null ? pdf.length : 0);
            return pdf;

        } catch (RestClientException e) {
            log.error("[PuppeteerService] 调用 Puppeteer 服务失败: {}", e.getMessage());
            throw new PuppeteerUnavailableException(
                    "Puppeteer 服务不可达，请确认已启动：cd puppeteer-service && node server.js", e);
        }
    }

    /**
     * 静默打印：服务端生成 PDF 后通过 {@code lp} 命令直接推送至指定打印机。
     *
     * @param html         完整 HTML 字符串
     * @param paperSize    纸张尺寸
     * @param orientation  打印方向
     * @param margin       页边距
     * @param printerName  CUPS 打印机名称，null/空 则使用系统默认打印机
     * @return { "success": true, "jobInfo": "request id is ...", "printer": "HP_..." }
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> silentPrint(String html, String paperSize, String orientation,
                                           String margin, String printerName) {
        Map<String, Object> body = new HashMap<>();
        body.put("html", html);
        body.put("paperSize", paperSize);
        body.put("orientation", orientation);
        body.put("margin", margin);
        if (printerName != null && !printerName.trim().isEmpty()) {
            body.put("printerName", printerName);
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        log.info("[PuppeteerService] 静默打印，打印机={}", printerName != null ? printerName : "默认");

        try {
            Map<String, Object> result = restTemplate.exchange(
                    puppeteerUrl + "/silent-print",
                    HttpMethod.POST,
                    new HttpEntity<>(body, headers),
                    Map.class
            ).getBody();

            log.info("[PuppeteerService] 静默打印结果: {}", result);
            return result != null ? result : new HashMap<>();

        } catch (RestClientException e) {
            log.error("[PuppeteerService] 静默打印失败: {}", e.getMessage());
            throw new PuppeteerUnavailableException(
                    "Puppeteer 服务不可达，请确认已启动：cd puppeteer-service && node server.js", e);
        }
    }
}
