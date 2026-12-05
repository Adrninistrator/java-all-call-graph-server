package com.github.adrninistrator.jacgserver.mcp.tool;

import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/**
 * compat_gen_analysis_pack 参数 schema 验证（2026-11-15）
 * <p>
 * 防止参数合并后旧平铺参数重新暴露，或对象内部字段丢失。
 */
public class CompatToolDefinitionTest {

    @Test
    @SuppressWarnings("unchecked")
    public void testMergedParameterSchema() {
        McpToolDefinition definition = new CompatGenAnalysisPackTool().getDefinition();
        Map<String, Object> schema = definition.toJsonSchema();
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");

        Assertions.assertEquals(8, properties.size(), "compat 工具应只暴露 8 个参数: " + properties.keySet());
        Assertions.assertTrue(properties.containsKey("upgradePackages"));
        Assertions.assertTrue(properties.containsKey("jdk"));
        Assertions.assertTrue(properties.containsKey("ignore"));

        // 旧平铺参数不再暴露
        Assertions.assertFalse(properties.containsKey("oldPackagePath"));
        Assertions.assertFalse(properties.containsKey("newPackagePath"));
        Assertions.assertFalse(properties.containsKey("jdkDir"));
        Assertions.assertFalse(properties.containsKey("jmodProgramPath"));
        Assertions.assertFalse(properties.containsKey("ignoreEntries"));
        Assertions.assertFalse(properties.containsKey("ignoreReason"));
        Assertions.assertFalse(properties.containsKey("methodLevelCheck"));

        assertObjectProperty(properties, "upgradePackages", "old", "new");
        assertObjectProperty(properties, "jdk", "dir", "jmodProgramPath");
        assertObjectProperty(properties, "ignore", "prefixes", "reason");
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testManageEnvToolDefaults() {
        McpToolDefinition definition = new ManageJdkEnvDbTool().getDefinition();
        Map<String, Object> schema = definition.toJsonSchema();
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
        Assertions.assertEquals(3, properties.size(), "manage 工具应只暴露 3 个参数: " + properties.keySet());
        Assertions.assertTrue(properties.containsKey("action"));
        Assertions.assertTrue(properties.containsKey("jdkDir"));
        Assertions.assertTrue(properties.containsKey("envDbPath"));
        // action 有默认值 list，不应强制必填
        Object required = schema.get("required");
        Assertions.assertTrue(required == null || !((java.util.List<?>) required).contains("action"));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testCompatPreflightToolParams() {
        McpToolDefinition definition = new CompatPreflightTool().getDefinition();
        Map<String, Object> schema = definition.toJsonSchema();
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
        Assertions.assertEquals(2, properties.size(), "compat_preflight 应只暴露 2 个参数: " + properties.keySet());
        Assertions.assertTrue(properties.containsKey("projectId"));
        Assertions.assertTrue(properties.containsKey("jarPaths"));
    }

    @SuppressWarnings("unchecked")
    private void assertObjectProperty(Map<String, Object> properties, String name, String... childNames) {
        Map<String, Object> property = (Map<String, Object>) properties.get(name);
        Assertions.assertNotNull(property, name + " 应为对象参数");
        Assertions.assertEquals("object", property.get("type"));
        Map<String, Object> childProperties = (Map<String, Object>) property.get("properties");
        Assertions.assertNotNull(childProperties, name + " 应包含 properties");
        for (String childName : childNames) {
            Assertions.assertTrue(childProperties.containsKey(childName),
                    name + " 缺少字段 " + childName + "，实际: " + childProperties.keySet());
        }
    }
}