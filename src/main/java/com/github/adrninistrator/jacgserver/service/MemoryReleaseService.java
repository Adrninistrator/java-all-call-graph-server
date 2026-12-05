package com.github.adrninistrator.jacgserver.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 服务内存释放（2026-11-01）。
 *
 * <p>释放无主库查询索引、H2 连接与表缓存等；不删除磁盘结果/解析产物，后续查询按需重建。
 * 供 MCP release_memory 与 Web 页面共用。
 */
@Service
public class MemoryReleaseService {

    private static final Logger logger = LoggerFactory.getLogger(MemoryReleaseService.class);

    @Autowired
    private MetadataService metadataService;

    @Autowired
    private CompatNoDbQueryService compatNoDbQueryService;

    @Autowired
    private ProjectService projectService;

    /**
     * 释放内存
     *
     * @param projectId 项目ID；为空时释放全部项目缓存
     */
    public Map<String, Object> release(String projectId) {
        long before = usedHeapMb();
        long start = System.currentTimeMillis();
        String scope;
        if (projectId == null || projectId.trim().isEmpty()) {
            compatNoDbQueryService.evictAll();
            metadataService.closeAllDbOperWrapper();
            scope = "ALL";
        } else {
            String trimmed = projectId.trim();
            if (!projectService.projectExists(trimmed)) {
                throw new IllegalArgumentException("项目不存在: " + trimmed);
            }
            metadataService.closeDbOperWrapper(trimmed);
            scope = trimmed;
        }
        // 主动触发一次 GC，便于释放已解除引用的索引/连接对象内存
        System.gc();
        long after = usedHeapMb();
        logger.info("释放内存完成: scope={}, before={}MB, after={}MB, cost={}ms", scope, before, after,
                System.currentTimeMillis() - start);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("scope", scope);
        result.put("heapUsedMbBefore", before);
        result.put("heapUsedMbAfter", after);
        result.put("releasedMb", Math.max(0, before - after));
        result.put("costMs", System.currentTimeMillis() - start);
        result.put("message", "已释放内存缓存（无主库查询索引、H2连接与表缓存）；磁盘结果与解析产物未删除，后续查询会按需重建");
        return result;
    }

    private long usedHeapMb() {
        Runtime runtime = Runtime.getRuntime();
        return (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024;
    }
}