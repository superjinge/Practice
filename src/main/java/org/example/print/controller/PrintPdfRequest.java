package org.example.print.controller;

import lombok.Data;
import lombok.NoArgsConstructor;

import javax.validation.constraints.NotBlank;
import java.util.Collections;
import java.util.Map;

/**
 * PDF 生成请求体。
 *
 * <p>在 {@link PrintPreviewRequest} 的基础上额外携带 PDF 排版参数。
 * 当前统一 HTML→PDF 接口仅接收 HTML，版面请优先在模板 CSS（如 {@code @page}）中控制；
 * 下列字段保留供前端与后续扩展使用。</p>
 */
@Data
@NoArgsConstructor
public class PrintPdfRequest {

    /** 打印类型 code，对应模板标识，如 "PRESCRIPTION"、"LAB_REPORT"。 */
    @NotBlank
    private String templateCode;

    /** 医院编号，用于多医院模板隔离；无专属模板时 fallback 到 DEFAULT。 */
    @NotBlank
    private String hosnum;

    /** 各打印类型自定义的业务参数。 */
    private Map<String, Object> params;

    /** 纸张尺寸，默认 A4。可选：A4 / A5 / B5 / Letter。 */
    private String paperSize = "A4";

    /** 打印方向，默认纵向。可选：portrait / landscape。 */
    private String orientation = "portrait";

    /** 页边距（CSS 长度值），默认 15mm。 */
    private String margin = "15mm";

    public Map<String, Object> getParams() {
        return params != null ? params : Collections.emptyMap();
    }
}
