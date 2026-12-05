package com.github.adrninistrator.jacgserver.service.impl;

import com.adrninistrator.jacg.compatibility.handler.FocusedReachabilityAnalyzer;
import com.adrninistrator.jacg.compatibility.nodb.CompatNoDbIndex;
import com.adrninistrator.jacg.compatibility.nodb.CompatNoDbQueryIndex;
import com.adrninistrator.jacg.compatibility.nodb.CompatNoDbReachabilityIndex;
import com.adrninistrator.jacg.compatibility.nodb.NoDbReachabilityDataProvider;
import com.adrninistrator.jacg.dto.compatibility.ReachabilityVerdict;
import com.adrninistrator.jacg.dto.compatibility.UsagePointReachability;
import com.adrninistrator.jacg.util.JACGClassMethodUtil;
import com.github.adrninistrator.jacgserver.config.GlobalConfigService;
import com.github.adrninistrator.jacgserver.config.InstanceIdService;
import com.github.adrninistrator.jacgserver.mcp.McpResultFields;
import com.github.adrninistrator.jacgserver.model.dto.CallerRow;
import com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService;
import com.github.adrninistrator.jacgserver.service.CompatService;
import com.github.adrninistrator.jacgserver.service.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 无主库方法级检查结果查询实现（2026-11-01）。
 *
 * <p>数据源为无主库检查保留的解析产物目录（项目目录下 compat_nodb_parse_path.txt 指向），
 * 首次查询时构建内存索引并按项目缓存（最多 2 个项目），不写完整方法级主库。
 */
@Service
public class CompatNoDbQueryServiceImpl implements CompatNoDbQueryService {

    private static final Logger logger = LoggerFactory.getLogger(CompatNoDbQueryServiceImpl.class);

    // 与 CompatServiceImpl 中的常量保持一致（解析产物根目录/指针文件名，按实例隔离）
    private static final String NODB_PARSE_ROOT_DIR_NAME = "_jacg_o_nodb_parse";
    private static final String NODB_PARSE_POINTER_FILE_PREFIX = "compat_nodb_parse_path_";
    private static final String NODB_PARSE_POINTER_FILE_SUFFIX = ".txt";

    // 同时缓存的索引项目数（每个索引约 1–2GB 堆，避免无限增长；可通过配置调整）
    @Value("${jacgserver.nodb.query.cache.projects:2}")
    private int maxCachedProjects = 2;

    // 构建内存索引所需的最小堆（低于该值时明确报错，避免 OOM）
    private static final long MIN_HEAP_BYTES = 2L * 1024 * 1024 * 1024;

    @Autowired
    private ConfigService configService;

    // 全局参数（页面可修改的缓存项目数）；直接实例化（测试）时为 null，回退 @Value
    @Autowired(required = false)
    private GlobalConfigService globalConfigService;

    // 延迟注入：MetadataService → 本服务 → CompatService → ProjectService → MetadataService 存在依赖环，
// CompatService 仅用于解析环境库路径（无状态），用 @Lazy 代理打破循环
    @Lazy
    @Autowired
    private CompatService compatService;

    // 实例标识（与检查侧一致，多实例共享输出根目录时隔离）；直接实例化（测试）时回退 default
    @Autowired(required = false)
    private InstanceIdService instanceIdService;

    private String noDbPointerFileName() {
        String instanceId = instanceIdService != null ? instanceIdService.getInstanceId() : InstanceIdService.DEFAULT_INSTANCE_ID;
        return NODB_PARSE_POINTER_FILE_PREFIX + instanceId + NODB_PARSE_POINTER_FILE_SUFFIX;
    }

    private final Map<String, Holder> holderCache = Collections.synchronizedMap(
            new LinkedHashMap<String, Holder>(4, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Holder> eldest) {
                    return size() > getMaxCachedProjects();
                }
            });

    private final ConcurrentHashMap<String, Object> buildLocks = new ConcurrentHashMap<>();

    // 方法级可达性索引（D10 up 方向；按项目缓存）
    private final ConcurrentHashMap<String, CompatNoDbReachabilityIndex> reachabilityIndexCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> reachabilityLocks = new ConcurrentHashMap<>();

    @Override
    public int getMaxCachedProjects() {
        if (globalConfigService == null) {
            return Math.max(1, maxCachedProjects);
        }
        return Math.max(1, globalConfigService.getInt(GlobalConfigService.KEY_NODB_CACHE_PROJECTS, maxCachedProjects));
    }

    @Override
    public boolean isAvailable(String projectId) {
        return resolveParserDir(projectId) != null;
    }

    @Override
    public List<CallerRow> query4Callee(String projectId, String className, String methodName, int offset, int limit) {
        Holder holder = getOrLoad(projectId);
        return toRows(queryIndex(holder).queryCallers(className, methodName, offset, limit));
    }

    @Override
    public long count4Callee(String projectId, String className, String methodName) {
        Holder holder = getOrLoad(projectId);
        return queryIndex(holder).countCallers(className, methodName);
    }

    @Override
    public List<CallerRow> query4Caller(String projectId, String className, String methodName, int offset, int limit) {
        Holder holder = getOrLoad(projectId);
        return toRows(queryIndex(holder).queryCallees(className, methodName, offset, limit));
    }

    @Override
    public long count4Caller(String projectId, String className, String methodName) {
        Holder holder = getOrLoad(projectId);
        return queryIndex(holder).countCallees(className, methodName);
    }

    @Override
    public List<Map<String, Object>> queryMethod(String projectId, String className, String methodName, boolean includeNotInJar) {
        Holder holder = getOrLoad(projectId);
        String uniqueClassName = holder.index.queryUniqueClassName(className);
        List<Map<String, Object>> result = new ArrayList<>();
        if (uniqueClassName != null) {
            for (String info : holder.index.getParsedMethodInfoSet(className, methodName)) {
                result.add(buildMethodRow(true, uniqueClassName, info));
            }
        }
        if (includeNotInJar) {
            String uniqueForRow = uniqueClassName == null ? "" : uniqueClassName;
            for (String info : queryIndex(holder).queryExternalMethodInfo(className, methodName)) {
                result.add(buildExternalMethodRow(uniqueForRow, info));
            }
        }
        return result;
    }

    @Override
    public long countMethod(String projectId, String className, String methodName, boolean includeNotInJar) {
        Holder holder = getOrLoad(projectId);
        Set<String> parsed = holder.index.getParsedMethodInfoSet(className, methodName);
        long total = parsed.size();
        if (includeNotInJar) {
            total += queryIndex(holder).queryExternalMethodInfo(className, methodName).size();
        }
        return total;
    }

    @Override
    public String queryUniqueClassName(String projectId, String className) {
        return getOrLoad(projectId).index.queryUniqueClassName(className);
    }

    @Override
    public boolean isClassDefined(String projectId, String className) {
        return getOrLoad(projectId).index.isClassDefined(className);
    }

    @Override
    public boolean isClassReferenced(String projectId, String className) {
        return getOrLoad(projectId).index.isClassReferenced(className);
    }

    @Override
    public Map<String, Object> analyzeMethodReachability(String projectId, String className, String methodName, int maxDepth) {
        Holder holder = getOrLoad(projectId);
        String uniqueClassName = holder.index.queryUniqueClassName(className);
        Map<String, Object> result = new LinkedHashMap<>();
        if (uniqueClassName == null) {
            result.put("reachability", ReachabilityVerdict.VERDICT_INCONCLUSIVE);
            result.put("stopReason", "missing-node");
            result.put("rootMethod", className + ":" + methodName);
            result.put("path", Collections.emptyList());
            return result;
        }
        Set<String> methodInfoSet = holder.index.getParsedMethodInfoSet(className, methodName);
        if (methodInfoSet.isEmpty()) {
            result.put("reachability", ReachabilityVerdict.VERDICT_INCONCLUSIVE);
            result.put("stopReason", "missing-method");
            result.put("rootMethod", uniqueClassName + ":" + methodName);
            result.put("path", Collections.emptyList());
            return result;
        }
        try {
            CompatNoDbReachabilityIndex reachabilityIndex = getOrLoadReachabilityIndex(projectId, holder.parserDir);
            FocusedReachabilityAnalyzer analyzer = new FocusedReachabilityAnalyzer(
                    new NoDbReachabilityDataProvider(reachabilityIndex), null, maxDepth);
            List<UsagePointReachability> usagePointList = new ArrayList<>();
            UsagePointReachability best = null;
            for (String methodInfo : methodInfoSet) {
                int sep = methodInfo.lastIndexOf('|');
                String fullMethod = sep >= 0 ? methodInfo.substring(0, sep) : methodInfo;
                UsagePointReachability current = analyzer.analyzeMethod(fullMethod);
                if (current == null) {
                    continue;
                }
                usagePointList.add(current);
                if (best == null || genEndTypeRank(current.getEndType()) > genEndTypeRank(best.getEndType())) {
                    best = current;
                }
            }
            if (best == null) {
                result.put("reachability", ReachabilityVerdict.VERDICT_INCONCLUSIVE);
                result.put("stopReason", "missing-method");
                result.put("rootMethod", uniqueClassName + ":" + methodName);
                result.put("path", Collections.emptyList());
                return result;
            }
            // 与 focused_db_report 共用同一聚合口径（框架入口 > 应用入口 > 深度耗尽 > 零调用方）
            String verdict = ReachabilityVerdict.aggregateVerdict(usagePointList);
            result.put("rootMethod", best.getUsageMethod());
            result.put("reachability", verdict);
            result.put("stopReason", genStopReason(verdict));
            result.put("endType", best.getEndType());
            result.put("endMethod", best.getEndMethod());
            result.put("endEvidence", best.getEndEvidence());
            result.put("pathDepth", best.getPathDepth());
            result.put("path", best.getPath());
            return result;
        } catch (Exception e) {
            logger.warn("构建无主库可达性索引失败: projectId={}", projectId, e);
            result.put("reachability", ReachabilityVerdict.VERDICT_INCONCLUSIVE);
            result.put("stopReason", "queryError");
            result.put("rootMethod", uniqueClassName + ":" + methodName);
            result.put("path", Collections.emptyList());
            result.put("note", "构建可达性索引失败: " + e.getMessage());
            return result;
        }
    }

    private CompatNoDbReachabilityIndex getOrLoadReachabilityIndex(String projectId, File parserDir) throws Exception {
        CompatNoDbReachabilityIndex cached = reachabilityIndexCache.get(projectId);
        if (cached != null) {
            return cached;
        }
        Object lock = reachabilityLocks.computeIfAbsent(projectId, k -> new Object());
        synchronized (lock) {
            cached = reachabilityIndexCache.get(projectId);
            if (cached != null) {
                return cached;
            }
            long start = System.currentTimeMillis();
            CompatNoDbReachabilityIndex index = new CompatNoDbReachabilityIndex(parserDir);
            index.load();
            reachabilityIndexCache.put(projectId, index);
            logger.info("无主库可达性索引构建完成: projectId={}, 耗时={}ms", projectId, System.currentTimeMillis() - start);
            return index;
        }
    }

    // 用于选择返回明细（终点方法/路径）的最佳使用点，顺序与 ReachabilityVerdict.aggregateVerdict 一致
    private int genEndTypeRank(String endType) {
        if (UsagePointReachability.END_TYPE_FRAMEWORK.equals(endType)) {
            return 4;
        }
        if (UsagePointReachability.END_TYPE_APP.equals(endType)) {
            return 3;
        }
        if (UsagePointReachability.END_TYPE_KNOWN_IMPACT.equals(endType)) {
            return 2;
        }
        if (endType == null || UsagePointReachability.END_TYPE_DEPTH_EXHAUSTED.equals(endType)) {
            return 1;
        }
        if (UsagePointReachability.END_TYPE_NO_CALLER.equals(endType)) {
            return 0;
        }
        return 1;
    }

    // 聚合结论 -> stopReason（query_call_chain 契约）
    private String genStopReason(String verdict) {
        if (ReachabilityVerdict.VERDICT_REACHABLE_FRAMEWORK.equals(verdict)) {
            return "framework-entry";
        }
        if (ReachabilityVerdict.VERDICT_REACHABLE_APP.equals(verdict)) {
            return "app-entry";
        }
        if (ReachabilityVerdict.VERDICT_STATIC_UNREACHABLE.equals(verdict)) {
            return "zero-callers";
        }
        if (ReachabilityVerdict.VERDICT_KNOWN_IMPACT.equals(verdict)) {
            return "known-impact";
        }
        return "depth-limit";
    }

    /**
     * 项目是否正在执行兼容性检查（检查会重建解析产物，期间禁止构建查询索引）
     */
    private void checkCompatCheckRunning(String projectId) {
        if (compatService.isCompatCheckRunning(projectId)) {
            throw new IllegalArgumentException("项目正在执行兼容性检查，请稍后重试（检查期间会重建无主库解析产物）: " + projectId);
        }
    }

    @Override
    public void putIndex(String projectId, String pointerContent, File parserDir,
                         CompatNoDbIndex index, CompatNoDbQueryIndex queryIndex) {
        if (projectId == null || index == null || queryIndex == null) {
            return;
        }
        Object lock = buildLocks.computeIfAbsent(projectId, k -> new Object());
        synchronized (lock) {
            holderCache.put(projectId, new Holder(pointerContent == null ? "" : pointerContent, parserDir,
                    index, queryIndex));
            // 解析产物已更新：使可达性索引缓存失效，避免 query_call_chain 返回上一次检查的结果
            reachabilityIndexCache.remove(projectId);
            reachabilityLocks.remove(projectId);
            logger.info("无主库查询索引已由检查阶段注入缓存: projectId={}, parseDir={}", projectId,
                    parserDir == null ? "" : parserDir.getAbsolutePath());
        }
    }

    @Override
    public Map<String, Object> getStatus(String projectId) {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("projectId", projectId);
        status.put("instanceId", instanceIdService != null
                ? instanceIdService.getInstanceId() : InstanceIdService.DEFAULT_INSTANCE_ID);
        boolean checkRunning = compatService != null && compatService.isCompatCheckRunning(projectId);
        status.put("checkRunning", checkRunning);

        File parserDir = resolveParserDir(projectId);
        status.put("available", parserDir != null);
        status.put("pointerFile", parserDir == null ? "" : new File(
                new File(configService.getProjectConfDir(), projectId), noDbPointerFileName()).getAbsolutePath());
        status.put("parseDir", parserDir == null ? "" : parserDir.getAbsolutePath());
        status.put("parseSizeMb", parserDir == null ? 0L : genDirSize(parserDir.getParentFile()) / 1024 / 1024);

        Holder holder = holderCache.get(projectId);
        status.put("cached", holder != null);
        status.put("queryIndexBuilt", holder != null && holder.queryIndex != null && holder.queryIndex.isBuilt());
        status.put("cacheProjects", getMaxCachedProjects());

        Runtime runtime = Runtime.getRuntime();
        status.put("heapMaxMb", runtime.maxMemory() / 1024 / 1024);
        status.put("heapUsedMb", (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024);
        return status;
    }

    private long genDirSize(File dir) {
        if (dir == null || !dir.exists()) {
            return 0;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return 0;
        }
        long size = 0;
        for (File file : files) {
            size += file.isDirectory() ? genDirSize(file) : file.length();
        }
        return size;
    }

    @Override
    public void evict(String projectId) {
        holderCache.remove(projectId);
        buildLocks.remove(projectId);
        reachabilityIndexCache.remove(projectId);
        reachabilityLocks.remove(projectId);
    }

    @Override
    public void evictAll() {
        int projectNum = holderCache.size();
        holderCache.clear();
        buildLocks.clear();
        reachabilityIndexCache.clear();
        reachabilityLocks.clear();
        logger.info("已释放全部无主库查询索引缓存: 项目数={}", projectNum);
    }

    /**
     * 获取（必要时构建）项目索引
     */
    private Holder getOrLoad(String projectId) {
        File parserDir = resolveParserDir(projectId);
        if (parserDir == null) {
            throw new IllegalArgumentException("项目没有可用的无主库方法级解析产物，请先通过 compat_gen_analysis_pack 传 methodLevelCheck=true 执行方法级检查");
        }
        String pointerContent = readPointerContent(projectId);
        String cacheKey = projectId;
        Holder cached = holderCache.get(cacheKey);
        if (cached != null && cached.pointerContent.equals(pointerContent)) {
            return cached;
        }
        Object lock = buildLocks.computeIfAbsent(cacheKey, k -> new Object());
        synchronized (lock) {
            cached = holderCache.get(cacheKey);
            if (cached != null && cached.pointerContent.equals(pointerContent)) {
                return cached;
            }
            checkCompatCheckRunning(projectId);
            checkHeap(projectId);
            long start = System.currentTimeMillis();
            try {
                String envDbPath = compatService.resolveCompatEnvDbPath(projectId);
                if (envDbPath == null) {
                    logger.warn("无主库查询索引未找到兼容模式JDK环境库，JDK方法解析可能不完整: projectId={}", projectId);
                }
                // 查询模式不需要项目类范围表达式/追溯深度/关注范围表达式
                CompatNoDbIndex index = new CompatNoDbIndex(parserDir, envDbPath == null ? null : new File(envDbPath),
                        Integer.MAX_VALUE, null, true);
                index.load();
                Holder holder = new Holder(pointerContent, parserDir, index);
                holderCache.put(cacheKey, holder);
                // 解析产物指针变化会重建 holder，同样需要使可达性索引失效
                reachabilityIndexCache.remove(projectId);
                logger.info("无主库查询索引加载完成: projectId={}, parseDir={}, duration={}ms",
                        projectId, parserDir.getAbsolutePath(), System.currentTimeMillis() - start);
                return holder;
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalArgumentException("构建无主库查询索引失败: " + e.getMessage(), e);
            }
        }
    }

    /**
     * 构建（必要时）调用关系 CSR 索引
     */
    private CompatNoDbQueryIndex queryIndex(Holder holder) {
        synchronized (holder) {
            if (holder.queryIndex != null) {
                return holder.queryIndex;
            }
            long start = System.currentTimeMillis();
            CompatNoDbQueryIndex queryIndex = new CompatNoDbQueryIndex(holder.index);
            try {
                queryIndex.build(holder.parserDir);
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalArgumentException("构建无主库调用关系索引失败: " + e.getMessage(), e);
            }
            holder.queryIndex = queryIndex;
            logger.info("无主库调用关系索引构建完成: parseDir={}, duration={}ms",
                    holder.parserDir.getAbsolutePath(), System.currentTimeMillis() - start);
            return queryIndex;
        }
    }

    private void checkHeap(String projectId) {
        long maxHeap = Runtime.getRuntime().maxMemory();
        if (maxHeap < MIN_HEAP_BYTES) {
            throw new IllegalArgumentException("无主库查询索引需要约 2GB 堆，当前最大堆为 " + (maxHeap / 1024 / 1024)
                    + "MB（projectId=" + projectId + "），请使用 compat 模式启动（默认 -Xmx4096m）后重试");
        }
    }

    /**
     * 读取解析产物指针（不存在/失效返回 null）
     */
    private File resolveParserDir(String projectId) {
        File projectDir = new File(configService.getProjectConfDir(), projectId);
        File pointerFile = new File(projectDir, noDbPointerFileName());
        if (!pointerFile.isFile()) {
            return null;
        }
        try {
            List<String> lines = Files.readAllLines(pointerFile.toPath(), StandardCharsets.UTF_8);
            if (lines.isEmpty() || lines.get(0).trim().isEmpty()) {
                return null;
            }
            File parserDir = new File(lines.get(0).trim());
            return new File(parserDir, "method_call.txt").isFile() ? parserDir : null;
        } catch (Exception e) {
            logger.warn("读取无主库解析产物指针失败: projectId={}, file={}", projectId, pointerFile.getAbsolutePath(), e);
            return null;
        }
    }

    private String readPointerContent(String projectId) {
        File pointerFile = new File(new File(configService.getProjectConfDir(), projectId), noDbPointerFileName());
        if (!pointerFile.isFile()) {
            return "";
        }
        try {
            return new String(Files.readAllBytes(pointerFile.toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    private List<CallerRow> toRows(List<CompatNoDbQueryIndex.CompatCallRecord> records) {
        List<CallerRow> result = new ArrayList<>(records.size());
        for (CompatNoDbQueryIndex.CompatCallRecord record : records) {
            CallerRow row = new CallerRow();
            row.setCallerFullMethod(record.getCallerFullMethod());
            row.setCalleeFullMethod(record.getCalleeFullMethod());
            row.setCallerMethodHash(record.getCallerMethodHash());
            row.setCalleeMethodHash(record.getCalleeMethodHash());
            row.setCallerLineNumber(record.getLineNumber());
            row.setCallType(record.getCallType());
            row.setCalleeObjType(record.getCalleeObjType());
            row.setActualReturnType(record.getActualReturnType());
            result.add(row);
        }
        return result;
    }

    /**
     * 组装单条方法记录（字段与 MetadataServiceImpl.buildMethodRow 一致）
     */
    private Map<String, Object> buildMethodRow(boolean inParsedJar, String uniqueClassName, String info) {
        int sep = info.lastIndexOf('|');
        String fullMethod = sep >= 0 ? info.substring(0, sep) : info;
        String returnType = sep >= 0 ? info.substring(sep + 1) : "";
        String methodHash = "";
        if (!returnType.isEmpty()) {
            String hash = JACGClassMethodUtil.genMethodHashWithLen(fullMethod, returnType);
            methodHash = hash == null ? "" : hash;
        }

        Map<String, Object> row = new HashMap<>();
        row.put(McpResultFields.UNIQUE_CLASS_NAME, uniqueClassName);
        row.put(McpResultFields.FULL_CLASS_NAME, parseClassName(fullMethod));
        row.put(McpResultFields.METHOD_NAME, parseMethodName(fullMethod));
        row.put(McpResultFields.METHOD_ARGS, parseArgs(fullMethod));
        row.put(McpResultFields.FULL_METHOD, fullMethod);
        row.put(McpResultFields.RETURN_TYPE, returnType);
        row.put(McpResultFields.METHOD_HASH, methodHash);
        row.put(McpResultFields.IN_PARSED_JAR, inParsedJar);
        return row;
    }

    /**
     * 组装外部库方法记录（编码：完整方法|实际返回类型|方法HASH）
     */
    private Map<String, Object> buildExternalMethodRow(String uniqueClassName, String info) {
        int hashSep = info.lastIndexOf('|');
        int typeSep = hashSep > 0 ? info.lastIndexOf('|', hashSep - 1) : -1;
        String fullMethod = typeSep > 0 ? info.substring(0, typeSep) : info;
        String returnType = typeSep > 0 ? info.substring(typeSep + 1, hashSep) : "";
        String methodHash = hashSep > 0 ? info.substring(hashSep + 1) : "";

        Map<String, Object> row = new HashMap<>();
        row.put(McpResultFields.UNIQUE_CLASS_NAME, uniqueClassName);
        row.put(McpResultFields.FULL_CLASS_NAME, parseClassName(fullMethod));
        row.put(McpResultFields.METHOD_NAME, parseMethodName(fullMethod));
        row.put(McpResultFields.METHOD_ARGS, parseArgs(fullMethod));
        row.put(McpResultFields.FULL_METHOD, fullMethod);
        row.put(McpResultFields.RETURN_TYPE, returnType);
        row.put(McpResultFields.METHOD_HASH, methodHash);
        row.put(McpResultFields.IN_PARSED_JAR, false);
        return row;
    }

    private String parseClassName(String fullMethod) {
        int colon = fullMethod.indexOf(':');
        return colon > 0 ? fullMethod.substring(0, colon) : fullMethod;
    }

    private String parseMethodName(String fullMethod) {
        int colon = fullMethod.indexOf(':');
        int paren = fullMethod.indexOf('(', colon + 1);
        if (colon <= 0) {
            return fullMethod;
        }
        return paren > colon ? fullMethod.substring(colon + 1, paren) : fullMethod.substring(colon + 1);
    }

    private List<String> parseArgs(String fullMethod) {
        List<String> args = new ArrayList<>();
        int lp = fullMethod.indexOf('(');
        int rp = fullMethod.lastIndexOf(')');
        if (lp < 0 || rp <= lp) {
            return args;
        }
        String argsStr = fullMethod.substring(lp + 1, rp).trim();
        if (argsStr.isEmpty()) {
            return args;
        }
        for (String arg : argsStr.split(",")) {
            String value = arg.trim();
            if (!value.isEmpty()) {
                args.add(value);
            }
        }
        return args;
    }

    /**
     * 按项目缓存的内存索引
     */
    private static class Holder {
        private final String pointerContent;
        private final File parserDir;
        private final CompatNoDbIndex index;
        private CompatNoDbQueryIndex queryIndex;

        private Holder(String pointerContent, File parserDir, CompatNoDbIndex index) {
            this(pointerContent, parserDir, index, null);
        }

        private Holder(String pointerContent, File parserDir, CompatNoDbIndex index, CompatNoDbQueryIndex queryIndex) {
            this.pointerContent = pointerContent;
            this.parserDir = parserDir;
            this.index = index;
            this.queryIndex = queryIndex;
        }
    }
}