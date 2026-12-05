package com.github.adrninistrator.jacgserver.mcp;

import com.github.adrninistrator.jacgserver.service.CompatNoDbQueryService;
import com.github.adrninistrator.jacgserver.service.MetadataService;

import java.util.List;

/**
 * query_4callee / query_4caller 空结果原因诊断（D9）。
 * <p>
 * 两个工具的空结果语义完全一致，统一在此实现，避免两处逻辑各自维护后产生偏差。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public final class McpEmptyReasonHelper {

    private McpEmptyReasonHelper() {
    }

    /**
     * 为空结果填充结构化 reason 与 note
     *
     * @param result                查询结果
     * @param metadataService       元数据服务
     * @param compatNoDbQueryService 无主库查询服务
     * @param projectId             项目ID
     * @param methodLevelDb         是否方法级
     * @param className             类名
     * @param methodName            方法名
     * @param emptyDesc             无数据描述（“无调用方”/“无被调用方”）
     */
    public static void applyEmptyReason(McpPagedQueryResult<?> result, MetadataService metadataService,
                                        CompatNoDbQueryService compatNoDbQueryService,
                                        String projectId, boolean methodLevelDb, String className,
                                        String methodName, String emptyDesc) {
        try {
            String uniqueName = metadataService.queryUniqueClassName(projectId, methodLevelDb, className);
            if (uniqueName == null) {
                // nodb 的 queryUniqueClassName 仅覆盖已解析类；class_reference-only 需单独判断
                if (methodLevelDb && compatNoDbQueryService.isAvailable(projectId)
                        && compatNoDbQueryService.isClassReferenced(projectId, className)) {
                    result.setReason("classReferencedOnly");
                    result.setNote("类仅出现在引用中（class_reference），未参与定义/分析，无法据此判定调用关系");
                    return;
                }
                result.setReason("classNotFound");
                result.setNote(McpMessages.CLASS_NOT_ANALYZED_NOTE);
                return;
            }
            if (!metadataService.isClassDefined(projectId, methodLevelDb, className)) {
                result.setReason("classReferencedOnly");
                result.setNote("类仅出现在引用中（class_reference），未参与定义/分析，无法据此判定调用关系");
                return;
            }
            if (!methodLevelDb && compatNoDbQueryService.isAvailable(projectId)) {
                result.setReason("classLevelNoMethodCallData");
                result.setNote("类存在，但类级 H2 无 method_call 数据；请传 methodLevelDb=true 使用方法级内存索引，或 focusedDb=true 查询小库");
                return;
            }
            // 类已定义，再区分“方法名不存在”与“方法存在但无调用边”
            // includeNotInJar=false：避免 nodb 外部方法信息全量构建（大项目实测约 45s），此处只需判断已解析方法
            List<?> methods = metadataService.queryMethod(projectId, methodLevelDb, className, methodName, false);
            if (methods == null || methods.isEmpty()) {
                result.setReason("methodNameNotFound");
                result.setNote("类已定义，但未找到该方法（方法名或参数可能不正确，外部库方法请确认 includeNotInJar）");
                return;
            }
            result.setReason("noCallEdge");
            result.setNote(McpMessages.classExistsButNoResult(emptyDesc));
        } catch (Exception ex) {
            result.setReason("queryError");
            result.setNote(McpMessages.noResult(emptyDesc));
        }
    }
}