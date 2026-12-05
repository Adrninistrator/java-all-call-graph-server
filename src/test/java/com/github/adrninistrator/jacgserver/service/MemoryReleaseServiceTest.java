package com.github.adrninistrator.jacgserver.service;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 内存释放服务验证：单项目/全部项目的缓存释放与失效项目处理。
 */
public class MemoryReleaseServiceTest {

    @Test
    public void testReleaseOneProject() {
        MetadataService metadataService = mock(MetadataService.class);
        CompatNoDbQueryService compatNoDbQueryService = mock(CompatNoDbQueryService.class);
        ProjectService projectService = mock(ProjectService.class);
        when(projectService.projectExists("p1")).thenReturn(true);

        MemoryReleaseService service = newService(metadataService, compatNoDbQueryService, projectService);
        Map<String, Object> result = service.release("p1");

        Assertions.assertEquals("p1", result.get("scope"));
        verify(metadataService).closeDbOperWrapper("p1");
        verify(compatNoDbQueryService, never()).evictAll();
        verify(metadataService, never()).closeAllDbOperWrapper();
    }

    @Test
    public void testReleaseAll() {
        MetadataService metadataService = mock(MetadataService.class);
        CompatNoDbQueryService compatNoDbQueryService = mock(CompatNoDbQueryService.class);
        ProjectService projectService = mock(ProjectService.class);

        MemoryReleaseService service = newService(metadataService, compatNoDbQueryService, projectService);
        Map<String, Object> result = service.release(null);

        Assertions.assertEquals("ALL", result.get("scope"));
        verify(metadataService).closeAllDbOperWrapper();
        verify(compatNoDbQueryService).evictAll();
    }

    @Test
    public void testReleaseMissingProject() {
        MetadataService metadataService = mock(MetadataService.class);
        CompatNoDbQueryService compatNoDbQueryService = mock(CompatNoDbQueryService.class);
        ProjectService projectService = mock(ProjectService.class);
        when(projectService.projectExists("missing")).thenReturn(false);

        MemoryReleaseService service = newService(metadataService, compatNoDbQueryService, projectService);
        Assertions.assertThrows(IllegalArgumentException.class, () -> service.release("missing"));
        verify(metadataService, never()).closeDbOperWrapper("missing");
    }

    private MemoryReleaseService newService(MetadataService metadataService, CompatNoDbQueryService compatNoDbQueryService,
                                            ProjectService projectService) {
        MemoryReleaseService service = new MemoryReleaseService();
        ReflectionTestUtils.setField(service, "metadataService", metadataService);
        ReflectionTestUtils.setField(service, "compatNoDbQueryService", compatNoDbQueryService);
        ReflectionTestUtils.setField(service, "projectService", projectService);
        return service;
    }
}