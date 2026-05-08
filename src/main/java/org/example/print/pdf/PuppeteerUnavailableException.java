package org.example.print.pdf;

/**
 * Puppeteer 服务不可达时抛出的运行时异常。
 */
public class PuppeteerUnavailableException extends RuntimeException {

    public PuppeteerUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
