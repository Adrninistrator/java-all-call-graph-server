package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.adrninistrator.jacgserver.model.vo.CompatUnpackResultVO;
import com.github.adrninistrator.jacgserver.service.CompatService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * unpack_compat_input 工具参数与透传测试（2026-11-11）
 */
@ExtendWith(MockitoExtension.class)
public class UnpackCompatInputToolTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Mock
    private CompatService compatService;

    @InjectMocks
    private UnpackCompatInputTool tool;

    @Test
    public void testMissingArchivePath() {
        JsonNode result = tool.handle(MAPPER.createObjectNode());
        Assertions.assertTrue(result.toString().contains("archivePath"), result.toString());
        verifyNoInteractions(compatService);
    }

    @Test
    public void testUnpackPassedThrough() {
        CompatUnpackResultVO vo = new CompatUnpackResultVO();
        vo.setUnpackDir("/out/_jacg_unpack/app_1");
        vo.setSuggestedJarPaths(Collections.singletonList("/out/_jacg_unpack/app_1/apps"));
        when(compatService.unpackCompatInput("p1", "/tmp/app.tar.gz", "/out/_jacg_unpack/custom", null))
                .thenReturn(vo);

        ObjectNode args = MAPPER.createObjectNode();
        args.put("archivePath", "/tmp/app.tar.gz");
        args.put("projectId", "p1");
        args.put("unpackDir", "/out/_jacg_unpack/custom");
        JsonNode result = tool.handle(args);

        verify(compatService).unpackCompatInput("p1", "/tmp/app.tar.gz", "/out/_jacg_unpack/custom", null);
        Assertions.assertTrue(result.toString().contains("_jacg_unpack"), result.toString());
    }
}