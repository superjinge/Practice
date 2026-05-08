package org.example.print.provider;

import java.util.Map;

/**
 * 打印数据提供者接口，每种打印类型各自实现。
 * <p>新增打印类型只需新建实现类并注册到 {@link PrintDataProviderRegistry}，
 * 无需修改 Controller 或 Registry 本身。</p>
 */
public interface PrintDataProvider {

    /**
     * 打印类型唯一标识，与模板 code 对应。
     * 例如："PRESCRIPTION"、"LAB_REPORT"、"TEMPERATURE_CHART"
     */
    String templateCode();

    /**
     * 根据业务参数查询并组装 FreeMarker 数据模型。
     *
     * @param params 调用方传入的业务参数（可为空 Map）
     * @return FreeMarker 模板变量 Map
     */
    Map<String, Object> buildModel(Map<String, Object> params);
}
