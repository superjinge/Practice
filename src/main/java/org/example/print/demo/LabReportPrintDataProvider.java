package org.example.print.demo;

import org.example.print.provider.PrintDataProvider;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 检验报告打印数据提供者（Demo 版，生成大量 Mock 数据演示多页打印效果）。
 *
 * <p>支持 params 参数：
 * <ul>
 *   <li>{@code requestNo} - 申请号</li>
 *   <li>{@code count} - 生成多少条检验项（默认 50，足够跨多页）</li>
 * </ul>
 * </p>
 */
@Component
public class LabReportPrintDataProvider implements PrintDataProvider {

    @Override
    public String templateCode() {
        return "LAB_REPORT";
    }

    @Override
    public Map<String, Object> buildModel(Map<String, Object> params) {
        String requestNo = (String) params.getOrDefault("requestNo", "LAB-2026-04240001");
        int count = params.containsKey("count")
                ? Integer.parseInt(String.valueOf(params.get("count")))
                : 50;

        Map<String, Object> model = new HashMap<>();
        model.put("hospitalName", "示例人民医院");
        model.put("patientName",  "李四");
        model.put("gender",       "女");
        model.put("age",          "28");
        model.put("department",   "内科");
        model.put("requestNo",    requestNo);
        model.put("sampleTime",   "2026-04-24 07:30");
        model.put("projectName",  "全面检验套餐（血常规 + 生化 + 凝血 + 血脂 + 尿常规）");
        model.put("reportTime",   "2026-04-24 10:20");
        model.put("labDoctor",    "王检验师");
        model.put("reviewDoctor", "陈主任");
        model.put("items",        buildItems(count));
        return model;
    }

    private List<Map<String, Object>> buildItems(int count) {
        // 内置约 55 条真实检验项，超出则循环补充
        List<Map<String, Object>[]> source = new ArrayList<>();
        // 血常规
        source.add(item("白细胞计数(WBC)",      "11.20", "↑", "10^9/L",  "3.50~9.50",  true));
        source.add(item("红细胞计数(RBC)",      "4.15",  "-",  "10^12/L", "3.80~5.10",  false));
        source.add(item("血红蛋白(HGB)",        "128",   "-",  "g/L",     "115~150",    false));
        source.add(item("红细胞压积(HCT)",      "0.38",  "-",  "L/L",     "0.35~0.45",  false));
        source.add(item("平均红细胞体积(MCV)",  "91.5",  "-",  "fL",      "82~100",     false));
        source.add(item("平均血红蛋白量(MCH)",  "30.8",  "-",  "pg",      "27~34",      false));
        source.add(item("平均血红蛋白浓度(MCHC)","336",  "-",  "g/L",     "316~354",    false));
        source.add(item("血小板计数(PLT)",      "235",   "-",  "10^9/L",  "125~350",    false));
        source.add(item("中性粒细胞%(NEU%)",    "82.3",  "↑",  "%",       "40.0~75.0",  true));
        source.add(item("淋巴细胞%(LYM%)",     "12.5",  "↓",  "%",       "20.0~50.0",  true));
        source.add(item("单核细胞%(MON%)",     "4.8",   "-",  "%",       "3.0~10.0",   false));
        source.add(item("嗜酸粒细胞%(EOS%)",   "0.3",   "-",  "%",       "0.4~8.0",    false));
        source.add(item("嗜碱粒细胞%(BAS%)",   "0.1",   "-",  "%",       "0~1.0",      false));
        // 生化
        source.add(item("空腹血糖(GLU)",        "5.83",  "-",  "mmol/L",  "3.90~6.10",  false));
        source.add(item("尿素氮(BUN)",          "7.20",  "↑",  "mmol/L",  "2.86~7.14",  true));
        source.add(item("肌酐(CREA)",           "68.0",  "-",  "μmol/L",  "45~84",      false));
        source.add(item("尿酸(UA)",             "412",   "↑",  "μmol/L",  "155~357",    true));
        source.add(item("总蛋白(TP)",           "72.4",  "-",  "g/L",     "65~85",      false));
        source.add(item("白蛋白(ALB)",          "43.2",  "-",  "g/L",     "40~55",      false));
        source.add(item("球蛋白(GLO)",          "29.2",  "-",  "g/L",     "20~40",      false));
        source.add(item("白/球比(A/G)",         "1.48",  "-",  "",        "1.2~2.4",    false));
        // 肝功能
        source.add(item("丙氨酸氨基转移酶(ALT)","42",   "-",  "U/L",     "7~40",       false));
        source.add(item("天冬氨酸氨基转移酶(AST)","38", "-",  "U/L",     "13~35",      false));
        source.add(item("碱性磷酸酶(ALP)",      "78",    "-",  "U/L",     "35~100",     false));
        source.add(item("谷氨酰转肽酶(GGT)",   "28",    "-",  "U/L",     "7~45",       false));
        source.add(item("总胆红素(TBIL)",       "12.4",  "-",  "μmol/L",  "5.1~22.2",   false));
        source.add(item("直接胆红素(DBIL)",     "3.2",   "-",  "μmol/L",  "0~8.6",      false));
        source.add(item("间接胆红素(IBIL)",     "9.2",   "-",  "μmol/L",  "1.7~17.1",   false));
        // 电解质
        source.add(item("钠(Na)",               "139.0", "-",  "mmol/L",  "137~147",    false));
        source.add(item("钾(K)",                "3.51",  "-",  "mmol/L",  "3.50~5.30",  false));
        source.add(item("氯(Cl)",               "102.0", "-",  "mmol/L",  "99~110",     false));
        source.add(item("钙(Ca)",               "2.42",  "-",  "mmol/L",  "2.11~2.52",  false));
        source.add(item("镁(Mg)",               "0.82",  "-",  "mmol/L",  "0.75~1.02",  false));
        source.add(item("磷(P)",                "1.12",  "-",  "mmol/L",  "0.85~1.51",  false));
        source.add(item("二氧化碳结合力(CO2CP)","24.5",  "-",  "mmol/L",  "22~29",      false));
        // 凝血
        source.add(item("凝血酶原时间(PT)",     "11.8",  "-",  "s",       "9.4~12.5",   false));
        source.add(item("PT活动度(PTA)",        "98",    "-",  "%",       "75~125",      false));
        source.add(item("国际标准化比值(INR)",  "1.02",  "-",  "",        "0.85~1.15",  false));
        source.add(item("活化部分凝血时间(APTT)","28.6", "-",  "s",       "25~37",      false));
        source.add(item("凝血酶时间(TT)",       "16.5",  "-",  "s",       "14~21",      false));
        source.add(item("纤维蛋白原(FIB)",      "3.12",  "-",  "g/L",     "2.00~4.00",  false));
        source.add(item("D-二聚体(D-Dimer)",    "0.68",  "↑",  "mg/L",    "0~0.55",     true));
        // 血脂
        source.add(item("总胆固醇(TC)",         "5.82",  "↑",  "mmol/L",  "0~5.20",     true));
        source.add(item("甘油三酯(TG)",         "2.35",  "↑",  "mmol/L",  "0~1.70",     true));
        source.add(item("高密度脂蛋白(HDL-C)",  "1.02",  "-",  "mmol/L",  "1.04~1.96",  false));
        source.add(item("低密度脂蛋白(LDL-C)",  "3.61",  "↑",  "mmol/L",  "0~3.37",     true));
        source.add(item("载脂蛋白A1(ApoA1)",   "1.28",  "-",  "g/L",     "1.00~1.60",  false));
        source.add(item("载脂蛋白B(ApoB)",     "0.98",  "↑",  "g/L",     "0.60~0.90",  true));
        source.add(item("脂蛋白(a)",           "285",   "↑",  "mg/L",    "0~300",      false));
        // 尿常规
        source.add(item("尿比重(SG)",           "1.015", "-",  "",        "1.003~1.030",false));
        source.add(item("尿pH值",               "6.0",   "-",  "",        "4.6~8.0",    false));
        source.add(item("尿蛋白(PRO)",          "阴性",  "-",  "",        "阴性",       false));
        source.add(item("尿糖(GLU)",            "阴性",  "-",  "",        "阴性",       false));
        source.add(item("尿白细胞(LEU)",        "阴性",  "-",  "",        "阴性",       false));
        source.add(item("尿潜血(BLD)",          "弱阳性","↑",  "",        "阴性",       true));
        source.add(item("尿酮体(KET)",          "阴性",  "-",  "",        "阴性",       false));

        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            result.add(toMap(source.get(i % source.size())));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object>[] item(String name, String value, String arrow,
                                        String unit, String reference, boolean abnormal) {
        Map<String, Object> m = new HashMap<>();
        m.put("name",      name);
        m.put("value",     abnormal ? value + " " + arrow : value);
        m.put("unit",      unit);
        m.put("reference", reference);
        m.put("abnormal",  abnormal);
        return new Map[]{m};
    }

    private Map<String, Object> toMap(Map<String, Object>[] arr) {
        return arr[0];
    }
}
