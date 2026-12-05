# jacg-server 兼容性检查执行说明

> 文中带 <...> 或 /path/to、D:/path/to 的均为占位示例，按实际路径替换。

> 适用：jacg-server 0.1.1 / MCP 协议 2025-03-26；最后核对 2026-12-05。
>
> 用户只给 **老应用 / 新应用 / 新 JDK / 项目类规则 / 组织内包规则 / 本次重新编译规则（可选）** 时，按本文件执行，不要再让用户补技术参数。
> 工具参数以 MCP `tools/list` 的 `inputSchema` 为准，本文不抄全量参数。

## 1. 输入解释

| 用户说法 | 执行含义 |
|---|---|
| 老应用 | 升级基线：`upgradePackages.old`。tar.gz 直接传；目录传发布包根目录（含应用 jar 与依赖 jar）；老/新结构不一致时，指定各自 jar 的目录（按实际目录名），或直接传 jar 目录 |
| 新应用 | 待检查包：`jarPaths`（tar.gz 先 `unpack_compat_input`，用返回的 `suggestedJarPaths`（以实际返回为准）） |
| 新 JDK | `compat_gen_analysis_pack` 的 `jdk.dir`；**服务本身用 JDK 8+ 启动，不用目标 JDK 启动服务** |
| 项目类规则 | 按用户给的规则：应用 jar 目录名 / 包前缀 / jar 名 / 混合。目录名以实际结构为准；用户未给规则时才用内置构建结构识别，结构不标准时再配置 `project_class_scope.av` |
| 本次会重新编译的项目类（可选） | 与项目类规则同一套表达式；命中类的引用发起记录跳过。具体配置 key 以 `query_config` 为准 |
| 组织内包规则：com.example. | `OCFULE_COMPATIBILITY_ORGANIZATION_PACKAGE_PREFIX`；仅用于标签/噪音保护，**不决定项目类范围** |

默认值：

- `scope=class_and_method`；
- 老应用存在 → 启用升级基线；
- 默认不深挖；用户说“深挖需要人工复核的问题”才加 `deepDiveUnits=["review"]`，说“深挖全部有调用链的问题”才加 `deepDiveUnits=["all"]`；
- 首次不要加 `ignoreEntries`。

> 配置修改：先用 `query_config` 查看，再通过 `save_project_config` 写入；不要直接改配置文件。

## 1.1. 检查模式（compat.nodb.mode）

默认 `nodb`；需要方法级任意 SQL 或自定义库查询时改用 `db`。

| 模式 | 配置值 | 类级 | 方法级 | 适用场景 | 主要限制 |
|---|---|---|---|---|---|
| 无主库模式（默认） | `nodb` | 内存检查 | 内存检查，保留解析产物 | 日常兼容性检查；后续要做 `query_4callee` / `query_4caller` / `query_method` 等固定查询 | 不支持方法级任意 SQL；解析产物会占磁盘；低堆会降级为“证据不足” |
| 无主库不保留产物 | `nodb-no-retain` | 内存检查 | 内存检查，不保留解析产物 | 一次性检查、CI、磁盘紧张、不需要后续方法级查询 | 不能用 `methodLevelDb=true` 的固定查询；复跑需要重新解析 |
| 完整 H2 模式 | `db` | class-only H2 | 完整方法级 H2 | 需要 `query_db_data` 任意 SQL、自定义表查询、深度排查 | 首次写库约 20 分钟、库体积大；完整检查约 30 分钟；磁盘/时间成本高 |

说明：

- `nodb` 与 `nodb-no-retain` 的区别只在是否保留解析产物；两者都不写完整方法级主库。
- `db` 的“完整”指**方法级**完整主库；类级仍使用 class-only H2。
- 设置方式：`query_config(projectId)` 确认配置后，用 `save_project_config` 的 `jacgCompatConfig` 写 `CKE_COMPAT_NODB_MODE`；也可在 `_jacg_config/compat.properties` 中配置 `compat.nodb.mode`。
- 选择建议：
  - 只出兼容性报告：`nodb`；
  - 一次性报告、磁盘有限：`nodb-no-retain`；
  - 需要方法级任意 SQL/自定义分析：`db`。

## 2. 启动服务

Windows cmd：

```bat
cd /d D:\path\to\run-dir
gradlew.bat runServer -Pmode=compat -Pheap=6g -Pport=34567 -PoutputRoot=./data
```

Git Bash：

```bash
cd /path/to/run-dir
./gradlew runServer -Pmode=compat -Pheap=6g -Pport=34567 -PoutputRoot=./data
```

PowerShell：

```powershell
cd D:\path\to\run-dir
.\gradlew.bat runServer -Pmode=compat -Pheap=6g -Pport=34567 -PoutputRoot=./data
```

等待：

```text
GET http://127.0.0.1:34567/api/v1/system/mode
→ {"data":{"mode":"compat"}}
```

停止（Windows）：

```bat
netstat -ano | findstr :34567
taskkill /PID <pid> /F
```

端口不是 34567 时，同步修改 `.mcp.json` 的 `url`，并给 `mcp_http.py` 设置 `JACG_MCP_URL`。

后台启动 + 日志（AI 用）：

```bash
# Git Bash
mkdir -p log data
nohup ./gradlew runServer -Pmode=compat -Pheap=6g -Pport=34567 -PoutputRoot=./data > log/server.log 2>&1 &
echo $! > server.pid
```

> `server.pid` 保存的是 `gradlew` 包装进程，不一定是服务 JVM；停止以 `netstat` 找到的 PID 为准。

```bat
:: cmd
mkdir log 2>nul
mkdir data 2>nul
start "" /b cmd /c "gradlew.bat runServer -Pmode=compat -Pheap=6g -Pport=34567 -PoutputRoot=./data > log\server.log 2>&1"
```

`unpack_compat_input` 解压到输出根的 `_jacg_unpack/` 下；目标非空会拒绝覆盖；占用磁盘约等于解压后大小。

## 3. MCP 调用

- 如果 Claude Code 的 `mcp__jacg-server__*` 工具可用，直接用；
- 否则用同目录的零依赖客户端（每次调用是独立 session）：

```bash
python mcp_http.py list
python mcp_http.py call <tool> '<json>'
```

先 `list` 看工具名与 `inputSchema`，不要手抄参数。可再调 `get_usage_guide` 获取全局 workflow（`tools/list` 给逐工具参数）。
长任务传入足够 timeout；`compat_gen_analysis_pack` 超时不是失败，返回的 `execId` 仍可用 `query_execution_status` 恢复，**不要直接重跑**。
轮询必须复用同一个 `execId`；`mcp_http.py` 每次调用是独立 session，结果可用 shell 重定向落盘审计：

```bash
python mcp_http.py call query_execution_status '{"type":"compat_check","projectId":"...","execId":"..."}' > data/status-<execId>.json
```

## 4. 执行顺序

1. `query_all_projects` / `query_project_id` / `check_project_description`：确认是否已建过项目，避免 description 唯一性报错或重复建项；
   - 同 `description` + `projectRootDir`，且 jar 范围/基线一致 → 复用已有 `projectId`；
   - 输入变了 → 新建项目（`description` 加时间后缀）；**不要自行 `delete_project`**，除非用户明确要求；
2. 新项目：`create_project`（`description` 全局唯一、`projectRootDir` 可写、`jarPaths`）；
3. `query_config(projectId)`：确认可用配置 key 与当前值；
4. `save_project_config`：写入组织内部包前缀（数组形式，`jacgListConfig`）：
   ```json
   {"projectId":"...","jacgListConfig":{"OCFULE_COMPATIBILITY_ORGANIZATION_PACKAGE_PREFIX":["com.example."]}}
   ```
5. `compat_preflight`；
6. `compat_gen_analysis_pack`：
   - `scope=class_and_method`
   - `jdk={"dir":"<新 JDK>"}`
   - `upgradePackages={"old":"<老应用>"}`
   - `syncWaitSeconds=0`
7. 若返回 `generationExecId`：轮询 `query_execution_status(type=jdk_env_db)` 至 completed，再重试；
8. 轮询 `query_execution_status(type=compat_check)` 至 completed；超时同样用该接口按 `execId` 恢复；
9. `get_compat_analysis_guide`，按其七章模板输出报告；
10. 读取 `resultDirPath` 下的结果文件，结论带证据（文件 + 单元 key/行号）；
11. 完成后停止 jacg-server。


## 5. 耗时与资源预期

- 目标 JDK 缓存首次生成：约 6–12 分钟；已生成则秒级复用；
- 数百 jar 量级的类级+方法级检查约 4.5–7 分钟；深挖分析另加约 1–2 分钟；
- 磁盘：解压、合并和数据库文件建议预留数 GB；
- 堆：compat 推荐 6g；4g 时部分方法级判定会降级为“证据不足”，不建议用于严格研判或 strict 对比。

## 6. 本地自检

- 本地基线文件：`local_baseline.md`（仅运行时使用），记录锚点、结果数字与容差；
- 首次运行没有历史基线时，按基线模板人工填写；
- 有上一期结果目录时，优先用 `compat_result_diff(strict=true)` 对比，新增应为 0；
- 数量偏差建议 ±2 内视为一致；超出先核对输入包、基线、项目类规则、JDK/heap。

## 7. 故障处理

- Gradle 依赖拉取失败：用 `-PrepoUrl` / `-PrepoUser` / `-PrepoPass` 指向可用 Maven 仓库；
- 端口占用：换端口，并同步 `.mcp.json` 与 `JACG_MCP_URL`；
- MCP 调用超时：用 `query_execution_status` 按 `execId` 恢复，不要直接重跑；
- Windows 停进程：`netstat -ano | findstr :34567` + `taskkill /PID <pid> /F`；
- 数据库/日志被占用时先停止占用服务，不要直接删库；确需清理先备份。
