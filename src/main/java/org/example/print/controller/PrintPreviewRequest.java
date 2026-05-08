package org.example.print.controller;

import lombok.Data;
import lombok.NoArgsConstructor;

import javax.validation.constraints.NotBlank;
import java.util.Collections;
import java.util.Map;

/**
 * 打印预览请求体。
 */
@Data
@NoArgsConstructor
public class PrintPreviewRequest {

    /** 打印类型 code，对应模板标识，如 "PRESCRIPTION"、"LAB_REPORT"。 */
    @NotBlank
    private String templateCode;

    /** 医院编号，用于多医院模板隔离；无专属模板时 fallback 到 DEFAULT。 */
    @NotBlank
    private String hosnum;

    /** 各打印类型自定义的业务参数，key-value 自由结构。 */
    private Map<String, Object> params;

    public Map<String, Object> getParams() {
        return params != null ? params : Collections.emptyMap();
    }
}
