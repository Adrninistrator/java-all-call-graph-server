package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.MetadataService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class QueryEmptyReasonTest {

    @Mock
    private MetadataService metadataService;

    @Mock
    private ProjectService projectService;

    @Mock
    private CompatService compatService;

    @Mock
    private CompatNoDbQueryService compatNoDbQueryService;

    @InjectMocks
    private Query4CalleeTool tool;

    @Test
    void testReferencedOnlyReason() throws Exception {
        when(projectService.projectExists("p")).thenReturn(true);
        when(metadataService.query4Callee(eq("p"), eq(false), eq("lombok.Lombok"), eq("sneakyThrow"), anyInt(), anyInt()))
                .thenReturn(Collections.emptyList());
        when(metadataService.count4Callee(eq("p"), eq(false), eq("lombok.Lombok"), eq("sneakyThrow"))).thenReturn(0L);
        when(metadataService.queryUniqueClassName(eq("p"), eq(false), eq("lombok.Lombok"))).thenReturn("Lombok");
        when(metadataService.isClassDefined(eq("p"), eq(false), eq("lombok.Lombok"))).thenReturn(false);

        JsonNode args = new ObjectMapper().readTree("{\"projectId\":\"p\",\"className\":\"lombok.Lombok\",\"methodName\":\"sneakyThrow\"}");
        JsonNode result = unwrap(tool.handle(args));
        assertTrue(result.path("success").asBoolean(), result.toString());
        assertEquals("classReferencedOnly", result.path("data").path("reason").asText());
    }

    private JsonNode unwrap(JsonNode result) throws Exception {
        String text = result.path("content").get(0).path("text").asText();
        return new ObjectMapper().readTree(text);
    }
}
