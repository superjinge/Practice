package org.example;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.print.PrintService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 打印框架 Demo 启动类。
 *
 * <p>启动后 CommandLineRunner 会验证两种打印类型可正常渲染，
 * 随后 REST 接口 {@code POST /print/preview} 持续提供服务。</p>
 */
@Slf4j
@SpringBootApplication
@RequiredArgsConstructor
public class PrintApplication implements CommandLineRunner {

    private final PrintService printService;

    public static void main(String[] args) {
        SpringApplication.run(PrintApplication.class, args);
    }

    @Override
    public void run(String... args) {
        log.info("===== 打印框架 Demo 启动验证 =====");

        Map<String, Object> prescriptionParams = new HashMap<>();
        prescriptionParams.put("prescriptionId", "RX-2026-04230001");
        String prescriptionHtml = printService.preview("PRESCRIPTION", "001", prescriptionParams);
        log.info("[Demo] 处方单渲染成功，HTML 长度: {}", prescriptionHtml.length());

        Map<String, Object> labParams = new HashMap<>();
        labParams.put("requestNo", "LAB-2026-04230001");
        String labHtml = printService.preview("LAB_REPORT", "001", labParams);
        log.info("[Demo] 检验报告渲染成功，HTML 长度: {}", labHtml.length());

        log.info("===== 验证完成，REST 接口已就绪 =====");
        log.info("POST http://localhost:8080/print/preview");
        log.info("Body: {{\"templateCode\":\"PRESCRIPTION\",\"hosnum\":\"001\",\"params\":{{}}}}");
    }
}
