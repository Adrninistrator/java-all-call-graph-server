package com.github.adrninistrator.jacgserver.service.impl;

import com.github.adrninistrator.jacgserver.exception.ProjectNotFoundException;
import com.github.adrninistrator.jacgserver.model.vo.CompatPreflightResultVO;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * compat_preflight 服务实现验证（2026-11-19）
 *
 * <p>验证点：
 * <ol>
 *   <li>无 projectId（input-only）只返回 jar_dir + 工具能力类两项；</li>
 *   <li>有 projectId 时执行项目级检查（主库锁/环境库等）；</li>
 *   <li>项目不存在时抛出 {@link ProjectNotFoundException}。</li>
 * </ol>
 */
public class CompatPreflightServiceTest {

    private static final String PROJECT_ID = "20260101000000001";

    @Test
    public void testInputOnlyRunsJarChecksOnly() throws Exception {
        File root = Files.createTempDirectory("preflight-input-only").toFile();
        File jarDir = new File(root, "jars");
        Assertions.assertTrue(jarDir.mkdirs());
        Assertions.assertTrue(new File(jarDir, "dummy.jar").createNewFile());

        try {
            CompatServiceImpl service = newService(root);
            CompatPreflightResultVO vo = service.preflightCompatInput(null,
                    Collections.singletonList(jarDir.getAbsolutePath()));
            System.out.println("[preflight-input-only] " + vo.getItems());

            Set<String> names = itemNames(vo);
            Assertions.assertTrue(vo.isPassed());
            Assertions.assertEquals(2, vo.getItems().size());
            Assertions.assertTrue(names.contains("jar_dir 路径与 jar 计数"));
            Assertions.assertTrue(names.contains("工具能力类探测"));
            Assertions.assertFalse(names.contains("主库 H2 文件锁"));
            Assertions.assertFalse(names.contains("环境库可达性"));
        } finally {
            deleteRecursively(root);
        }
    }

    @Test
    public void testProjectIdRunsProjectChecks() throws Exception {
        File root = Files.createTempDirectory("preflight-project").toFile();
        File projectDir = new File(new File(root, "projects"), PROJECT_ID);
        writeFile(projectDir, "_jacg_config/config.properties", "");
        writeFile(projectDir, "_jacg_config/config_db.properties", "db.use.h2=false\n");
        writeFile(projectDir, "_jacg_config/compat.properties", "");
        writeFile(projectDir, "_jacg_jar_compatibility/other_h2_db_path.properties", "");
        writeFile(projectDir, "_jacg_jar_compatibility/organization_package_prefixes.properties", "");
        File jarDir = new File(root, "jars");
        Assertions.assertTrue(jarDir.mkdirs());
        Assertions.assertTrue(new File(jarDir, "dummy.jar").createNewFile());

        try {
            CompatServiceImpl service = newService(root);
            ProjectService projectService = Mockito.mock(ProjectService.class);
            Mockito.when(projectService.projectExists(PROJECT_ID)).thenReturn(true);
            ReflectionTestUtils.setField(service, "projectService", projectService);

            CompatPreflightResultVO vo = service.preflightCompatInput(PROJECT_ID,
                    Collections.singletonList(jarDir.getAbsolutePath()));
            System.out.println("[preflight-project] " + vo.getItems());

            Set<String> names = itemNames(vo);
            Assertions.assertTrue(vo.isPassed());
            Assertions.assertTrue(names.contains("jar_dir 路径与 jar 计数"));
            Assertions.assertTrue(names.contains("主库 H2 文件锁"));
            Assertions.assertTrue(names.contains("环境库可达性"));
        } finally {
            deleteRecursively(root);
        }
    }

    @Test
    public void testSameJvmLockAsWarn() throws Exception {
        File root = Files.createTempDirectory("preflight-lock").toFile();
        File projectDir = new File(new File(root, "projects"), PROJECT_ID);
        File lockedDb = new File(root, "locked.mv.db");
        Assertions.assertTrue(lockedDb.createNewFile());
        String dbPath = lockedDb.getAbsolutePath().replace('\\', '/');
        dbPath = dbPath.endsWith(".mv.db") ? dbPath.substring(0, dbPath.length() - ".mv.db".length()) : dbPath;
        writeFile(projectDir, "_jacg_config/config.properties", "");
        writeFile(projectDir, "_jacg_config/config_db.properties",
                "db.use.h2=true\ndb.h2.file.path=" + dbPath + "\n");
        writeFile(projectDir, "_jacg_config/compat.properties", "");
        writeFile(projectDir, "_jacg_jar_compatibility/other_h2_db_path.properties", "");
        writeFile(projectDir, "_jacg_jar_compatibility/organization_package_prefixes.properties", "");
        File jarDir = new File(root, "jars");
        Assertions.assertTrue(jarDir.mkdirs());
        Assertions.assertTrue(new File(jarDir, "dummy.jar").createNewFile());

        try (FileChannel fileChannel = FileChannel.open(lockedDb.toPath(), StandardOpenOption.WRITE);
             FileLock ignored = fileChannel.tryLock()) {
            Assertions.assertNotNull(ignored);
            CompatServiceImpl service = newService(root);
            ProjectService projectService = Mockito.mock(ProjectService.class);
            Mockito.when(projectService.projectExists(PROJECT_ID)).thenReturn(true);
            ReflectionTestUtils.setField(service, "projectService", projectService);

            CompatPreflightResultVO vo = service.preflightCompatInput(PROJECT_ID,
                    Collections.singletonList(jarDir.getAbsolutePath()));
            System.out.println("[preflight-lock] " + vo.getItems());

            Map<String, Object> h2Item = vo.getItems().stream()
                    .filter(item -> "主库 H2 文件锁".equals(item.get("item")))
                    .findFirst().orElse(null);
            Assertions.assertNotNull(h2Item);
            Assertions.assertEquals("WARN", h2Item.get("status"));
            Assertions.assertTrue(vo.isPassed());
        } finally {
            deleteRecursively(root);
        }
    }

    @Test
    public void testProjectNotFound() throws Exception {
        File root = Files.createTempDirectory("preflight-not-found").toFile();
        try {
            CompatServiceImpl service = newService(root);
            ProjectService projectService = Mockito.mock(ProjectService.class);
            Mockito.when(projectService.projectExists("absent")).thenReturn(false);
            ReflectionTestUtils.setField(service, "projectService", projectService);

            Assertions.assertThrows(ProjectNotFoundException.class,
                    () -> service.preflightCompatInput("absent", null));
        } finally {
            deleteRecursively(root);
        }
    }

    private CompatServiceImpl newService(File outputRoot) {
        CompatServiceImpl service = new CompatServiceImpl();
        ConfigService configService = Mockito.mock(ConfigService.class);
        Mockito.when(configService.getOutputRootPath()).thenReturn(outputRoot.getAbsolutePath());
        Mockito.when(configService.getProjectConfDir()).thenReturn(new File(outputRoot, "projects").getAbsolutePath());
        ReflectionTestUtils.setField(service, "configService", configService);
        return service;
    }

    private Set<String> itemNames(CompatPreflightResultVO vo) {
        return vo.getItems().stream().map(item -> String.valueOf(item.get("item"))).collect(Collectors.toSet());
    }

    private void writeFile(File projectDir, String relativePath, String content) throws Exception {
        File file = new File(projectDir, relativePath);
        Files.createDirectories(file.getParentFile().toPath());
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