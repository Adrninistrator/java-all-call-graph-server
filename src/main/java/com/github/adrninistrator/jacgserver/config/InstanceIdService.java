package com.github.adrninistrator.jacgserver.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;

/**
 * 服务实例标识（2026-11-01）。
 *
 * <p>用于多实例共享同一输出根目录时的资源隔离（无主库解析产物目录、指针文件）。
 * 优先使用环境变量/系统属性 {@code JACG_INSTANCE_ID}，否则使用“主机名_端口”。
 * 标识稳定（重启后不变），因此解析产物与查询索引可跨重启复用。
 */
@Component
public class InstanceIdService {

    private static final Logger logger = LoggerFactory.getLogger(InstanceIdService.class);

    public static final String INSTANCE_ID_ENV = "JACG_INSTANCE_ID";
    public static final String DEFAULT_INSTANCE_ID = "default";

    @Value("${server.port:34567}")
    private int serverPort;

    private volatile String instanceId;

    public String getInstanceId() {
        if (instanceId != null) {
            return instanceId;
        }
        instanceId = resolveInstanceId(serverPort);
        return instanceId;
    }

    private String resolveInstanceId(int port) {
        String custom = System.getProperty(INSTANCE_ID_ENV);
        if (custom == null || custom.trim().isEmpty()) {
            custom = System.getenv(INSTANCE_ID_ENV);
        }
        if (custom != null && !custom.trim().isEmpty()) {
            return sanitize(custom.trim());
        }
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            logger.warn("获取主机名失败，实例标识仅使用端口: port={}", port, e);
            host = "localhost";
        }
        return sanitize(host + "_" + port);
    }

    /**
     * 仅保留字母/数字/下划线/中划线，避免作为目录名时的非法字符
     */
    static String sanitize(String value) {
        StringBuilder sb = new StringBuilder(value.length());
        for (char c : value.toCharArray()) {
            if (Character.isLetterOrDigit(c) || c == '_' || c == '-') {
                sb.append(c);
            } else {
                sb.append('_');
            }
        }
        String result = sb.toString();
        return result.isEmpty() ? DEFAULT_INSTANCE_ID : result;
    }
}