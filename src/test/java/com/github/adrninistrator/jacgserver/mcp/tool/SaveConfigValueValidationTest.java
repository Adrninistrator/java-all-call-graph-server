package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SaveConfigToolHelper.validateMainConfigValues 单元测试（纯静态方法，不启动 Spring）：
 * Integer 键区分 类型错误（非整数）/ 范围越界（负值、超 int 上限）；
 * Boolean 键仅接受 true/false；String 键不校验；JSON null 跳过；模板范围不含 javacg2/db 类别。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
@DisplayName("save 配置值类型/范围前置校验")
public class SaveConfigValueValidationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String INT_KEY = "CKE_GEN_CALL_GRAPH_DEPTH_LIMIT";
    private static final String BOOL_KEY = "CKE_PARSE_SPRING_AOP_INFO";

    private ObjectNode argsWithJacgMain(Object value) {
        ObjectNode args = MAPPER.createObjectNode();
        ObjectNode main = args.putObject("jacgMainConfig");
        if (value == null) {
            main.putNull(INT_KEY);
        } else if (value instanceof String) {
            main.put(INT_KEY, (String) value);
        } else if (value instanceof Boolean) {
            main.put(INT_KEY, (Boolean) value);
        } else if (value instanceof Double) {
            main.put(INT_KEY, (Double) value);
        } else if (value instanceof Long) {
            main.put(INT_KEY, (Long) value);
        } else if (value instanceof Integer) {
            main.put(INT_KEY, (Integer) value);
        }
        return args;
    }

    private String firstError(List<String> errors) {
        assertEquals(1, errors.size(), "应恰有1条错误: " + errors);
        return errors.get(0);
    }

    @Test
    @DisplayName("非整数值 → 类型错误")
    void integerTypeError() {
        assertTrue(firstError(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain("abc"), true))
                .contains("类型错误"));
        assertTrue(firstError(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain("1.5"), true))
                .contains("类型错误"));
        assertTrue(firstError(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(2.5d), true))
                .contains("类型错误"));
        assertTrue(firstError(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(true), true))
                .contains("类型错误"));
        assertTrue(firstError(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(""), true))
                .contains("类型错误"));
        // 带空格的值与库行为对齐（库 isNumStr 不 trim，同样拒绝），前置拦截报类型错误
        assertTrue(firstError(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(" 10 "), true))
                .contains("类型错误"));
    }

    @Test
    @DisplayName("负值（数字/字符串）→ 范围越界（不再报类型错误）")
    void integerNegativeRangeError() {
        String e1 = firstError(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(-5), true));
        assertTrue(e1.contains("超出范围") && e1.contains("-5"), e1);
        String e2 = firstError(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain("-5"), true));
        assertTrue(e2.contains("超出范围"), e2);
    }

    @Test
    @DisplayName("超 int 上限 → 范围越界（库接受保存但执行时失败，前置拦截）")
    void integerOverflowRangeError() {
        String e = firstError(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(4294967297L), true));
        assertTrue(e.contains("超出范围") && e.contains("2147483647"), e);
    }

    @Test
    @DisplayName("合法值（数字/数字字符串/0/上限值）→ 无错误")
    void integerValidValues() {
        assertTrue(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(2), true).isEmpty());
        assertTrue(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain("10"), true).isEmpty());
        assertTrue(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(0), true).isEmpty());
        assertTrue(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(2147483647L), true).isEmpty());
        // JSON null 跳过（merge 语义不处理）
        assertTrue(SaveConfigToolHelper.validateMainConfigValues(argsWithJacgMain(null), true).isEmpty());
    }

    @Test
    @DisplayName("Boolean 键：非 true/false → 类型错误；true/false（含大小写/JSON布尔）→ 合法")
    void booleanValidation() {
        ObjectNode bad = MAPPER.createObjectNode();
        bad.putObject("jacgMainConfig").put(BOOL_KEY, "yes");
        String e = firstError(SaveConfigToolHelper.validateMainConfigValues(bad, true));
        assertTrue(e.contains("类型错误") && e.contains("true/false"), e);

        ObjectNode ok1 = MAPPER.createObjectNode();
        ok1.putObject("jacgMainConfig").put(BOOL_KEY, "TRUE");
        assertTrue(SaveConfigToolHelper.validateMainConfigValues(ok1, true).isEmpty());
        ObjectNode ok2 = MAPPER.createObjectNode();
        ok2.putObject("jacgMainConfig").put(BOOL_KEY, false);
        assertTrue(SaveConfigToolHelper.validateMainConfigValues(ok2, true).isEmpty());
    }

    @Test
    @DisplayName("对象/数组值 → 类型错误")
    void nonValueNode() {
        ObjectNode args = MAPPER.createObjectNode();
        args.putObject("jacgMainConfig").putObject(INT_KEY);
        assertTrue(firstError(SaveConfigToolHelper.validateMainConfigValues(args, true)).contains("类型错误"));
    }

    @Test
    @DisplayName("项目范围校验 db 配置（CDKE_DB_USE_H2 非布尔 → 类型错误）")
    void dbConfigValidatedInProjectScope() {
        ObjectNode args = MAPPER.createObjectNode();
        args.putObject("jacgDbConfig").put("CDKE_DB_USE_H2", "maybe");
        assertTrue(firstError(SaveConfigToolHelper.validateMainConfigValues(args, true)).contains("类型错误"));
        // 模板范围不校验 db 类别（db 配置由工具层单独拒绝）
        assertTrue(SaveConfigToolHelper.validateMainConfigValues(args, false).isEmpty());
    }

    @Test
    @DisplayName("模板范围不校验 javacg2 类别")
    void javacg2SkippedInTemplateScope() {
        ObjectNode args = MAPPER.createObjectNode();
        args.putObject("javacg2MainConfig").put("CKE_PARSE_METHOD_CALL_TYPE_VALUE", "abc");
        assertTrue(SaveConfigToolHelper.validateMainConfigValues(args, false).isEmpty());
    }
}
