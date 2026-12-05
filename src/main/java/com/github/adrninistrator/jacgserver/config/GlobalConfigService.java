package com.github.adrninistrator.jacgserver.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * 全局配置（服务级，页面可修改）
 *
 * <p>保存到 {@code jacgserver.global-config.path}（默认 conf/jacgserver-global.properties），
 * 启动时加载；页面修改后立即生效并持久化，重启后保留。
 *
 * @author adrninistrator
 * @date 2026/11/19
 */
@Component
public class GlobalConfigService {

    public static final String KEY_METHOD_SEPARATOR = "separator";
    public static final String KEY_NODB_CACHE_PROJECTS = "nodb.query.cache.projects";

    private static final Logger logger = LoggerFactory.getLogger(GlobalConfigService.class);

    @Value("${jacgserver.global-config.path:./conf/jacgserver-global.properties}")
    private String globalConfigPath;

    private final Map<String, String> values = new LinkedHashMap<>();

    @PostConstruct
    public void init() {
        synchronized (values) {
            values.clear();
            values.putAll(load());
        }
        logger.info("全局配置文件: {}，已加载 {} 项", getConfigFilePath(), values.size());
    }

    public String get(String key) {
        synchronized (values) {
            return values.get(key);
        }
    }

    public String get(String key, String defaultValue) {
        String value = get(key);
        return value == null ? defaultValue : value;
    }

    public int getInt(String key, int defaultValue) {
        String value = get(key);
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            logger.warn("全局参数 {} 不是合法整数: {}，使用默认值 {}", key, value, defaultValue);
            return defaultValue;
        }
    }

    /**
     * 写入并持久化一个全局参数；写盘成功后才更新内存值。
     */
    public synchronized void set(String key, String value) {
        Map<String, String> newValues = new LinkedHashMap<>(values);
        newValues.put(key, value);
        save(newValues);
        values.clear();
        values.putAll(newValues);
    }

    public synchronized Map<String, String> getAll() {
        return new TreeMap<>(values);
    }

    public String getConfigFilePath() {
        return Paths.get(globalConfigPath).toAbsolutePath().normalize().toString();
    }

    private Map<String, String> load() {
        Map<String, String> result = new LinkedHashMap<>();
        Path path = Paths.get(globalConfigPath);
        if (!Files.isRegularFile(path)) {
            return result;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            properties.load(reader);
            for (String name : properties.stringPropertyNames()) {
                result.put(name, properties.getProperty(name));
            }
        } catch (Exception e) {
            logger.warn("读取全局配置失败 {}: {}", getConfigFilePath(), e.getMessage());
        }
        return result;
    }

    private void save(Map<String, String> snapshot) {
        Path path = Paths.get(globalConfigPath).toAbsolutePath().normalize();
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Properties properties = new Properties();
            properties.putAll(new TreeMap<>(snapshot));
            try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                properties.store(writer, "jacgserver global config");
            }
        } catch (Exception e) {
            throw new IllegalStateException("写入全局配置失败: " + path + " " + e.getMessage(), e);
        }
    }
}