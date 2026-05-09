package org.example.print.pdf;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.time.Duration;

/**
 * 调用统一 EMR 服务将 HTML 转为 PDF；打印机枚举与静默打印在本机通过 CUPS {@code lpstat}/{@code lp} 完成。
 *
 * <p>PDF 接口地址：{@code print.emr-print.html-to-pdf-url}，对应 HTTP
 * {@code POST .../emr-print/htmlToPdf}，请求体 {@code {"html":"..."}}。</p>
 *
 * <p>{@code paperSize} / {@code orientation} / {@code margin} 由统一服务端决定是否支持；若不支持，请在模板 CSS 中使用
 * {@code @page} 等声明版面。</p>
 */
@Slf4j
@Service
public class EmrPrintService {

    private static final Pattern PRINTER_LINE = Pattern.compile("^printer\\s+(\\S+)\\s+");

    @Value("${print.emr-print.html-to-pdf-url:http://172.16.8.31:49090/emr-print/htmlToPdf}")
    private String htmlToPdfUrl;

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public EmrPrintService(RestTemplateBuilder builder) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(10))
                .setReadTimeout(Duration.ofSeconds(120))
                .build();

        for (int i = 0; i < this.restTemplate.getMessageConverters().size(); i++) {
            if (this.restTemplate.getMessageConverters().get(i) instanceof ByteArrayHttpMessageConverter) {
                ByteArrayHttpMessageConverter c =
                        (ByteArrayHttpMessageConverter) this.restTemplate.getMessageConverters().get(i);
                c.setSupportedMediaTypes(Arrays.asList(
                        MediaType.APPLICATION_OCTET_STREAM,
                        new MediaType("application", "pdf"),
                        MediaType.APPLICATION_JSON,
                        MediaType.ALL
                ));
                break;
            }
        }
    }

    /**
     * 本机 CUPS 打印机列表（{@code lpstat -p} / {@code lpstat -d}）。
     */
    public Map<String, Object> listPrinters() {
        try {
            Process lpList = new ProcessBuilder("lpstat", "-p").redirectErrorStream(true).start();
            String listOut = streamToString(lpList.getInputStream());
            int listCode = lpList.waitFor();
            if (listCode != 0 && listOut.trim().isEmpty()) {
                throw new IOException("lpstat -p 退出码 " + listCode);
            }
            List<String> names = new ArrayList<String>();
            for (String line : listOut.split("\r?\n")) {
                Matcher m = PRINTER_LINE.matcher(line);
                if (m.find()) {
                    names.add(m.group(1));
                }
            }
            String defaultPrinter = null;
            try {
                Process lpDef = new ProcessBuilder("lpstat", "-d").redirectErrorStream(true).start();
                String defOut = streamToString(lpDef.getInputStream());
                lpDef.waitFor();
                for (String line : defOut.split("\r?\n")) {
                    int idx = line.indexOf("system default destination:");
                    if (idx >= 0) {
                        defaultPrinter = line.substring(idx + "system default destination:".length()).trim();
                        break;
                    }
                }
            } catch (Exception ex) {
                log.debug("[EmrPrintService] lpstat -d 解析默认打印机失败: {}", ex.getMessage());
            }
            Map<String, Object> result = new HashMap<String, Object>();
            result.put("printers", names);
            result.put("defaultPrinter", defaultPrinter);
            return result;
        } catch (IOException e) {
            log.error("[EmrPrintService] 获取打印机列表失败: {}", e.getMessage());
            throw new EmrPrintUnavailableException(
                    "无法列出打印机（需本机已安装 CUPS 且可用 lpstat）: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmrPrintUnavailableException("获取打印机列表被中断", e);
        }
    }

    /**
     * 将 HTML POST 到统一服务得到 PDF。响应可为原始 PDF 字节，或 JSON 内含 Base64（常见字段名 data/pdf/file）。
     */
    public byte[] renderPdf(String html, String paperSize, String orientation, String margin) {
        Map<String, Object> body = Collections.singletonMap("html", (Object) html);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        log.info("[EmrPrintService] 请求 HTML→PDF，paperSize={}, orientation={}, url={}",
                paperSize, orientation, htmlToPdfUrl);

        try {
            byte[] raw = restTemplate.exchange(
                    htmlToPdfUrl,
                    HttpMethod.POST,
                    new HttpEntity<Object>(body, headers),
                    byte[].class
            ).getBody();

            byte[] pdf = decodePdfPayload(raw);
            log.info("[EmrPrintService] PDF 生成成功，大小: {} bytes", pdf != null ? pdf.length : 0);
            return pdf;

        } catch (RestClientException e) {
            log.error("[EmrPrintService] 调用统一 HTML→PDF 服务失败: {}", e.getMessage());
            throw new EmrPrintUnavailableException(
                    "统一 HTML→PDF 服务不可达或返回异常，请检查地址与网络: " + htmlToPdfUrl, e);
        } catch (IOException e) {
            throw new EmrPrintUnavailableException("解析 PDF 响应失败", e);
        }
    }

    private byte[] decodePdfPayload(byte[] raw) throws IOException {
        if (raw == null || raw.length == 0) {
            throw new IOException("响应体为空");
        }
        if (raw.length >= 4 && raw[0] == '%' && raw[1] == 'P' && raw[2] == 'D' && raw[3] == 'F') {
            return raw;
        }
        if (raw[0] != '{') {
            return raw;
        }
        JsonNode root = objectMapper.readTree(raw);
        for (String key : Arrays.asList("data", "pdf", "file", "content", "result", "bytes")) {
            if (!root.has(key)) {
                continue;
            }
            JsonNode n = root.get(key);
            if (n.isTextual()) {
                return Base64.getDecoder().decode(n.asText());
            }
            if (n.isBinary()) {
                return n.binaryValue();
            }
        }
        throw new IOException("JSON 响应中未找到 PDF 二进制或 Base64 字段（已尝试 data/pdf/file/content）");
    }

    /**
     * 先调统一服务生成 PDF，再在本机用 {@code lp} 投递到指定打印机。
     */
    public Map<String, Object> silentPrint(String html, String paperSize, String orientation,
                                           String margin, String printerName) {
        byte[] pdf = renderPdf(html, paperSize, orientation, margin);
        Path tmp = null;
        try {
            tmp = Files.createTempFile("emr-silent-", ".pdf");
            Files.write(tmp, pdf);

            List<String> cmd = new ArrayList<String>();
            cmd.add("lp");
            if (printerName != null && !printerName.trim().isEmpty()) {
                cmd.add("-d");
                cmd.add(printerName.trim());
            }
            cmd.add(tmp.toAbsolutePath().toString());

            log.info("[EmrPrintService] 静默打印，打印机={}", printerName != null ? printerName : "默认");

            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            String out = streamToString(p.getInputStream());
            int code = p.waitFor();
            if (code != 0) {
                throw new IOException("lp 退出码 " + code + ": " + out.trim());
            }

            Map<String, Object> result = new HashMap<String, Object>();
            result.put("success", Boolean.TRUE);
            result.put("jobInfo", out.trim());
            result.put("printer", printerName != null && !printerName.trim().isEmpty()
                    ? printerName.trim()
                    : resolveDefaultPrinter());
            return result;

        } catch (IOException e) {
            log.error("[EmrPrintService] 静默打印失败: {}", e.getMessage());
            throw new EmrPrintUnavailableException("静默打印失败: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmrPrintUnavailableException("静默打印被中断", e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    log.warn("[EmrPrintService] 临时 PDF 删除失败: {}", tmp);
                }
            }
        }
    }

    private String resolveDefaultPrinter() {
        try {
            Process lpDef = new ProcessBuilder("lpstat", "-d").redirectErrorStream(true).start();
            String defOut = streamToString(lpDef.getInputStream());
            lpDef.waitFor();
            for (String line : defOut.split("\r?\n")) {
                int idx = line.indexOf("system default destination:");
                if (idx >= 0) {
                    return line.substring(idx + "system default destination:".length()).trim();
                }
            }
        } catch (Exception ignored) {
            // ignore
        }
        return "";
    }

    private static String streamToString(InputStream in) throws IOException {
        return new String(streamToBytes(in), StandardCharsets.UTF_8);
    }

    private static byte[] streamToBytes(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = in.read(chunk)) != -1) {
            buf.write(chunk, 0, n);
        }
        return buf.toByteArray();
    }
}
