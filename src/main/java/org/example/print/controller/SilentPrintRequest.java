package org.example.print.controller;

import lombok.Data;
import lombok.NoArgsConstructor;

import javax.validation.constraints.NotBlank;
import java.util.Collections;
import java.util.Map;

/**
 * 静默打印请求体。
 *
 * <p>与 {@link PrintPdfRequest} 相同的排版参数，额外增加 {@code printerName}。
 * 服务端会生成 PDF 并通过 {@code lp -d printerName} 直接推送到打印机队列，
 * 无需客户端操作，全程零弹窗。</p>
 */
@Data
@NoArgsConstructor
public class SilentPrintRequest {

    @NotBlank
    private String templateCode;

    @NotBlank
    private String hosnum;

    private Map<String, Object> params;

    private String paperSize   = "A4";
    private String orientation = "portrait";
    private String margin      = "15mm";

    /**
     * 打印机名称（CUPS 打印机名，如 HP_LaserJet_Ward3）。
     * 留空时使用系统默认打印机（{@code lp} 不带 {@code -d} 参数）。
     */
    private String printerName;

    public Map<String, Object> getParams() {
        return params != null ? params : Collections.emptyMap();
    }
}
