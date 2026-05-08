package org.example.print.demo;

import org.example.print.provider.PrintDataProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 处方单打印数据提供者（Demo 版，支持生成多条药品数据演示多页效果）。
 *
 * <p>支持 params 参数：
 * <ul>
 *   <li>{@code prescriptionId} - 处方号</li>
 *   <li>{@code count} - 生成多少条药品（默认 30，足够跨多页）</li>
 * </ul>
 * </p>
 */
@Component
public class PrescriptionPrintDataProvider implements PrintDataProvider {

    @Override
    public String templateCode() {
        return "PRESCRIPTION";
    }

    @Override
    public Map<String, Object> buildModel(Map<String, Object> params) {
        String prescriptionId = (String) params.getOrDefault("prescriptionId", "RX-2026-04240001");
        int count = params.containsKey("count")
                ? Integer.parseInt(String.valueOf(params.get("count")))
                : 30;

        Map<String, Object> model = new HashMap<>();
        model.put("hospitalName",     "示例人民医院");
        model.put("prescriptionId",   prescriptionId);
        model.put("prescriptionDate", "2026-04-24");
        model.put("patientName",      "张三");
        model.put("gender",           "男");
        model.put("age",              "45");
        model.put("department",       "内科");
        model.put("diagnosis",        "2型糖尿病合并高血压、高脂血症、慢性肾功能不全");
        model.put("drugs",            buildDrugs(count));
        return model;
    }

    private List<Map<String, Object>> buildDrugs(int count) {
        List<Map<String, Object>> source = new ArrayList<>();
        source.add(drug("二甲双胍片",          "0.5g×60片",  "3盒", "口服，0.5g/次，3次/日，餐中服"));
        source.add(drug("格列美脲片",          "2mg×30片",   "1盒", "口服，2mg/次，早餐前服"));
        source.add(drug("阿卡波糖片",          "50mg×30片",  "2盒", "口服，50mg/次，3次/日，餐前即服"));
        source.add(drug("苯磺酸氨氯地平片",    "5mg×7片",    "4盒", "口服，5mg/次，1次/日"));
        source.add(drug("厄贝沙坦片",          "150mg×7片",  "4盒", "口服，150mg/次，1次/日"));
        source.add(drug("非洛地平缓释片",      "5mg×10片",   "2盒", "口服，5mg/次，1次/日，整片吞服"));
        source.add(drug("阿托伐他汀钙片",      "20mg×7片",   "4盒", "口服，20mg/次，每晚睡前服"));
        source.add(drug("非诺贝特胶囊",        "200mg×30粒", "1盒", "口服，200mg/次，1次/日，餐后服"));
        source.add(drug("阿司匹林肠溶片",      "100mg×30片", "2盒", "口服，100mg/次，1次/日，餐后服"));
        source.add(drug("氯吡格雷片",          "75mg×7片",   "4盒", "口服，75mg/次，1次/日"));
        source.add(drug("硝酸异山梨酯缓释片",  "20mg×30片",  "1盒", "口服，20mg/次，2次/日"));
        source.add(drug("螺内酯片",            "20mg×100片", "1盒", "口服，20mg/次，2次/日"));
        source.add(drug("氢氯噻嗪片",          "25mg×100片", "1盒", "口服，25mg/次，1次/日，早晨服"));
        source.add(drug("碳酸氢钠片",          "0.5g×100片", "1盒", "口服，1g/次，3次/日，餐前1h服"));
        source.add(drug("复方α-酮酸片",        "0.63g×100片","2盒", "口服，4片/次，3次/日，随餐服"));
        source.add(drug("骨化三醇软胶囊",      "0.25μg×10粒","3盒", "口服，0.25μg/次，1次/日"));
        source.add(drug("碳酸钙D3咀嚼片",      "0.6g×30片",  "2盒", "口服，1片/次，2次/日，餐后嚼服"));
        source.add(drug("叶酸片",              "5mg×100片",  "1盒", "口服，5mg/次，1次/日"));
        source.add(drug("维生素B12片",         "25μg×100片", "1盒", "口服，25μg/次，1次/日"));
        source.add(drug("铁剂（多糖铁复合物）","150mg×10粒", "3盒", "口服，150mg/次，1次/日，饭后服"));
        source.add(drug("促红细胞生成素注射液","3000IU/支",   "6支", "皮下注射，3000IU/次，3次/周"));
        source.add(drug("低分子肝素钙注射液",  "5000IU/支",  "10支","皮下注射，5000IU/次，1次/日"));
        source.add(drug("胰岛素（甘精）注射液","300U/3mL",   "2支", "皮下注射，16U/次，睡前，遵医嘱调整"));
        source.add(drug("胰岛素（门冬）注射液","300U/3mL",   "3支", "皮下注射，三餐前12U，遵医嘱调整"));
        source.add(drug("奥美拉唑肠溶胶囊",    "20mg×14粒",  "2盒", "口服，20mg/次，2次/日，餐前服"));
        source.add(drug("多潘立酮片",          "10mg×30片",  "1盒", "口服，10mg/次，3次/日，餐前30min"));
        source.add(drug("蒙脱石散",            "3g×10袋",    "3盒", "口服，3g/次，3次/日，稀释后服"));
        source.add(drug("乳果糖口服液",        "15mL×6袋",   "3盒", "口服，15mL/次，2次/日，餐后服"));
        source.add(drug("复合维生素B片",       "×100片",     "1盒", "口服，2片/次，3次/日"));
        source.add(drug("维生素C片",           "100mg×100片","1盒", "口服，100mg/次，3次/日"));
        source.add(drug("辅酶Q10胶囊",        "10mg×30粒",  "2盒", "口服，10mg/次，3次/日，餐后服"));
        source.add(drug("硫酸镁注射液",        "2.5g/10mL",  "5支", "静脉滴注，遵医嘱配液滴速"));
        source.add(drug("葡萄糖酸钙注射液",    "1g/10mL",    "10支","静脉注射，10mL/次缓慢推注，遵医嘱"));

        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            result.add(source.get(i % source.size()));
        }
        return result;
    }

    private Map<String, Object> drug(String name, String spec, String quantity, String usage) {
        Map<String, Object> m = new HashMap<>();
        m.put("name",     name);
        m.put("spec",     spec);
        m.put("quantity", quantity);
        m.put("usage",    usage);
        return m;
    }
}
