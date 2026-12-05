package com.github.adrninistrator.jacgserver.service.impl;

import com.github.adrninistrator.jacgserver.model.dto.CallerRow;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 无主库查询服务接线验证（解析产物指针 → 内存索引 → MCP 查询结果）。
 * <p>
 * 使用最小解析产物 fixture，不依赖完整主库与 JDK 环境库。
 */
public class CompatNoDbQueryServiceImplTest {

    // 直接实例化服务时实例标识回退 default（与 InstanceIdService 约定一致）
    private static final String POINTER_FILE_NAME = "compat_nodb_parse_path_default.txt";

    private File tempRoot;
    private File projectDir;
    private File parseDir;
    private CompatNoDbQueryServiceImpl service;
    private CompatService compatService;

    @BeforeEach
    public void setUp() throws Exception {
        tempRoot = Files.createTempDirectory("nodb-query-service-test").toFile();
        File projectConfDir = new File(tempRoot, "project_conf");
        projectDir = new File(projectConfDir, "p1");
        Assertions.assertTrue(projectDir.mkdirs());
        parseDir = new File(tempRoot, "parse");
        Assertions.assertTrue(parseDir.mkdirs());

        writeFile(new File(parseDir, "class_info.txt"), "a.B\t0\t0\t1\t/a/B.class\n");
        writeFile(new File(parseDir, "method_info.txt"), "a.B:hello()\t1\tvoid\t0\n");
        writeFile(new File(parseDir, "method_call.txt"),
                "1\t1\ta.B:hello()\t(STA)a.C:world()\t10\tvoid\t0\t\tjava.lang.String\t\t1\t1\t\n");
        writeFile(new File(projectDir, POINTER_FILE_NAME),
                parseDir.getAbsolutePath() + "\n" + new File(tempRoot, "result").getAbsolutePath() + "\n0\n");

        ConfigService configService = mock(ConfigService.class);
        when(configService.getProjectConfDir()).thenReturn(projectConfDir.getAbsolutePath());
        compatService = mock(CompatService.class);
        when(compatService.resolveCompatEnvDbPath("p1")).thenReturn(null);

        service = new CompatNoDbQueryServiceImpl();
        ReflectionTestUtils.setField(service, "configService", configService);
        ReflectionTestUtils.setField(service, "compatService", compatService);
    }

    @AfterEach
    public void tearDown() {
        deleteRecursively(tempRoot);
    }

    @Test
    public void testIsAvailableAndUniqueClassName() {
        Assertions.assertTrue(service.isAvailable("p1"));
        Assertions.assertFalse(service.isAvailable("not_exists"));

        // 唯一类名与主库一致：只有唯一简单名的类返回简单类名
        Assertions.assertEquals("B", service.queryUniqueClassName("p1", "a.B"));
        Assertions.assertNull(service.queryUniqueClassName("p1", "x.Y"));
    }

    @Test
    public void testQueryCallersAndCallees() {
        List<CallerRow> callers = service.query4Callee("p1", "a.C", "world", 0, 10);
        Assertions.assertEquals(1, callers.size());
        CallerRow caller = callers.get(0);
        Assertions.assertEquals("a.B:hello()", caller.getCallerFullMethod());
        Assertions.assertEquals("a.C:world()", caller.getCalleeFullMethod());
        Assertions.assertEquals(10, caller.getCallerLineNumber());
        Assertions.assertEquals("STA", caller.getCallType());
        Assertions.assertFalse(caller.getCallerMethodHash().isEmpty());
        Assertions.assertFalse(caller.getCalleeMethodHash().isEmpty());
        Assertions.assertEquals(1L, service.count4Callee("p1", "a.C", "world"));

        List<CallerRow> callees = service.query4Caller("p1", "a.B", "hello", 0, 10);
        Assertions.assertEquals(1, callees.size());
        Assertions.assertEquals("a.C:world()", callees.get(0).getCalleeFullMethod());
        Assertions.assertEquals(1L, service.count4Caller("p1", "a.B", "hello"));
    }

    @Test
    public void testQueryMethod() {
        List<Map<String, Object>> methods = service.queryMethod("p1", "a.B", "hello", false);
        Assertions.assertEquals(1, methods.size());
        Assertions.assertEquals("a.B:hello()", methods.get(0).get("fullMethod"));
        Assertions.assertEquals("void", methods.get(0).get("returnType"));
        Assertions.assertEquals(Boolean.TRUE, methods.get(0).get("inParsedJar"));
        Assertions.assertFalse(String.valueOf(methods.get(0).get("methodHash")).isEmpty());

        // includeNotInJar：外部库方法（method_call 中被调用但未在 method_info 定义）
        List<Map<String, Object>> external = service.queryMethod("p1", "a.C", "world", true);
        Assertions.assertEquals(1, external.size());
        Assertions.assertEquals("a.C:world()", external.get(0).get("fullMethod"));
        Assertions.assertEquals(Boolean.FALSE, external.get(0).get("inParsedJar"));
        Assertions.assertEquals(1L, service.countMethod("p1", "a.C", "world", true));
    }

    @Test
    public void testStatus() {
        Map<String, Object> status = service.getStatus("p1");
        Assertions.assertEquals(Boolean.TRUE, status.get("available"));
        Assertions.assertEquals(Boolean.FALSE, status.get("checkRunning"));
        Assertions.assertEquals("default", status.get("instanceId"));
        Assertions.assertTrue(((Number) status.get("parseSizeMb")).longValue() >= 0);
        Assertions.assertEquals(Boolean.FALSE, status.get("cached"));
    }

    @Test
    public void testPutIndexHandoff() throws Exception {
        // 模拟检查阶段已构建并交出的索引
        com.adrninistrator.jacg.compatibility.nodb.CompatNoDbIndex index =
                new com.adrninistrator.jacg.compatibility.nodb.CompatNoDbIndex(
                        parseDir, null, Integer.MAX_VALUE, null, true);
        index.load();
        com.adrninistrator.jacg.compatibility.nodb.CompatNoDbQueryIndex queryIndex =
                new com.adrninistrator.jacg.compatibility.nodb.CompatNoDbQueryIndex(index);
        queryIndex.beginBuild(16, false);
        queryIndex.addCall("a.B:hello()", "a.C:world()", "STA", 1, 10, "", "", "void", "java.lang.String");
        queryIndex.finishBuild();

        String pointerContent = new String(Files.readAllBytes(
                new File(projectDir, POINTER_FILE_NAME).toPath()), StandardCharsets.UTF_8);
        service.putIndex("p1", pointerContent, parseDir, index, queryIndex);

        // 清空原始 method_call，若未命中缓存会重建出空索引
        writeFile(new File(parseDir, "method_call.txt"), "");
        List<CallerRow> callers = service.query4Callee("p1", "a.C", "world", 0, 10);
        Assertions.assertEquals(1, callers.size());
        Assertions.assertEquals("a.B:hello()", callers.get(0).getCallerFullMethod());
        Assertions.assertEquals(Boolean.TRUE, service.getStatus("p1").get("queryIndexBuilt"));
    }

    @Test
    public void testCheckRunningGuard() {
        when(compatService.isCompatCheckRunning("p1")).thenReturn(true);
        IllegalArgumentException ex = Assertions.assertThrows(IllegalArgumentException.class,
                () -> service.query4Callee("p1", "a.C", "world", 0, 10));
        Assertions.assertTrue(ex.getMessage().contains("正在执行兼容性检查"));
    }

    @Test
    public void testPointerMissing() {
        Assertions.assertTrue(new File(projectDir, POINTER_FILE_NAME).delete());
        Assertions.assertFalse(service.isAvailable("p1"));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> service.query4Callee("p1", "a.C", "world", 0, 10));
    }

    private void writeFile(File file, String content) throws Exception {
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    private void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}