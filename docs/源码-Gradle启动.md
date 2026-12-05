# 仅 Maven Central + Gradle 启动 jacg-server

> 适用：目标环境不能访问 GitHub，只能访问 Maven Central；**不使用 fat jar**，由 Gradle 下载全部依赖。
>
> 前提：目标机能拿到 `java-all-call-graph-server` 源码目录（可通过离线包/内网传输）。

## 1. 为什么不需要 jacg/javacg2 源码

server 的 `build.gradle` 依赖：

```text
com.github.adrninistrator:java-all-call-graph:4.2.0
```

该 artifact 在 Maven Central，传递依赖：

```text
com.github.adrninistrator:java-callgraph2:4.2.0
```

也在 Maven Central。

因此目标机只需要：

- `java-all-call-graph-server` 源码；
- JDK 8+；
- 能访问 Maven Central；
- Gradle：源码自带 wrapper；若 wrapper 无法下载 Gradle 发行包，则本机预装 Gradle 或预置 wrapper 缓存（`gradlew` 自身不是 Maven Central artifact）。

不需要 GitHub，不需要 clone jacg/javacg2，也不需要 fat jar。

## 2. 方式一：直接 Gradle 运行（最简单）

在 server 源码目录执行：

```bash
./gradlew bootRun -PserverMode=compat
```

Windows：

```bat
gradlew.bat bootRun -PserverMode=compat
```

默认是 analysis，需要 analysis 时：

```bash
./gradlew bootRun -PserverMode=analysis
```

Gradle 会下载全部依赖并启动服务，默认端口 `34567`。

## 3. 方式二：thin 运行目录（推荐部署）

生成 thin 运行目录：

```bash
./gradlew thinDist
```

输出：

```text
build/thin/
├─ lib/                 # Gradle 下载的运行时依赖 + server jar
├─ conf/                # application.yml、log4j2.xml
└─ start_thin_*.bat/sh
```

把 `build/thin` 复制到目标机后启动：

Windows：

```bat
start_thin_compat.bat
```

Linux：

```bash
./start_thin_compat.sh
```

analysis：

```bat
start_thin_analysis.bat
```

```bash
./start_thin_analysis.sh
```

> Windows 的 Git Bash 建议用 `.bat`；`.sh` 使用 POSIX 路径，在部分 Git Bash 环境会找不到 classpath。

## 4. 验证结果

已确认：

- `java-all-call-graph:4.2.0`、`java-callgraph2:4.2.0` 的 POM 可从 Central 获取；
- `gradlew thinDist` 生成 87 个运行时 jar，包含：
  - `java-all-call-graph-4.2.0.jar`
  - `java-callgraph2-4.2.0.jar`
  - `java-all-call-graph-server-0.1.0.jar`
- 用 `java -cp "lib/*"` 启动 thin 目录成功，`/api/v1/system/mode` 返回 200。

## 5. 注意事项

- 目标环境必须能访问 Maven Central 或其镜像；
- server 本身未发布到 Maven Central；只有 server 源码而没有源码/可访问的 Maven 仓库时，不能仅靠 Central 启动；
- 不使用 fat jar 时，`lib` 目录必须完整；不要只复制 server jar；
- compat 模式建议 6g 堆，analysis 模式默认 2g；
- 首次启动会在当前目录创建 `data/`、`h2db/`、`log/`，建议使用独立工作目录。