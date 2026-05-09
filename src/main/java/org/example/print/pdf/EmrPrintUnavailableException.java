package org.example.print.pdf;

/**
 * 统一 EMR HTML→PDF 服务不可达或解析失败时抛出的运行时异常。
 */
public class EmrPrintUnavailableException extends RuntimeException {

    public EmrPrintUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
