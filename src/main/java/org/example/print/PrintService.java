package org.example.print;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.print.provider.PrintDataProvider;
import org.example.print.provider.PrintDataProviderRegistry;
import org.example.print.render.PrintRenderService;
import org.example.print.template.InMemoryTemplateStore;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 打印框架核心服务，统一编排取数 → 加载模板 → 渲染三步流程。
 *
 * <pre>
 * preview(templateCode, hosnum, params)
 *   ├─ Registry  → PrintDataProvider.buildModel(params)   → 数据 Map
 *   ├─ TemplateStore.getTemplate(hosnum, templateCode)     → HTML 模板字符串
 *   └─ RenderService.render(template, model)               → 最终 HTML
 * </pre>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PrintService {

    private final PrintDataProviderRegistry registry;
    private final InMemoryTemplateStore templateStore;
    private final PrintRenderService renderService;

    /**
     * 生成打印预览 HTML。
     *
     * @param templateCode 打印类型 code（如 "PRESCRIPTION"、"LAB_REPORT"）
     * @param hosnum       医院编号（无专属模板时 fallback 到 DEFAULT）
     * @param params       各打印类型自定义的业务参数
     * @return 渲染后的完整 HTML 字符串，前端写入 iframe 后调用 window.print() 即可打印
     */
    public String preview(String templateCode, String hosnum, Map<String, Object> params) {
        log.info("[PrintService] 开始渲染, templateCode: {}, hosnum: {}", templateCode, hosnum);
        PrintDataProvider provider = registry.getProvider(templateCode);
        Map<String, Object> model = provider.buildModel(params);
        String templateHtml = templateStore.getTemplate(hosnum, templateCode);
        String html = renderService.render(templateHtml, model);
        log.info("[PrintService] 渲染完成, templateCode: {}, 输出长度: {}", templateCode, html.length());
        return html;
    }
}
