# jacg-server changelog

> 简明版本记录；详细设计见源码仓库 `prompt/` 与 `docs/`。

## 0.0.4（2026-11-29）

- 兼容性检查：类级 + 方法级，支持 JDK 环境库、升级基线、ABI 断裂归因。
- 大包检查性能优化，支持按需深挖，降低检查耗时。
- MCP 工具扩充：建项、配置、preflight、执行、轮询、分析指南、结果 diff。
- 兼容模式限制模板修改与分析/调用链执行，避免误操作。
- 新增兼容性检查提示词、执行说明、Maven-only 运行目录与工具包。
- Web 端补充兼容性检查入口、执行记录与结果查看。

## 0.0.3（2026-06-07）

- 修复模板执行记录页面查询报错。
- 修正 MCP 服务相关问题。
- 优化日志读取错误提示。
- 读取文件改为 JSON 方式。
- HTTP 操作模板接口增加项目 ID 参数。

## 0.0.2（2026-05-31）

- MCP Server 发布到官方 Registry（17 个工具）。
- 支持项目、配置、模板、执行记录管理。
- 支持静态分析、方法调用链、方法调用堆栈。
- 优化配置检查、日志返回、MCP 工具说明。

## 0.0.1（2026-02-15）

- 初始版本：jacg-server 工程、基础 Web 管理界面与接口。
- 支持项目与配置管理，封装 java-all-call-graph / java-callgraph2 能力。

## 0.1.1（2026-12-05）

- 兼容性检查模式不再暴露模板修改工具：`SAVE_TEMPLATE_CONFIG` 加入 analysis-only 工具集。
- 发布 thin jar + POM；不发布 fat jar 和 dist zip。
- 依赖 `java-all-call-graph:4.2.0` / `java-callgraph2:4.2.0`，从 Maven Central 解析。

