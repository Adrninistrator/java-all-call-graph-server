package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.config.GlobalConfigService;
import com.github.adrninistrator.jacgserver.config.MethodSeparatorConfig;
import com.github.adrninistrator.jacgserver.model.vo.ExecutionVO;
import com.github.adrninistrator.jacgserver.service.ExecuteService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.File;
import java.util.Arrays;
import java.util.List;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;

/**
 * execute_default_template 入口方法自定义分隔符验证（2026-11-19）
 */
public class ExecuteDefaultTemplateToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    @SuppressWarnings("unchecked")
    public void testEntryMethodsNormalized() throws Exception {
        ExecuteDefaultTemplateTool tool = new ExecuteDefaultTemplateTool();
        ExecuteService executeService = Mockito.mock(ExecuteService.class);
        ProjectService projectService = Mockito.mock(ProjectService.class);
        MethodSeparatorConfig config = new MethodSeparatorConfig();
        ReflectionTestUtils.setField(config, "configuredSeparator", "#");
        File temp = File.createTempFile("method-separator", ".properties");
        Assertions.assertTrue(temp.delete());
        GlobalConfigService globalConfigService = new GlobalConfigService();
        ReflectionTestUtils.setField(globalConfigService, "globalConfigPath", temp.getAbsolutePath());
        globalConfigService.init();
        ReflectionTestUtils.setField(config, "globalConfigService", globalConfigService);
        config.init();
        ReflectionTestUtils.setField(tool, "executeService", executeService);
        ReflectionTestUtils.setField(tool, "projectService", projectService);
        ReflectionTestUtils.setField(tool, "methodSeparatorConfig", config);

        Mockito.when(projectService.projectExists("p1")).thenReturn(true);
        ExecutionVO vo = Mockito.mock(ExecutionVO.class);
        Mockito.when(executeService.executeDefaultTemplate(eq("p1"), eq("4caller"), anyList(), isNull()))
                .thenReturn(vo);

        ObjectNode args = MAPPER.createObjectNode();
        args.put("projectId", "p1");
        args.put("direction", "4caller");
        ArrayNode entryMethods = args.putArray("entryMethods");
        entryMethods.add("com.example.Service#processOrder");
        entryMethods.add("com.example.Service:otherMethod");
        tool.handle(args);

        ArgumentCaptor<List<String>> captor = ArgumentCaptor.forClass(List.class);
        Mockito.verify(executeService).executeDefaultTemplate(eq("p1"), eq("4caller"), captor.capture(), isNull());
        Assertions.assertEquals(
                Arrays.asList("com.example.Service:processOrder", "com.example.Service:otherMethod"),
                captor.getValue());
    }
}