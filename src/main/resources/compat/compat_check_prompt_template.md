# 兼容性检测任务（{{LEVEL_TEXT}}）

> 执行方式与报告格式以 jacg-server MCP 的 `get_usage_guide` 和 `get_compat_analysis_guide` 为准；参数以 `tools/list` 为准。

{{MODE_WARNING}}

- 检测级别：{{LEVEL_TEXT}}（scope={{LEVEL_SCOPE}}）
- 新应用：
{{DETECT_DIRS_BLOCK}}
- 老应用（可选）：
{{OLD_APP_BLOCK}}
- 目标 JDK：{{JDK_DIR}}
- 项目类规则：
{{PROJECT_SCOPE_BLOCK}}
- 本次会重新编译的项目类（可选）：
{{SKIP_COMPILED_BLOCK}}
- 组织内部包前缀（可选）：
{{ORG_PREFIX_BLOCK}}
- 深挖（可选）：
{{DEEP_DIVE_BLOCK}}
- 项目名称：{{PROJECT_NAME}}