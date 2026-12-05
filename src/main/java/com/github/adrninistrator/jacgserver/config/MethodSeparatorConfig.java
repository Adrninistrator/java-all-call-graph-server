package com.github.adrninistrator.jacgserver.config;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;

/**
 * 类名与方法名分隔符的全局配置（2026-11-19）
 *
 * <p>默认使用 ":"；可通过 {@code jacgserver.method.class-method-separator} 配置为
 * "#" 等其他单个非字母数字字符。配置自定义分隔符后，原 ":" 仍兼容。
 *
 * <p>仅用于 MCP 工具入参的归一化（如 gen_method_hash.fullMethod、
 * execute_default_template.entryMethods），不改动数据库/解析结果中的标准格式。
 *
 * @author adrninistrator
 * @date 2026/11/19
 */
@Component
public class MethodSeparatorConfig {

    private static final Logger logger = LoggerFactory.getLogger(MethodSeparatorConfig.class);

    public static final char DEFAULT_SEPARATOR = ':';

    // 方法格式中的结构字符，不能作为自定义分隔符
    private static final String RESERVED_CHARS = ".:,$()<>[]/\\\"'|;*";

    @Value("${jacgserver.method.class-method-separator:}")
    private String configuredSeparator;

    @Autowired
    private GlobalConfigService globalConfigService;

    private volatile char separator = DEFAULT_SEPARATOR;

    private volatile boolean custom;

    @PostConstruct
    public void init() {
        char parsed = DEFAULT_SEPARATOR;
        String value = globalConfigService.get(GlobalConfigService.KEY_METHOD_SEPARATOR);
        if (StringUtils.isBlank(value)) {
            value = configuredSeparator;
        }
        if (StringUtils.isNotBlank(value)) {
            try {
                parsed = parseSeparator(value);
            } catch (IllegalArgumentException e) {
                logger.warn("类名与方法名分隔符配置非法，已回退为默认分隔符 {}: {} ({})",
                        DEFAULT_SEPARATOR, value, e.getMessage());
            }
        }
        this.separator = parsed;
        this.custom = parsed != DEFAULT_SEPARATOR;
        logger.info("类名与方法名分隔符: {}（全局配置文件 {}）", separator, getConfigFilePath());
    }

    /**
     * 页面保存分隔符：校验并写入全局配置文件，同时立即生效。
     *
     * @param value 单字符分隔符；为空表示恢复默认 ":"
     */
    /**
     * 仅校验分隔符，不写入（用于批量保存前统一校验）。
     */
    public void validateSeparator(String value) {
        parseSeparator(value);
    }

    public synchronized void updateSeparator(String value) {
        char parsed = parseSeparator(value);
        globalConfigService.set(GlobalConfigService.KEY_METHOD_SEPARATOR, String.valueOf(parsed));
        this.separator = parsed;
        this.custom = parsed != DEFAULT_SEPARATOR;
        logger.info("类名与方法名分隔符已更新为: {}", separator);
    }

    public String getConfigFilePath() {
        return globalConfigService.getConfigFilePath();
    }

    private char parseSeparator(String value) {
        if (StringUtils.isBlank(value)) {
            return DEFAULT_SEPARATOR;
        }
        String trimmed = value.trim();
        if (trimmed.length() != 1 || !isValidSeparator(trimmed.charAt(0))) {
            throw new IllegalArgumentException(
                    "分隔符必须是单个非字母数字字符，且不能是方法格式结构字符（.:,$()<>[]/\\\"'|;*）");
        }
        return trimmed.charAt(0);
    }

    private boolean isValidSeparator(char c) {
        if (c == DEFAULT_SEPARATOR) {
            return true;
        }
        if (Character.isLetterOrDigit(c) || Character.isWhitespace(c)) {
            return false;
        }
        return RESERVED_CHARS.indexOf(c) < 0;
    }

    public char getSeparator() {
        return separator;
    }

    /**
     * 将用户输入中的自定义分隔符归一化为 ":"。
     * 未配置自定义分隔符、或输入本就使用 ":" 时原样返回。
     */
    public String normalizeFullMethod(String fullMethod) {
        if (!custom || StringUtils.isBlank(fullMethod)) {
            return fullMethod;
        }
        return fullMethod.replace(separator, DEFAULT_SEPARATOR);
    }

    /**
     * 批量归一化入口类/方法列表（execute_default_template / find_stack）。
     */
    public List<String> normalizeEntryMethods(List<String> entryMethods) {
        if (!custom || entryMethods == null || entryMethods.isEmpty()) {
            return entryMethods;
        }
        List<String> result = new ArrayList<>(entryMethods.size());
        for (String entryMethod : entryMethods) {
            result.add(normalizeFullMethod(entryMethod));
        }
        return result;
    }
}