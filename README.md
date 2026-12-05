# jacg-server 文档

> 基于公开版 `HTTP_SERVER.md`、`MCP_SERVER.md` 整理，并补充当前 0.1.0 版本的 analysis/compat 双模式、兼容性检查与 MCP 工具。

## 文档入口

| 文档 | 用途 |
|---|---|
| [兼容性检测工具介绍.md](docs/兼容性检测工具介绍.md) | 面向网络的工具介绍：作用、适用场景、使用方式、结果查看 |
| [HTTP_SERVER.md](docs/HTTP_SERVER.md) | Web 界面版本：环境、启动、项目/模板、配置、目录说明 |
| [MCP_SERVER.md](docs/MCP_SERVER.md) | MCP 版本：接入方式、使用场景、工具能力、兼容性检查 |
| [compat_check_prompt.md](docs/compat_check_prompt.md) | 兼容性检查提示词模板：必填/可选、最小示例、项目类说明 |
| [compat_check_execution.md](docs/compat_check_execution.md) | 兼容性检查执行说明：启动、MCP 调用、建项、轮询、自检、故障处理 |
| [maven-only-run-dir.md](docs/maven-only-run-dir.md) | Maven-only 运行目录构造说明 |
| [源码-Gradle启动.md](docs/源码-Gradle启动.md) | 仅 Central、无 GitHub、无 fat jar：源码 + Gradle 下载依赖启动 |
| [无源码-Gradle启动.md](docs/无源码-Gradle启动.md) | 无源码、无 fat jar：server thin jar/POM + Gradle 启动 |
| [MCP客户端调试.md](docs/MCP客户端调试.md) | 使用 MCP Inspector 调试 MCP 服务 |
| [changelog.md](docs/changelog.md) | 版本与功能变更记录 |

## 当前能力概览

- **两种运行模式**：
  - `analysis`：默认模式，Web 界面与常规分析/MCP 分析工具；
  - `compat`：兼容性检查模式，推荐 6g 堆；模板修改、常规分析/调用链/调用堆栈执行被禁用。
- **Web 界面**：项目、模板、配置、执行记录、代码图谱 SQL、兼容性检查入口。
- **MCP 服务**：SSE `http://127.0.0.1:34567/mcp/sse`；工具以 `tools/list` 为准。
- **兼容性检查**：
  - `compat_preflight` 预检；
  - `compat_gen_analysis_pack` 类级/方法级检查并生成 AI 分析包；
  - `query_execution_status(type=compat_check)` 轮询；
  - `get_compat_analysis_guide` 获取分析标准；
  - `compat_result_diff` 对比两期结果；
  - `manage_jdk_env_db` 管理 JDK 环境库。
- **启动脚本**：
  - `start_analysis.*` / `start_compat.*`；
  - `start_thin_analysis.*` / `start_thin_compat.*`（thin jar）；
  - `start.*` 默认 analysis，也可传 `compat`。

> 兼容性检查的用户提示词与执行细节优先看 `compat_check_prompt.md`、`compat_check_execution.md`；MCP 参数以服务端 `tools/list` 的 `inputSchema` 为准。