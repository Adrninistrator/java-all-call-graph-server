package com.github.adrninistrator.jacgserver.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CodeGraphController 中 LIMIT 处理逻辑的单元测试
 *
 * 测试目标：private 方法 enforceLimitMax / addLimitIfAbsent / hasLimitInSql
 * 这些方法是纯 SQL 文本/AST 处理逻辑，仅依赖 static logger，不访问 @Autowired 字段，
 * 因此通过反射直接调用，无需启动 Spring 上下文与数据库。
 *
 * 对应需求：执行前端提交的 SQL 时，未指定 limit 则追加默认页数；已指定 limit 但大于 100 则改为 100
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public class CodeGraphLimitTest {

    private CodeGraphController controller;

    @BeforeEach
    void setUp() {
        // 仅调用 private 纯逻辑方法，不触发 @Autowired 字段注入
        controller = new CodeGraphController();
    }

    /**
     * 反射调用 controller 的 private 方法
     */
    private Object invokePrivate(String methodName, Class<?>[] paramTypes, Object... args) throws Throwable {
        try {
            Method method = CodeGraphController.class.getDeclaredMethod(methodName, paramTypes);
            method.setAccessible(true);
            return method.invoke(controller, args);
        } catch (InvocationTargetException e) {
            // 解包反射调用目标方法抛出的异常，便于断言
            throw e.getCause();
        }
    }

    private String enforceLimitMax(String sql, int maxLimit) throws Throwable {
        return (String) invokePrivate("enforceLimitMax", new Class[]{String.class, int.class}, sql, maxLimit);
    }

    private String addLimitIfAbsent(String sql, Integer pageSize) throws Throwable {
        return (String) invokePrivate("addLimitIfAbsent", new Class[]{String.class, Integer.class}, sql, pageSize);
    }

    private boolean hasLimitInSql(String sql) throws Throwable {
        return (boolean) invokePrivate("hasLimitInSql", new Class[]{String.class}, sql);
    }

    // ============================================================
    // enforceLimitMax：已指定 LIMIT 但大于上限时改为上限
    // ============================================================
    @Nested
    @DisplayName("enforceLimitMax - 已指定LIMIT大于上限时改为上限")
    class EnforceLimitMaxTest {

        @Test
        @DisplayName("未指定LIMIT：不修改，原样返回")
        void noLimit_unchanged() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg WHERE call_id = 1";
            assertEquals(sql, enforceLimitMax(sql, 100));
        }

        @Test
        @DisplayName("LIMIT小于上限：不修改，原样返回")
        void limitUnderMax_unchanged() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 5";
            assertEquals(sql, enforceLimitMax(sql, 100));
        }

        @Test
        @DisplayName("LIMIT等于上限：不修改（边界，>100 才改）")
        void limitEqualsMax_unchanged() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 100";
            assertEquals(sql, enforceLimitMax(sql, 100));
        }

        @Test
        @DisplayName("LIMIT大于上限：修改为上限100")
        void limitOverMax_reducedTo100() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 500";
            String result = enforceLimitMax(sql, 100);
            assertTrue(result.toUpperCase().contains("LIMIT 100"), () -> "应改为 LIMIT 100，实际: " + result);
            assertFalse(result.toUpperCase().contains("LIMIT 500"), () -> "不应再含 LIMIT 500，实际: " + result);
        }

        @Test
        @DisplayName("LIMIT远大于上限：修改为上限100")
        void limitMuchOverMax_reducedTo100() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 1000000";
            String result = enforceLimitMax(sql, 100);
            assertTrue(result.toUpperCase().contains("LIMIT 100"), () -> "应改为 LIMIT 100，实际: " + result);
        }

        @Test
        @DisplayName("小写limit大于上限：修改为100（不区分大小写）")
        void lowerCaseLimitOverMax_reducedTo100() throws Throwable {
            String sql = "select * from jacg_method_call_jacg limit 200";
            String result = enforceLimitMax(sql, 100);
            assertTrue(result.toLowerCase().contains("limit 100"), () -> "应改为 limit 100，实际: " + result);
        }

        @Test
        @DisplayName("带WHERE与LIMIT大于上限：修改为100，WHERE条件保留")
        void limitOverMax_withWhere_reducedTo100() throws Throwable {
            String sql = "SELECT caller_full_method FROM jacg_method_call_jacg WHERE callee_simple_class_name = 'UserService' LIMIT 300";
            String result = enforceLimitMax(sql, 100);
            assertTrue(result.toUpperCase().contains("LIMIT 100"));
            assertTrue(result.contains("UserService"));
        }

        @Test
        @DisplayName("带OFFSET与LIMIT大于上限：rowCount修改为100（Druid重生成可能改为LIMIT offset,100形式，语义等价）")
        void limitOverMax_withOffset_reducedTo100() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 300 OFFSET 10";
            String result = enforceLimitMax(sql, 100);
            // Druid重生成MySQL方言时，LIMIT N OFFSET M可能规范化为 LIMIT M, N' 形式，语义等价
            // 断言：原值300被移除，新值100存在
            assertFalse(result.contains("300"), () -> "原LIMIT 300应被替换，实际: " + result);
            assertTrue(result.contains("100"), () -> "应包含100，实际: " + result);
            assertTrue(result.contains("10"), () -> "OFFSET 10应保留，实际: " + result);
        }

        @Test
        @DisplayName("UNION查询LIMIT大于上限：修改为100")
        void unionLimitOverMax_reducedTo100() throws Throwable {
            String sql = "SELECT call_id FROM jacg_method_call_jacg UNION SELECT call_id FROM jacg_method_call_jacg LIMIT 250";
            String result = enforceLimitMax(sql, 100);
            assertTrue(result.toUpperCase().contains("LIMIT 100"), () -> "应改为 LIMIT 100，实际: " + result);
        }

        @Test
        @DisplayName("参数化LIMIT（LIMIT ?）：不修改，原样返回")
        void parameterizedLimit_unchanged() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT ?";
            // 参数化 limit 无法静态判断值，保持原样
            String result = enforceLimitMax(sql, 100);
            assertTrue(result.contains("LIMIT ?") || result.toUpperCase().contains("LIMIT ?"),
                    () -> "参数化LIMIT不应被改写，实际: " + result);
        }

        @Test
        @DisplayName("自定义maxLimit=50：LIMIT大于50时改为50")
        void customMaxLimit() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 80";
            String result = enforceLimitMax(sql, 50);
            assertTrue(result.toUpperCase().contains("LIMIT 50"), () -> "应改为 LIMIT 50，实际: " + result);
        }

        @Test
        @DisplayName("非法SQL（Druid解析失败）：不抛异常，原样返回")
        void invalidSql_noException() throws Throwable {
            String sql = "this is not a valid sql !!!";
            // 解析失败时回退分支应原样返回，不抛异常
            String result = enforceLimitMax(sql, 100);
            assertEquals(sql, result);
        }
    }

    // ============================================================
    // addLimitIfAbsent：未指定LIMIT时追加默认页数
    // ============================================================
    @Nested
    @DisplayName("addLimitIfAbsent - 未指定LIMIT时追加默认页数")
    class AddLimitIfAbsentTest {

        @Test
        @DisplayName("未指定LIMIT：追加 LIMIT 20（默认）")
        void noLimit_appendDefault() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg";
            String result = addLimitIfAbsent(sql, null);
            assertTrue(result.toUpperCase().endsWith("LIMIT 20"), () -> "应追加 LIMIT 20，实际: " + result);
        }

        @Test
        @DisplayName("未指定LIMIT且pageSize=50：追加 LIMIT 50")
        void noLimit_appendGivenPageSize() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg WHERE call_id = 1";
            String result = addLimitIfAbsent(sql, 50);
            assertTrue(result.toUpperCase().endsWith("LIMIT 50"), () -> "应追加 LIMIT 50，实际: " + result);
        }

        @Test
        @DisplayName("已指定LIMIT：不修改，原样返回")
        void hasLimit_unchanged() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 5";
            assertEquals(sql, addLimitIfAbsent(sql, 20));
        }

        @Test
        @DisplayName("已指定LIMIT且pageSize更大：不修改（不覆盖已有limit）")
        void hasLimit_notOverridden() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 5";
            String result = addLimitIfAbsent(sql, 100);
            // 已有 limit 不被覆盖
            assertTrue(result.toUpperCase().contains("LIMIT 5"));
            assertFalse(result.toUpperCase().contains("LIMIT 100"));
        }

        @Test
        @DisplayName("pageSize为null：使用默认20")
        void nullPageSize_default20() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg";
            assertTrue(addLimitIfAbsent(sql, null).toUpperCase().endsWith("LIMIT 20"));
        }

        @Test
        @DisplayName("pageSize大于100：限制为100")
        void pageSizeOver100_capped100() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg";
            assertTrue(addLimitIfAbsent(sql, 500).toUpperCase().endsWith("LIMIT 100"));
        }

        @Test
        @DisplayName("pageSize小于1：使用默认20")
        void pageSizeUnder1_default20() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg";
            assertTrue(addLimitIfAbsent(sql, 0).toUpperCase().endsWith("LIMIT 20"));
            assertTrue(addLimitIfAbsent(sql, -5).toUpperCase().endsWith("LIMIT 20"));
        }

        @Test
        @DisplayName("UNION已指定LIMIT：不修改")
        void unionHasLimit_unchanged() throws Throwable {
            String sql = "SELECT call_id FROM jacg_method_call_jacg UNION SELECT call_id FROM jacg_method_call_jacg LIMIT 10";
            assertEquals(sql, addLimitIfAbsent(sql, 20));
        }
    }

    // ============================================================
    // hasLimitInSql：判断SQL是否已含LIMIT
    // ============================================================
    @Nested
    @DisplayName("hasLimitInSql - 判断SQL是否已含LIMIT")
    class HasLimitInSqlTest {

        @Test
        @DisplayName("无LIMIT：返回false")
        void noLimit_false() throws Throwable {
            assertFalse(hasLimitInSql("SELECT * FROM jacg_method_call_jacg"));
            assertFalse(hasLimitInSql("SELECT * FROM jacg_method_call_jacg WHERE call_id = 1"));
        }

        @Test
        @DisplayName("有LIMIT：返回true")
        void hasLimit_true() throws Throwable {
            assertTrue(hasLimitInSql("SELECT * FROM jacg_method_call_jacg LIMIT 10"));
            assertTrue(hasLimitInSql("SELECT * FROM jacg_method_call_jacg LIMIT 100 OFFSET 5"));
        }

        @Test
        @DisplayName("小写limit：返回true（不区分大小写）")
        void lowerCaseLimit_true() throws Throwable {
            assertTrue(hasLimitInSql("select * from jacg_method_call_jacg limit 10"));
        }

        @Test
        @DisplayName("UNION查询有LIMIT：返回true")
        void unionHasLimit_true() throws Throwable {
            assertTrue(hasLimitInSql("SELECT call_id FROM jacg_method_call_jacg UNION SELECT call_id FROM jacg_method_call_jacg LIMIT 20"));
        }

        @Test
        @DisplayName("非法SQL：回退字符串检查，含LIMIT返回true，不含返回false")
        void invalidSql_fallbackStringCheck() throws Throwable {
            // 非法SQL解析失败，回退到字符串检查
            assertTrue(hasLimitInSql("not valid sql but has LIMIT keyword"));
            assertFalse(hasLimitInSql("not valid sql at all"));
        }
    }

    // ============================================================
    // 组合场景：addLimitIfAbsent + enforceLimitMax 模拟 customQuery 调用顺序
    // ============================================================
    @Nested
    @DisplayName("组合 - addLimitIfAbsent 后 enforceLimitMax（customQuery 调用顺序）")
    class CombinedTest {

        private String processLikeCustomQuery(String sql, Integer pageSize) throws Throwable {
            // 与 CodeGraphController.customQuery 一致的处理顺序
            String afterAdd = addLimitIfAbsent(sql, pageSize);
            return enforceLimitMax(afterAdd, 100);
        }

        @Test
        @DisplayName("无limit：先追加默认页数，enforceLimitMax不再改（≤100）")
        void noLimit_appendThenNoChange() throws Throwable {
            String result = processLikeCustomQuery("SELECT * FROM jacg_method_call_jacg", 20);
            assertTrue(result.toUpperCase().endsWith("LIMIT 20"));
        }

        @Test
        @DisplayName("limit=5：addLimitIfAbsent不改，enforceLimitMax不改（≤100）")
        void smallLimit_unchanged() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 5";
            String result = processLikeCustomQuery(sql, 20);
            assertTrue(result.toUpperCase().contains("LIMIT 5"));
        }

        @Test
        @DisplayName("limit=500：addLimitIfAbsent不改（已有limit），enforceLimitMax改为100")
        void overLimit_reducedTo100() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 500";
            String result = processLikeCustomQuery(sql, 20);
            assertTrue(result.toUpperCase().contains("LIMIT 100"), () -> "应改为 LIMIT 100，实际: " + result);
            assertFalse(result.toUpperCase().contains("LIMIT 500"));
        }

        @Test
        @DisplayName("limit=100：边界，不修改")
        void equalLimit_unchanged() throws Throwable {
            String sql = "SELECT * FROM jacg_method_call_jacg LIMIT 100";
            String result = processLikeCustomQuery(sql, 20);
            assertTrue(result.toUpperCase().contains("LIMIT 100"));
        }
    }
}
