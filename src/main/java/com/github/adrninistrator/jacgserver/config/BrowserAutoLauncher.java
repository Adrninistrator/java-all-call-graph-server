package com.github.adrninistrator.jacgserver.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.net.URI;
import java.util.Arrays;

/**
 * 应用启动完成后自动使用系统默认浏览器打开Web页面的组件
 *
 * 监听 ApplicationReadyEvent（应用完全就绪后触发），打开 Web 页面地址，
 * 避免页面先于服务打开导致访问失败。打开动作在独立守护线程中执行，失败仅记录日志，不影响应用启动。
 * headless 环境（无显示器）自动跳过；可通过配置参数 jacgserver.browser.open-on-startup 关闭。
 *
 * @author adrninistrator
 * @since 1.1.0
 */
@Component
public class BrowserAutoLauncher implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger logger = LoggerFactory.getLogger(BrowserAutoLauncher.class);

    /**
     * 应用启动完成后是否自动打开浏览器 Web 页面
     */
    @Value("${jacgserver.browser.open-on-startup:true}")
    private boolean openOnStartup;

    /**
     * 打开的 Web 页面路径（相对应用根）
     */
    @Value("${jacgserver.browser.page-path:/}")
    private String pagePath;

    /**
     * HTTP 服务端口
     */
    @Value("${server.port:8080}")
    private int serverPort;

    /**
     * 应用 context path（默认为空）
     */
    @Value("${server.servlet.context-path:}")
    private String contextPath;

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        if (!openOnStartup) {
            logger.info("已配置启动时不打开浏览器 Web 页面（jacgserver.browser.open-on-startup=false）");
            return;
        }

        String pageUrl = "http://localhost:" + serverPort + joinContextPath(contextPath) + pagePath;

        if (GraphicsEnvironment.isHeadless()) {
            // headless 环境下 Desktop API 不可用（会抛 HeadlessException），但命令方式打开浏览器不依赖 AWT，仍可尝试
            logger.info("当前为 headless 环境，跳过 Desktop API，尝试通过命令方式打开Web页面: {}", pageUrl);
            Thread thread = new Thread(() -> openBrowserByCommand(pageUrl), "browser-auto-launcher");
            thread.setDaemon(true);
            thread.start();
            return;
        }

        // 在独立守护线程中执行，避免阻塞应用启动，失败也不影响应用
        Thread thread = new Thread(() -> openBrowser(pageUrl), "browser-auto-launcher");
        thread.setDaemon(true);
        thread.start();
    }

    // 拼接 context path（保证以/开头，空值返回空字符串）
    private String joinContextPath(String contextPath) {
        if (contextPath == null || contextPath.isEmpty()) {
            return "";
        }
        return contextPath.startsWith("/") ? contextPath : "/" + contextPath;
    }

    // 打开浏览器：优先 Desktop API，失败或不支持时回退命令方式
    private void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
                logger.info("已使用系统默认浏览器打开Web页面: {}", url);
                return;
            }
        } catch (Exception e) {
            logger.warn("通过 Desktop API 打开浏览器失败，尝试通过命令方式打开: {}", url, e);
        }
        openBrowserByCommand(url);
    }

    // 通过系统命令打开浏览器（Windows/macOS/Linux）
    private void openBrowserByCommand(String url) {
        String osName = System.getProperty("os.name", "").toLowerCase();
        String[] command;
        if (osName.contains("win")) {
            command = new String[]{"rundll32", "url.dll,FileProtocolHandler", url};
        } else if (osName.contains("mac")) {
            command = new String[]{"open", url};
        } else {
            command = new String[]{"xdg-open", url};
        }
        try {
            Process process = Runtime.getRuntime().exec(command);
            process.waitFor();
            logger.info("已通过命令方式打开浏览器Web页面: {}, 命令: {}", url, Arrays.toString(command));
        } catch (Exception e) {
            logger.warn("通过命令方式打开浏览器失败，可手动访问Web页面: {}", url, e);
        }
    }
}
