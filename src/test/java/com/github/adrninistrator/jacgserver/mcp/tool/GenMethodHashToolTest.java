package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.config.GlobalConfigService;
import com.github.adrninistrator.jacgserver.config.MethodSeparatorConfig;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;

/**
 * gen_method_hash 自定义分隔符验证（2026-11-19）
 */
public class GenMethodHashToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void testCustomSeparatorNormalized() throws Exception {
        JsonNode inner = handle("com.example.Foo#bar(java.lang.String)", "void", "#");
        Assertions.assertTrue(inner.path("success").asBoolean(), inner.toString());
        Assertions.assertEquals("com.example.Foo:bar(java.lang.String)",
                inner.path("data").path("fullMethod").asText());
        Assertions.assertFalse(inner.path("data").path("methodHash").asText().isEmpty());
    }

    @Test
    public void testColonStillSupportedWithCustomSeparator() throws Exception {
        JsonNode inner = handle("com.example.Foo:bar(java.lang.String)", "void", "#");
        Assertions.assertTrue(inner.path("success").asBoolean(), inner.toString());
        Assertions.assertEquals("com.example.Foo:bar(java.lang.String)",
                inner.path("data").path("fullMethod").asText());
    }

    private JsonNode handle(String fullMethod, String returnType, String separator) throws Exception {
        MethodSeparatorConfig config = new MethodSeparatorConfig();
        ReflectionTestUtils.setField(config, "configuredSeparator", separator);
        File temp = File.createTempFile("method-separator", ".properties");
        Assertions.assertTrue(temp.delete());
        GlobalConfigService globalConfigService = new GlobalConfigService();
        ReflectionTestUtils.setField(globalConfigService, "globalConfigPath", temp.getAbsolutePath());
        globalConfigService.init();
        ReflectionTestUtils.setField(config, "globalConfigService", globalConfigService);
        config.init();

        GenMethodHashTool tool = new GenMethodHashTool();
        ReflectionTestUtils.setField(tool, "methodSeparatorConfig", config);

        ObjectNode args = MAPPER.createObjectNode();
        args.put("fullMethod", fullMethod);
        args.put("returnType", returnType);
        JsonNode result = tool.handle(args);
        return MAPPER.readTree(result.path("content").get(0).path("text").asText());
    }
}