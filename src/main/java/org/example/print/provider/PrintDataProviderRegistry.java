package org.example.print.provider;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 打印 Provider 注册表。
 *
 * <p>Spring 启动时自动将所有 {@link PrintDataProvider} Bean 注入，
 * 无需手动注册；新增打印类型只需新建实现类并加 {@code @Component}。</p>
 */
@Slf4j
@Component
public class PrintDataProviderRegistry {

    private final Map<String, PrintDataProvider> providerMap;

    public PrintDataProviderRegistry(List<PrintDataProvider> providers) {
        this.providerMap = providers.stream()
                .collect(Collectors.toMap(PrintDataProvider::templateCode, p -> p));
        log.info("[PrintRegistry] 已注册打印类型: {}", providerMap.keySet());
    }

    /**
     * 按 templateCode 获取对应 Provider。
     *
     * @param templateCode 打印类型唯一标识
     * @return 对应的 {@link PrintDataProvider}
     * @throws IllegalArgumentException 未找到对应 Provider 时抛出
     */
    public PrintDataProvider getProvider(String templateCode) {
        PrintDataProvider provider = providerMap.get(templateCode);
        if (provider == null) {
            throw new IllegalArgumentException("未知打印类型：" + templateCode);
        }
        return provider;
    }
}
