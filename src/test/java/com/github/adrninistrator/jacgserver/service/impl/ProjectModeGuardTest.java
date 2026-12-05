package com.github.adrninistrator.jacgserver.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.adrninistrator.jacgserver.config.ServerModeService;
import com.github.adrninistrator.jacgserver.exception.ConfigException;
import com.github.adrninistrator.jacgserver.model.entity.ProjectListEntity;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 项目执行模式与跨模式只读校验。
 */
public class ProjectModeGuardTest {

    private File tempRoot;
    private File projectConfDir;
    private File projectDir;
    private ProjectServiceImpl projectService;
    private ServerModeService serverModeService;

    @BeforeEach
    public void setUp() throws Exception {
        tempRoot = Files.createTempDirectory("project-mode-guard").toFile();
        projectConfDir = new File(tempRoot, "project_conf");
        projectDir = new File(projectConfDir, "p1");
        Assertions.assertTrue(projectDir.mkdirs());

        ConfigService configService = mock(ConfigService.class);
        when(configService.getProjectConfDir()).thenReturn(projectConfDir.getAbsolutePath());
        serverModeService = mock(ServerModeService.class);
        when(serverModeService.getModeValue()).thenReturn("analysis");

        projectService = new ProjectServiceImpl();
        ReflectionTestUtils.setField(projectService, "configService", configService);
        ReflectionTestUtils.setField(projectService, "serverModeService", serverModeService);
    }

    @AfterEach
    public void tearDown() {
        deleteRecursively(tempRoot);
    }

    @Test
    public void testStoredCompatProjectIsReadOnlyInAnalysisMode() throws Exception {
        writeProjectList("compat");
        Assertions.assertEquals("compat", projectService.getProjectMode("p1"));
        Assertions.assertThrows(ConfigException.class, () -> projectService.assertProjectWritable("p1"));

        when(serverModeService.getModeValue()).thenReturn("compat");
        Assertions.assertDoesNotThrow(() -> projectService.assertProjectWritable("p1"));
    }

    @Test
    public void testStoredAnalysisProjectIsReadOnlyInCompatMode() throws Exception {
        writeProjectList("analysis");
        when(serverModeService.getModeValue()).thenReturn("compat");
        Assertions.assertThrows(ConfigException.class, () -> projectService.assertProjectWritable("p1"));
    }

    @Test
    public void testLegacyProjectInferredFromEnvDb() throws Exception {
        // project.json 无 mode，但存在兼容模式环境库注册行 → 推断为 compat
        writeProjectList(null);
        File compatConfDir = new File(projectDir, "_jacg_jar_compatibility");
        Assertions.assertTrue(compatConfDir.mkdirs());
        Files.write(new File(compatConfDir, "other_h2_db_path.properties").toPath(),
                "D:/env/jacg_h2db_env\n".getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals("compat", projectService.getProjectMode("p1"));
        Assertions.assertThrows(ConfigException.class, () -> projectService.assertProjectWritable("p1"));
    }

    @Test
    public void testLegacyProjectWithoutArtifactsIsAnalysis() throws Exception {
        writeProjectList(null);
        Assertions.assertEquals("analysis", projectService.getProjectMode("p1"));
        Assertions.assertDoesNotThrow(() -> projectService.assertProjectWritable("p1"));
    }

    private void writeProjectList(String mode) throws Exception {
        ProjectListEntity entity = new ProjectListEntity();
        ProjectListEntity.ProjectListItem item = new ProjectListEntity.ProjectListItem();
        item.setProjectId("p1");
        item.setDescription("p1");
        item.setCreateTime("2026-11-01 00:00:00");
        item.setUpdateTime("2026-11-01 00:00:00");
        item.setMode(mode);
        entity.getProjects().add(item);
        new ObjectMapper().writeValue(new File(projectConfDir, "project.json"), entity);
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