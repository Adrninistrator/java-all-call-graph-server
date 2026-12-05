package com.github.adrninistrator.jacgserver.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.adrninistrator.jacgserver.enums.McpParamEnum;
import com.github.adrninistrator.jacgserver.enums.McpToolEnum;
import com.github.adrninistrator.jacgserver.mcp.McpMessages;
import com.github.adrninistrator.jacgserver.mcp.McpToolDefinition;
import com.github.adrninistrator.jacgserver.mcp.McpToolHandler;
import com.github.adrninistrator.jacgserver.mcp.McpToolHelper;
import com.github.adrninistrator.jacgserver.model.dto.CallerRow;
import com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService;
import com.github.adrninistrator.jacgserver.service.MetadataService;
import com.github.adrninistrator.jacgserver.service.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 多跳调用链 / 可达性查询（D10 MVP）。
 *
 * <p>从指定方法沿调用图向上（up，查谁调用）或向下（down，查调用了谁）遍历，
 * 返回路径、可达性结论与停止原因。复用 query_4callee/query_4caller 的方法级内存索引或完整主库。
 *
 * <p>MVP 限制：暂不做接口/SPI 多态展开；遇到缺方法节点/深度耗尽返回 INCONCLUSIVE。
 */
@Component
public class QueryCallChainTool implements McpToolHandler {

    @Autowired
    private MetadataService metadataService;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private CompatNoDbQueryService compatNoDbQueryService;

    @Override
    public McpToolDefinition getDefinition() {
        return new McpToolDefinition(McpToolEnum.QUERY_CALL_CHAIN,
                "多跳调用链/可达性查询：从指定方法沿调用图向上（up）或向下（down）遍历，"
                        + "返回路径、可达性结论与停止原因。复用 query_4callee/query_4caller 的方法级索引；"
                        + "methodLevelDb=true 时使用无主库内存索引或完整方法级主库。"
                        + "MVP 暂不做接口/SPI 多态展开，缺方法节点返回 INCONCLUSIVE。")
                .addProperty(McpParamEnum.PROJECT_ID, "string", "项目ID", true)
                .addProperty(McpParamEnum.CLASS_NAME, "string", "起始类名（简单类名或完整类名）", true)
                .addProperty(McpParamEnum.METHOD_NAME, "string", "起始方法名（构造方法用 <init>）", true)
                .addProperty(McpParamEnum.DIRECTION, "string", "方向：up=向上查调用方（默认），down=向下查被调用方", false)
                .addProperty(McpParamEnum.DEPTH_LIMIT, "integer", "最大遍历深度（默认20，范围1-50）", false)
                .addProperty(McpParamEnum.LIMIT, "integer", "最大返回路径数（默认20，范围1-100）", false)
                .addProperty(McpParamEnum.METHOD_LEVEL_DB, "boolean",
                        "是否使用方法级索引（默认true；兼容性检查项目建议传true）", false);
    }

    @Override
    public JsonNode handle(JsonNode arguments) {
        String projectId = McpToolHelper.getStringArg(arguments, McpParamEnum.PROJECT_ID);
        String className = McpToolHelper.getStringArg(arguments, McpParamEnum.CLASS_NAME);
        String methodName = McpToolHelper.getStringArg(arguments, McpParamEnum.METHOD_NAME);
        if (projectId == null || projectId.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_ID_EMPTY);
        }
        if (className == null || className.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.CLASS_NAME_EMPTY);
        }
        if (methodName == null || methodName.trim().isEmpty()) {
            return McpToolHelper.createOperationFailResult(McpMessages.METHOD_NAME_EMPTY);
        }
        if (!projectService.projectExists(projectId)) {
            return McpToolHelper.createOperationFailResult(McpMessages.PROJECT_NOT_FOUND + projectId);
        }
        String direction = McpToolHelper.getStringArg(arguments, McpParamEnum.DIRECTION);
        direction = direction == null || direction.trim().isEmpty() ? "up" : direction.trim().toLowerCase();
        if (!"up".equals(direction) && !"down".equals(direction)) {
            return McpToolHelper.createOperationFailResult("direction 参数非法，可选值：up、down");
        }
        Long depthArg = McpToolHelper.getLongArg(arguments, McpParamEnum.DEPTH_LIMIT);
        int maxDepth = depthArg == null ? 20 : Math.max(1, Math.min(50, depthArg.intValue()));
        Long limitArg = McpToolHelper.getLongArg(arguments, McpParamEnum.LIMIT);
        int maxPaths = limitArg == null ? 20 : Math.max(1, Math.min(100, limitArg.intValue()));
        Boolean methodLevelArg = McpToolHelper.getBooleanArg(arguments, McpParamEnum.METHOD_LEVEL_DB);
        boolean methodLevelDb = methodLevelArg == null || methodLevelArg;

        try {
            // up 方向且无主库索引可用：复用 FocusedReachabilityAnalyzer，给出框架入口/应用入口/零调用方/深度耗尽
            if ("up".equals(direction) && methodLevelDb && compatNoDbQueryService.isAvailable(projectId)) {
                Map<String, Object> reachabilityResult = compatNoDbQueryService.analyzeMethodReachability(
                        projectId, className, methodName, maxDepth);
                unifyReachabilityResult(reachabilityResult, direction);
                return McpToolHelper.createDataJsonResult(reachabilityResult);
            }
            String uniqueClassName = metadataService.queryUniqueClassName(projectId, methodLevelDb, className);
            if (uniqueClassName == null) {
                return McpToolHelper.createDataJsonResult(buildResult(className + ":" + methodName, direction,
                        "INCONCLUSIVE", "missing-node", 0, new ArrayList<>(), false,
                        "起始类未参与分析/不存在"));
            }
            if (!metadataService.isClassDefined(projectId, methodLevelDb, className)) {
                return McpToolHelper.createDataJsonResult(buildResult(className + ":" + methodName, direction,
                        "INCONCLUSIVE", "missing-node", 0, new ArrayList<>(), false,
                        "起始类仅出现在 class_reference 中，未定义，无法判定调用链"));
            }
            String rootFullMethod = uniqueClassName + ":" + methodName;
            Deque<Node> queue = new ArrayDeque<>();
            Set<String> visited = new HashSet<>();
            List<String> rootPath = new ArrayList<>();
            rootPath.add(rootFullMethod);
            queue.add(new Node(uniqueClassName, methodName, rootFullMethod, false, rootPath));
            visited.add(key(rootFullMethod));
            List<List<String>> paths = new ArrayList<>();
            String stopReason = "no-path";
            boolean truncated = false;
            boolean rootHadCallers = false;
            while (!queue.isEmpty()) {
                Node node = queue.poll();
                // path 包含根节点，边数 = path.size() - 1；maxDepth 表示最多遍历几跳
                if (node.path.size() - 1 >= maxDepth) {
                    stopReason = "depth-limit";
                    truncated = true;
                    continue;
                }
                List<CallerRow> rows = "up".equals(direction)
                        ? metadataService.query4Callee(projectId, methodLevelDb, node.className, node.methodName, 0, 100)
                        : metadataService.query4Caller(projectId, methodLevelDb, node.className, node.methodName, 0, 100);
                if (rows == null || rows.isEmpty()) {
                    // path 始终包含根节点，size==1 表示当前就是起始方法
                    if (node.path.size() == 1) {
                        stopReason = "zero-callers";
                    }
                    continue;
                }
                rootHadCallers = true;
                for (CallerRow row : rows) {
                    // 查询按“方法名”匹配，会返回同名重载的边；已知当前节点完整方法时按完整方法过滤
                    String edgeFullMethod = "up".equals(direction) ? row.getCalleeFullMethod() : row.getCallerFullMethod();
                    if (node.exact && edgeFullMethod != null && !edgeFullMethod.equals(node.fullMethod)) {
                        continue;
                    }
                    String nextFullMethod = "up".equals(direction) ? row.getCallerFullMethod() : row.getCalleeFullMethod();
                    String[] parsed = parseMethod(nextFullMethod);
                    if (parsed == null) {
                        continue;
                    }
                    List<String> nextPath = new ArrayList<>(node.path);
                    nextPath.add(nextFullMethod);
                    if (paths.size() >= maxPaths) {
                        truncated = true;
                        break;
                    }
                    paths.add(nextPath);
                    if (visited.add(key(nextFullMethod))) {
                        queue.add(new Node(parsed[0], parsed[1], parsed[2], true, nextPath));
                    }
                }
                if (truncated) {
                    break;
                }
            }
            // 根方法无任何调用边时，再区分“方法不存在”与“方法存在但无调用方”
            if (paths.isEmpty() && !rootHadCallers) {
                // includeNotInJar=false：避免触发 nodb 外部方法信息全量构建（大项目实测约 45s）
                List<?> startMethods = metadataService.queryMethod(projectId, methodLevelDb, className, methodName, false);
                if (startMethods == null || startMethods.isEmpty()) {
                    return McpToolHelper.createDataJsonResult(buildResult(rootFullMethod, direction,
                            "INCONCLUSIVE", "missing-method", 0, new ArrayList<>(), false,
                            "起始类已定义，但未找到该方法（方法名或参数可能不正确）"));
                }
            }
            String reachability;
            if (!paths.isEmpty()) {
                reachability = "REACHABLE_APP";
            } else if (rootHadCallers) {
                reachability = "INCONCLUSIVE";
            } else {
                // up：没有任何调用方 = 静态不可达；down：没有被调用方只说明是叶子方法，不能判定“不可达”
                reachability = "up".equals(direction) ? "STATIC_UNREACHABLE" : "INCONCLUSIVE";
            }
            if (!paths.isEmpty()) {
                // 命中路径即 paths-found；达到路径上限/深度限制时由 truncated 标记，不能回落到 no-path
                stopReason = "paths-found";
            } else if (rootHadCallers) {
                stopReason = "depth-limit";
            }
            return McpToolHelper.createDataJsonResult(buildResult(rootFullMethod, direction, reachability, stopReason,
                    paths.size(), paths, truncated,
                    "MVP：未做接口/SPI 多态展开；缺少方法节点时结果为 INCONCLUSIVE"));
        } catch (Exception e) {
            return McpToolHelper.createErrorResult("查询调用链失败: " + McpToolHelper.message(e));
        }
    }

    private Map<String, Object> buildResult(String rootMethod, String direction, String reachability, String stopReason,
                                            int pathCount, List<List<String>> paths, boolean truncated, String note) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rootMethod", rootMethod);
        result.put("direction", direction);
        result.put("reachability", reachability);
        result.put("stopReason", stopReason);
        result.put("pathCount", pathCount);
        result.put("paths", paths);
        result.put("truncated", truncated);
        result.put("note", note);
        return result;
    }

    /**
     * 统一无主库可达性分支的返回结构：该分支原先返回 path（单条最佳路径），
     * 与普通 BFS 分支的 paths/pathCount/truncated/direction 不一致，这里补齐（D10）
     */
    private void unifyReachabilityResult(Map<String, Object> result, String direction) {
        result.putIfAbsent("direction", direction);
        if (!result.containsKey("paths")) {
            List<List<String>> paths = new ArrayList<>();
            Object pathObj = result.get("path");
            if (pathObj instanceof List && !((List<?>) pathObj).isEmpty()) {
                List<String> onePath = new ArrayList<>();
                for (Object item : (List<?>) pathObj) {
                    onePath.add(String.valueOf(item));
                }
                // UsagePointReachability.path 为“终点在前、使用点在后”，统一转换为“根方法在前”的 paths 口径
                Collections.reverse(onePath);
                paths.add(onePath);
            }
            result.put("paths", paths);
            result.put("pathCount", paths.size());
        }
        result.putIfAbsent("truncated", false);
        result.putIfAbsent("note", "MVP：未做接口/SPI 多态展开；缺少方法节点时结果为 INCONCLUSIVE");
    }

    private String key(String fullMethod) {
        return fullMethod;
    }

    /**
     * 解析完整方法：返回 {类名, 方法名(不含参数，供查询), 完整方法(含参数，用于节点标识/边过滤)}
     * 不能丢失参数：重载方法必须作为不同节点，否则 BFS 会把不同重载合并
     */
    private String[] parseMethod(String fullMethod) {
        if (fullMethod == null) {
            return null;
        }
        int colon = fullMethod.lastIndexOf(':');
        if (colon <= 0) {
            return null;
        }
        String methodWithArgs = fullMethod.substring(colon + 1);
        int paren = methodWithArgs.indexOf('(');
        String methodName = paren >= 0 ? methodWithArgs.substring(0, paren) : methodWithArgs;
        return new String[]{fullMethod.substring(0, colon), methodName, fullMethod};
    }

    private static class Node {
        private final String className;
        private final String methodName;
        // 完整方法（含参数），重载方法据此区分；根节点只有方法名、无参数，exact=false 表示不按完整方法过滤边
        private final String fullMethod;
        private final boolean exact;
        private final List<String> path;

        private Node(String className, String methodName, String fullMethod, boolean exact, List<String> path) {
            this.className = className;
            this.methodName = methodName;
            this.fullMethod = fullMethod;
            this.exact = exact;
            this.path = path;
        }
    }
}