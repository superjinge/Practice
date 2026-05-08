package org.example.print.render;

import freemarker.template.Configuration;
import freemarker.template.Template;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.Map;

/**
 * 使用 FreeMarker 将 HTML 模板字符串与数据模型渲染为最终 HTML。
 *
 * <p>模板来自 {@link org.example.print.template.InMemoryTemplateStore}（真实项目来自 DB），
 * 使用 {@link StringReader} 从字符串渲染，不依赖文件系统或 Classpath。</p>
 *
 * <p>打印布局（多页表头、纸张大小、边距）由前端在调用前注入 {@code @page} CSS 控制，
 * FreeMarker 只负责生成正确的 HTML 结构（尤其是 {@code <thead>/<tbody>} 分离）。</p>
 */
@Slf4j
@Component
public class PrintRenderService {

    private final Configuration freemarkerConfig;

    public PrintRenderService() {
        this.freemarkerConfig = new Configuration(Configuration.VERSION_2_3_32);
        this.freemarkerConfig.setDefaultEncoding("UTF-8");
    }

    /**
     * 渲染打印 HTML。
     *
     * @param templateHtml FreeMarker HTML 模板字符串
     * @param model        FreeMarker 数据模型
     * @return 渲染后的 HTML 字符串
     * @throws RuntimeException 模板语法错误或渲染失败时抛出
     */
    public String render(String templateHtml, Map<String, Object> model) {
        try {
            Template template = new Template("print", new StringReader(templateHtml), freemarkerConfig);
            StringWriter writer = new StringWriter();
            template.process(model, writer);
            return writer.toString();
        } catch (Exception e) {
            log.error("[PrintRender] 模板渲染失败, 异常：", e);
            throw new RuntimeException("模板渲染失败：" + e.getMessage(), e);
        }
    }
}
