package org.example.print.template;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 模板存储（内存版）。
 *
 * <p>真实项目中模板存储于数据库（PRINT_TEMPLATE 表），并通过 Guava LoadingCache 缓存。
 * 本 Demo 将模板直接硬编码，key = hosnum + ":" + templateCode，先查医院专属，无则 fallback 到 DEFAULT。</p>
 *
 * <p>模板语法：FreeMarker HTML 模式。</p>
 *
 * <p>多页打印原理：
 * <ul>
 *   <li>FreeMarker 负责生成正确的 {@code <thead>/<tbody>} 结构</li>
 *   <li>CSS {@code thead { display: table-header-group }} 让浏览器在每一页自动重复表头</li>
 *   <li>纸张大小/方向/边距由前端动态注入 {@code @page} CSS，FreeMarker 模板不感知</li>
 * </ul>
 * </p>
 */
@Slf4j
@Component
public class InMemoryTemplateStore {

    private static final String DEFAULT_HOSNUM = "DEFAULT";

    private final Map<String, String> templates;

    public InMemoryTemplateStore() {
        this.templates = buildTemplates();
        log.info("[TemplateStore] 已加载模板: {}", templates.keySet());
    }

    /**
     * 按医院编号和模板 code 获取模板 HTML。
     * 先查医院专属，无则 fallback 到 DEFAULT。
     *
     * @param hosnum       医院编号
     * @param templateCode 打印类型 code
     * @return FreeMarker HTML 模板字符串
     * @throws IllegalStateException 模板未配置时抛出
     */
    public String getTemplate(String hosnum, String templateCode) {
        String html = templates.get(key(hosnum, templateCode));
        if (html == null && !DEFAULT_HOSNUM.equals(hosnum)) {
            log.debug("[TemplateStore] hosnum={} 无专属模板，fallback 到 DEFAULT", hosnum);
            html = templates.get(key(DEFAULT_HOSNUM, templateCode));
        }
        if (html == null) {
            throw new IllegalStateException("模板未配置：" + templateCode);
        }
        return html;
    }

    /**
     * 运行时替换模板（模拟热更新）。
     *
     * @param hosnum       医院编号
     * @param templateCode 打印类型 code
     * @param html         新的 FreeMarker HTML 模板
     */
    public void put(String hosnum, String templateCode, String html) {
        templates.put(key(hosnum, templateCode), html);
        log.info("[TemplateStore] 模板已更新: {}", key(hosnum, templateCode));
    }

    private static String key(String hosnum, String templateCode) {
        return hosnum + ":" + templateCode;
    }

    private static Map<String, String> buildTemplates() {
        Map<String, String> t = new HashMap<>();
        t.put("DEFAULT:PRESCRIPTION", PRESCRIPTION_TEMPLATE);
        t.put("DEFAULT:LAB_REPORT", LAB_REPORT_TEMPLATE);
        return t;
    }

    // -----------------------------------------------------------------------
    // 模板内容（FreeMarker HTML）
    //
    // 多页打印关键 CSS：
    //   thead { display: table-header-group }  → 每页自动重复表头
    //   tfoot { display: table-footer-group }  → 每页自动重复表尾（如有）
    //   tr { page-break-inside: avoid }        → 行不被截断跨页
    //
    // @page 规则不写在模板里，由前端预览页根据用户选择动态注入，
    // 这样同一模板可支持不同纸张/方向/边距，无需改模板。
    // -----------------------------------------------------------------------

    private static final String PRESCRIPTION_TEMPLATE = ""
        + "<!DOCTYPE html>\n"
        + "<html lang=\"zh-CN\">\n"
        + "<head>\n"
        + "  <meta charset=\"UTF-8\">\n"
        + "  <title>处方笺</title>\n"
        + "  <style>\n"
        + "    /* ── 基础样式 ── */\n"
        + "    body { font-family: 'SimSun', serif; font-size: 14px; margin: 0; color: #000; }\n"
        + "    .header { text-align: center; border-bottom: 2px solid #000; padding-bottom: 8px; margin-bottom: 10px; }\n"
        + "    .header h1 { margin: 0; font-size: 22px; }\n"
        + "    .header h2 { margin: 4px 0; font-size: 16px; }\n"
        + "    .patient-info { display: flex; gap: 30px; margin: 10px 0; }\n"
        + "    .patient-info div { flex: 1; }\n"
        + "    .label { color: #444; }\n"
        + "    .rx-symbol { font-size: 28px; font-weight: bold; margin-top: 14px; }\n"
        + "    table { width: 100%; border-collapse: collapse; margin-top: 8px; }\n"
        + "    th { background: #f0f0f0; padding: 6px 8px; border: 1px solid #999; text-align: left; font-size: 13px; }\n"
        + "    td { padding: 6px 8px; border: 1px solid #ccc; font-size: 13px; }\n"
        + "    .footer-sign { margin-top: 24px; display: flex; justify-content: space-between; }\n"
        + "    .footer-sign div { text-align: center; }\n"
        + "    .sign-line { border-top: 1px solid #000; width: 100px; margin: 6px auto 0; }\n"
        + "    /* ── 打印专用 ── */\n"
        + "    @media print {\n"
        + "      /* thead 每页自动重复 */\n"
        + "      thead { display: table-header-group; }\n"
        + "      tfoot { display: table-footer-group; }\n"
        + "      /* 行不被截断跨页 */\n"
        + "      tr { page-break-inside: avoid; }\n"
        + "      /* 隐藏浏览器自动加的页眉页脚（URL、日期等） */\n"
        + "      @page { margin: 15mm; }\n"
        + "    }\n"
        + "  </style>\n"
        + "</head>\n"
        + "<body>\n"
        + "  <div class=\"header\">\n"
        + "    <h1>${hospitalName}</h1>\n"
        + "    <h2>处 方 笺</h2>\n"
        + "    <div>处方编号：${prescriptionId!\"\"}&nbsp;&nbsp;&nbsp;日期：${prescriptionDate!\"\"}</div>\n"
        + "  </div>\n"
        + "\n"
        + "  <div class=\"patient-info\">\n"
        + "    <div><span class=\"label\">姓&nbsp;&nbsp;名：</span>${patientName!\"\"}</div>\n"
        + "    <div><span class=\"label\">性&nbsp;&nbsp;别：</span>${gender!\"\"}</div>\n"
        + "    <div><span class=\"label\">年&nbsp;&nbsp;龄：</span>${age!\"\"}岁</div>\n"
        + "    <div><span class=\"label\">科&nbsp;&nbsp;室：</span>${department!\"\"}</div>\n"
        + "  </div>\n"
        + "  <div><span class=\"label\">临床诊断：</span>${diagnosis!\"\"}</div>\n"
        + "\n"
        + "  <div class=\"rx-symbol\">Rp.</div>\n"
        + "  <table>\n"
        + "    <thead>\n"
        + "      <tr><th>药品名称</th><th>规格</th><th>数量</th><th>用法用量</th></tr>\n"
        + "    </thead>\n"
        + "    <tbody>\n"
        + "      <#list drugs as drug>\n"
        + "      <tr>\n"
        + "        <td>${drug.name!\"\"}</td>\n"
        + "        <td>${drug.spec!\"\"}</td>\n"
        + "        <td>${drug.quantity!\"\"}</td>\n"
        + "        <td>${drug.usage!\"\"}</td>\n"
        + "      </tr>\n"
        + "      </#list>\n"
        + "    </tbody>\n"
        + "  </table>\n"
        + "\n"
        + "  <div class=\"footer-sign\">\n"
        + "    <div>医生签名<div class=\"sign-line\"></div></div>\n"
        + "    <div>审核药师<div class=\"sign-line\"></div></div>\n"
        + "    <div>调配药师<div class=\"sign-line\"></div></div>\n"
        + "    <div>发药药师<div class=\"sign-line\"></div></div>\n"
        + "  </div>\n"
        + "</body>\n"
        + "</html>";

    private static final String LAB_REPORT_TEMPLATE = ""
        + "<!DOCTYPE html>\n"
        + "<html lang=\"zh-CN\">\n"
        + "<head>\n"
        + "  <meta charset=\"UTF-8\">\n"
        + "  <title>检验报告</title>\n"
        + "  <style>\n"
        + "    body   { font-family: 'SimSun', serif; font-size: 13px; margin: 0; color: #000; }\n"
        + "    .label { color: #444; }\n"
        + "    /* 整张表全宽，固定布局保证列宽一致 */\n"
        + "    table  { width: 100%; border-collapse: collapse; table-layout: fixed; }\n"
        + "    /* 列宽分配 */\n"
        + "    col.c1 { width: 34%; }\n"
        + "    col.c2 { width: 14%; }\n"
        + "    col.c3 { width: 12%; }\n"
        + "    col.c4 { width: 22%; }\n"
        + "    col.c5 { width: 18%; }\n"
        + "    /* 页眉区（患者信息）：不加边框/内边距，让内部 div 自己控制样式 */\n"
        + "    .hdr-cell { padding: 0; border: none !important; }\n"
        + "    .page-hdr {\n"
        + "      padding-bottom: 6px;\n"
        + "      border-bottom: 2px solid #000;\n"
        + "      margin-bottom: 0;\n"
        + "    }\n"
        + "    .page-hdr .title    { text-align: center; margin-bottom: 4px; }\n"
        + "    .page-hdr .title h1 { margin: 0; font-size: 20px; }\n"
        + "    .page-hdr .title .sub { font-size: 15px; }\n"
        + "    .patient-grid {\n"
        + "      display: grid; grid-template-columns: repeat(3, 1fr);\n"
        + "      gap: 3px 20px; margin: 5px 0; font-size: 13px;\n"
        + "    }\n"
        + "    .project-name { font-size: 13px; margin: 2px 0 5px; }\n"
        + "    /* 列标题行 */\n"
        + "    .col-hdr-row { background: #daeef3; }\n"
        + "    th { padding: 6px 8px; border: 1px solid #7fbfcc; text-align: left; font-size: 13px; }\n"
        + "    td { padding: 5px 8px; border: 1px solid #b0c4ca; font-size: 13px; word-break: break-all; }\n"
        + "    .abnormal { color: #c0392b; font-weight: bold; }\n"
        + "    /* 签名页脚（仅最后一页）*/\n"
        + "    .last-footer { margin-top: 14px; display: flex; justify-content: space-between; font-size: 12px; }\n"
        + "    /* 固定页脚（每页底部）：不与表头冲突 */\n"
        + "    .print-footer {\n"
        + "      display: none;\n"
        + "      position: fixed; bottom: 0; left: 0; right: 0;\n"
        + "      padding: 3px 0 0; border-top: 1px solid #aaa;\n"
        + "      font-size: 10px; color: #666; background: #fff;\n"
        + "      justify-content: space-between; align-items: center;\n"
        + "    }\n"
        + "    /* ── 打印规则 ── */\n"
        + "    @media print {\n"
        + "      /* 核心：thead 整块（患者信息 + 列标题）每页自动重复 */\n"
        + "      thead { display: table-header-group; }\n"
        + "      tfoot { display: table-footer-group; }\n"
        + "      tr    { page-break-inside: avoid; }\n"
        + "      .print-footer { display: flex; }\n"
        + "      body  { padding-bottom: 12mm; }\n"
        + "      @page { margin: 10mm; }\n"
        + "    }\n"
        + "  </style>\n"
        + "</head>\n"
        + "<body>\n"
        + "\n"
        + "<table>\n"
        + "  <colgroup>\n"
        + "    <col class=\"c1\"><col class=\"c2\"><col class=\"c3\"><col class=\"c4\"><col class=\"c5\">\n"
        + "  </colgroup>\n"
        + "\n"
        + "  <!-- ① thead：患者信息 + 列标题，打印时每页顶部自动重复 -->\n"
        + "  <thead>\n"
        + "    <!-- 患者信息行：colspan 占满所有列 -->\n"
        + "    <tr>\n"
        + "      <td colspan=\"5\" class=\"hdr-cell\">\n"
        + "        <div class=\"page-hdr\">\n"
        + "          <div class=\"title\">\n"
        + "            <h1>${hospitalName}</h1>\n"
        + "            <div class=\"sub\">检 验 报 告 单</div>\n"
        + "          </div>\n"
        + "          <div class=\"patient-grid\">\n"
        + "            <div><span class=\"label\">姓名：</span>${patientName!\"\"}</div>\n"
        + "            <div><span class=\"label\">性别：</span>${gender!\"\"}</div>\n"
        + "            <div><span class=\"label\">年龄：</span>${age!\"\"}岁</div>\n"
        + "            <div><span class=\"label\">科室：</span>${department!\"\"}</div>\n"
        + "            <div><span class=\"label\">申请号：</span>${requestNo!\"\"}</div>\n"
        + "            <div><span class=\"label\">采样时间：</span>${sampleTime!\"\"}</div>\n"
        + "          </div>\n"
        + "          <div class=\"project-name\"><span class=\"label\">检验项目：</span>${projectName!\"\"}</div>\n"
        + "        </div>\n"
        + "      </td>\n"
        + "    </tr>\n"
        + "    <!-- 列标题行 -->\n"
        + "    <tr class=\"col-hdr-row\">\n"
        + "      <th>检测项目</th><th>结果</th><th>单位</th><th>参考范围</th><th>提示</th>\n"
        + "    </tr>\n"
        + "  </thead>\n"
        + "\n"
        + "  <!-- ② tbody：检验数据，自动分页 -->\n"
        + "  <tbody>\n"
        + "    <#list items as item>\n"
        + "    <tr>\n"
        + "      <td>${item.name!\"\"}</td>\n"
        + "      <td<#if item.abnormal??&&item.abnormal> class=\"abnormal\"</#if>>${item.value!\"\"}</td>\n"
        + "      <td>${item.unit!\"\"}</td>\n"
        + "      <td>${item.reference!\"\"}</td>\n"
        + "      <td<#if item.abnormal??&&item.abnormal> class=\"abnormal\"</#if>><#if item.abnormal??&&item.abnormal>↑异常<#else>正常</#if></td>\n"
        + "    </tr>\n"
        + "    </#list>\n"
        + "  </tbody>\n"
        + "\n"
        + "  <!-- ③ tfoot（可选）：每页底部重复，这里留空，用 print-footer 代替 -->\n"
        + "  <tfoot></tfoot>\n"
        + "\n"
        + "</table>\n"
        + "\n"
        + "<!-- ④ 签名页脚：只出现在最后一页 -->\n"
        + "<div class=\"last-footer\">\n"
        + "  <span><span class=\"label\">报告时间：</span>${reportTime!\"\"}</span>\n"
        + "  <span><span class=\"label\">检验医师：</span>${labDoctor!\"\"}</span>\n"
        + "  <span><span class=\"label\">审核医师：</span>${reviewDoctor!\"\"}</span>\n"
        + "</div>\n"
        + "\n"
        + "<!-- ⑤ 固定页脚：每页底部都出现（position:fixed 不与 thead 冲突）-->\n"
        + "<div class=\"print-footer\">\n"
        + "  <span>${hospitalName} · 检验报告</span>\n"
        + "  <span style=\"color:#ccc;\">── 系统自动生成，请核对患者信息 ──</span>\n"
        + "  <span>申请号：${requestNo!\"\"}</span>\n"
        + "</div>\n"
        + "\n"
        + "</body>\n"
        + "</html>";
}
