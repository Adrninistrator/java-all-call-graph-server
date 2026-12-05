package com.github.adrninistrator.jacgserver.mcp;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 兼容性检查 AI 分析标准（2026-10-19）
 * <p>
 * 定义 AI 生成类/方法级兼容性检测最终结果时必须遵循的标准，经 MCP 工具 get_compat_analysis_guide 返回：
 * <ul>
 *   <li>结果文件读取顺序（类级/方法级）</li>
 *   <li>哪些数据需要人工查看（判定标准：必看/抽查/可跳过/聚合原则/判定动作）</li>
 *   <li>定级定义（A/B/C/D）</li>
 *   <li>最终 MD 报告模板（章节与表格结构）</li>
 *   <li>硬性要求（AI 必须遵守的规则）</li>
 * </ul>
 * <p>
 * 内容依据 2026-10-16~10-19 对 project-a/project-b 两项目的完整验证实践（噪音规则/catch守护/可达性判定/忽略闭环）；
 * 修改本类内容时同步更新 prompt/main/modify.md 记录。
 *
 * @author adrninistrator
 * @since 1.0.0
 */
public final class CompatAnalysisStandard {

    private CompatAnalysisStandard() {
    }

    /**
     * 类级结果目录的读取顺序（resultDirPath）
     */
    public static final List<String> READING_ORDER_CLASS_LEVEL = Collections.unmodifiableList(Arrays.asList(
            "1. 0.分析总览.md —— 先读：检查范围、分级统计、文件说明与定级建议",
            "2. findings.json —— 机器可读结果汇总（level/category/ownerClass/member/evidence）；ABI_BREAK 为运行期必现项，可先用 compat_gate.py 人工读取（不接 CI 常规流水线）",
            "3. 4.人工确认清单.md —— 主工作清单（已剔除噪音/条件装配单元）；重点看\"可达性判定(自动)\"列（空白=未启用compat.auto.deep.dive）与\"建议定级(预填)\"列",
            "4. 2.决策单元_带预取证.md —— 每个决策单元的预取证证据（优先级/顶层入口类/缺失类清单/引用位置/样例调用链），是研判依据",
            "5. 1.被引用的不存在的类信息_人工复核.md —— 取证底稿：不逐条通读；按缺失根包聚合，仅在需要核实时按\"明细定位\"列 grep；启用 compat.baseline.dir 时含“升级前存在性”列",
            "6. 5.预降噪与预降级单元汇总.md —— 抽查即可（命中噪音规则或全部条件装配的单元，不需逐组确认；启用 compat.baseline.dir 时含“升级前存在性”列，可审计降级是否误伤）",
            "7. 6.升级基线方法字段变更汇总.md —— 仅在启用 compat.baseline.dir 时存在：升级删除/历史遗留的条数汇总，用于判断本次升级引入的变更规模",
            "8. 8.升级删除清单.md —— 仅在启用 compat.baseline.dir 时存在：去重后的升级删除类/方法/字段 + 旧包声明类/jar/artifact + 新包同 artifact + 来源（方法调用/字段使用/类调用/类引用）+ ABI断裂 + 版本变化提示 + 建议动作，优先作为修复入口；ABI断裂=是（声明类存在、方法/字段被删/改名）必须处理；ABI断裂=是（声明类缺失）根因为类缺失，归入 MISSING_CLASS；版本变化提示不等于安全",
            "9. 9.升级jar变更清单.md —— 仅在启用 compat.baseline.dir 时存在：旧包/新包 jar 的新增、消失、版本变化",
            "10. 10.二进制契约不兼容.md —— 仅在项目类与当前包类型存在结构性不兼容时存在：未实现抽象方法、继承 final 类型、class/interface 类型变化；属于链接期风险提示",
            "11. 1._链空汇总 / 3.链空记录按包汇总.tsv —— 仅在复查降级是否误伤时查看"
    ));

    /**
     * 方法级结果目录的读取顺序（methodLevelResultDirPath，仅执行了方法级检查时存在）
     */
    public static final List<String> READING_ORDER_METHOD_LEVEL = Collections.unmodifiableList(Arrays.asList(
            "1. b.2.被调用方法存在问题_人工复核.md —— 核心真实信号（通常个位数），逐条研判；无主库模式下含“终点类型/终点方法/终点依据/路径深度/路径”列，可直接看向上可达路径",
            "2. c.2.被使用字段存在问题.md —— 字段级真实信号，逐条研判；无主库模式下同样含终点/路径列",
            "3. b.1.方法调用中被调用类未找到_人工复核.md —— 与类级检查结果重复，可整体跳过",
            "4. b.3.被调用方法为编译器产物_全量.md / c.3.被使用字段为编译期常量疑似.md —— 编译器产物噪音（动态代理/access$/lambda$/枚举values与valueOf/桥接签名差异/常量内联），已降级，可整体跳过（仅审计）",
            "5. c.1.被使用字段所在类未找到.md 及各类_全量/_链空汇总文件 —— 全量底稿，不逐条读，按需 grep"
    ));

    /**
     * 哪些数据需要人工查看（判定标准）
     */
    public static final List<String> REVIEW_CRITERIA = Collections.unmodifiableList(Arrays.asList(
            "【必看 A 级】4.人工确认清单中\"可达性判定(自动)\"为 可达(框架入口)→A / 可达(应用代码路径)→A/B / 关键注解缺失→A / 静态不可达→C+needs-runtime-check / 静态证据不足→B或C+needs-runtime-check 的单元；方法级 b.2 与 c.2 的全部条目",
            "【注解缺失】先看使用点字节码可见性：RuntimeVisibleAnnotations=RUNTIME（再判是否被框架消费→A/B）；RuntimeInvisibleAnnotations=CLASS（按编译期注解/噪音处理）；SOURCE 不进入检查记录，无需找注解类",
            "【优先级原则】P0/P1 优先于 P2B，但 P2B 不代表低风险——风险分界是链可达性而非优先级（链可达的 P2B 应升为 A 级）",
            "【优先聚合而非逐条】类级 1.人工复核 记录按\"缺失根包\"聚合判断：一个可选依赖包（如 auto-value/OOXML schema/micrometer/xz/kotlin-reflect/jetty/jsr305 等注解与可选依赖）往往覆盖几十条记录",
            "【可跳过】b.1/b.3/c.1/c.3、_全量/_链空汇总、5.预降噪汇总——均为重复/噪音/底稿，不计入最终风险项",
            "【方法级信号】b.2/c.2 是\"存在问题\"：除方法/字段不存在外，还含 protected/default 可见性问题、static/非static 不一致；类不存在归 b.1/c.1",
            "【b.2 零调用方≠死代码】b.2/c.2 的“零调用方/不可达”只表示静态调用图无调用方；接口 default 方法、父类覆盖方法可能由框架/容器回调调起（抽象接口方法有_ITF边可追溯，default方法没有）。遇到零调用方且类有接口/父类时，先查 extends_impl.txt 或 query_db_data 确认；命中回调特征按 needs-runtime-check 处理，不得仅凭该列直接降 C",
            "【降级依据】方法级记录尾部标注\";调用点位于catch X的try块内…疑似被守护\"=调用方已捕获类找不到相关异常（ClassNotFoundException/NoClassDefFoundError/LinkageError），运行期大概率被容错，可降低确认优先级（仍需在报告注明）",
            "【升级前存在性列】启用 compat.baseline.dir 时：旧包有（升级删除）=本次升级引入、优先确认；旧包也无（历史遗留，非本次升级引入）=不是本次升级造成，但仍可能是历史风险，不得直接判为安全；JDK 类（基线不适用）=旧发布包不含 JDK 类，是否存在由目标 JDK 环境库判定，必须按环境库结论处理；混合=逐类区分。8.升级删除清单给出旧包 jar，可直接判断补回 jar 或升级依赖",
            "【JDK 类】javax/sun/com.sun/jdk 等由旧 JDK 提供、新 JDK 可能移除（如 javax.annotation、sun.misc.*），基线不能判其“旧包也无”；此类记录仍按 P0/P1 或环境库缺失处理",
            "【入口类满足要求列】满足=向上调用链可追溯到满足表达式的入口类（可能被实际调用到，重点确认）；链空=未追溯到项目类；未配置=未配置入口类表达式（该列无信息，需依赖可达性判定）",
            "【证据不足】\"可达性判定(自动)\"=静态证据不足 或未启用自动判定时：对存疑单元用 compat_gen_analysis_pack 的 deepDiveUnits 传入显式单元key（优先级|顶层入口类|缺失根包）补判，或补jar重跑",
            "【判定动作三分】确认关闭（可选依赖/注解缺失/误报，写入ignoreEntries并复跑，用compat_result_diff审计：新增必须为0，消失>0 表示忽略生效，前缀在旧结果中本无记录时消失=0也合法，差异需解释）；确认风险（给出修复建议：补jar/升级版本/改代码）；需运行期验证（C级场景，注明needs-runtime-check）",
            "【忽略红线】ignoreEntries只写已核实前缀；包前缀必须以.结尾（如 com.foo.），类前缀写完整类名（如 com.foo.Bar），避免 com.foo 误伤 com.foobar；javax/jakarta等迁移类与项目方自家包缺失不应忽略（自家包缺失通常为漏jar或版本不匹配，必须查明）"
    ));

    /**
     * 定级定义（A/B/C/D）
     */
    public static final List<String> GRADING_DEFINITIONS = Collections.unmodifiableList(Arrays.asList(
            "A（必须确认）：可达（框架入口触发/应用代码路径）、关键注解缺失（已知影响：如@Resource注入不发生/@PostConstruct不执行）、链接期引用（超类/接口位置，类加载即失败）",
            "B（建议确认）：条件装配单元（@ConditionalOnClass等，需结合部署环境判断）、影响面待定、可达性存疑",
            "C（可降级）：静态不可达（使用点挂靠方法零调用方，死代码或仅反射/SPI可达）——需注明needs-runtime-check，不得直接判为安全；接口 default/父类覆盖回调可能被框架调起，需先排除；已核实的可选依赖缺失",
            "D（噪音/已忽略）：编译器产物噪音（b.3/c.3）、已确认忽略前缀覆盖的记录——不计入风险项"
    ));

    /**
     * 最终 MD 报告模板（AI 生成最终结果时必须遵循的章节结构）
     */
    public static final String REPORT_TEMPLATE =
            "# <项目名> 兼容性检查分析报告\n\n"
            + "> 检查时间：<时间> ｜ 检查模式：类级/类级+方法级 ｜ 检查范围：<jar根目录列表> ｜ 忽略前缀：<列表或\"无\">\n\n"
            + "## 一、结论摘要\n\n"
            + "| 定级 | 数量 | 说明 |\n"
            + "|---|---|---|\n"
            + "| A 必须确认 | <n> | <一句话> |\n"
            + "| B 建议确认 | <n> | <一句话> |\n"
            + "| C 可降级 | <n> | <一句话> |\n"
            + "| D 噪音/已忽略 | <n> | <一句话> |\n\n"
            + "**总体结论**：<一句话结论，例如：需人工确认 X 项（均为...）；其余为可选依赖/噪音，可忽略>\n\n"
            + "## 二、必须人工确认（A 级）\n\n"
            + "| 编号 | 优先级 | 缺失类/方法 | 使用点（引用类/调用方法） | 可达性 | 证据（文件+单元/行号） | 需确认事项 | 建议动作 |\n"
            + "|---|---|---|---|---|---|---|---|\n"
            + "| 1 | <P0/P1/P2B> | <缺失类或方法> | <引用类 或 调用方法> | <可达(框架入口)/关键注解缺失/...> | <0.分析总览/2.决策单元/4.人工确认清单 单元key> | <需人工确认什么> | <补jar/升级/改代码/确认环境> |\n\n"
            + "## 三、建议确认（B 级）\n\n"
            + "<同上表格；无则写\"无\">\n\n"
            + "## 四、可降级/可忽略（C/D 级）\n\n"
            + "| 缺失根包 | 条数 | 判定 | 处理建议 |\n"
            + "|---|---|---|---|\n"
            + "| <根包> | <n> | <可选依赖/静态不可达/编译器噪音> | <建议ignoreEntries前缀 或 降级说明> |\n\n"
            + "## 五、证据与查询路径\n\n"
            + "- <每项证据对应的结果文件/单元key/行号；方法级复核用 query_4callee/query_4caller（methodLevelDb=true）给调用关系与参数；"
            + "query_db_data（methodLevelDb=false）可查类级库；methodLevelDb=true 仅在完整方法级主库模式（compat.nodb.mode=db）可用，无主库模式不支持方法级任意SQL>\n\n"
            + "## 六、已应用的配置变更（如有）\n\n"
            + "- ignoreEntries：<新增前缀列表>；compat_result_diff 审计：新增 <n> 条 / 消失 <n> 条（新增必须为0）；"
            + "严格文件对比（strict=true）：strictPassed=<true|false>，缺失 <n> / 新增 <n> / 内容不同 <n>（需要证明逐文件完全一致时提供）\n\n"
            + "## 七、局限与未覆盖\n\n"
            + "- 反射/SPI/组件扫描不体现在静态引用中；条件装配守护与运行期开关未评估；\"静态不可达\"类结论需运行期验证（needs-runtime-check）。\n";

    /**
     * 硬性要求（AI 必须遵守）
     */
    public static final List<String> HARD_RULES = Collections.unmodifiableList(Arrays.asList(
            "报告必须包含模板中的全部章节；空章节写\"无\"，不得省略",
            "每条结论必须引用具体证据（结果文件+单元key或行号；方法级引用具体方法），不得泛泛而谈",
            "不得把 b.1/b.3/c.1/c.3、_全量/_链空汇总计入最终风险项",
            "不得把\"旧包也无（历史遗留，非本次升级引入）\"直接判为安全；JDK 类、组织内部包、超类/接口链接期引用（supertype）必须人工确认；其余旧包也无的单元已预降级到 5，可按需抽查",
            "不得把\"静态不可达\"直接判为安全，必须注明needs-runtime-check",
            "注解缺失先按使用点字节码可见性区分：RuntimeVisible=RUNTIME（再判是否被框架消费），RuntimeInvisible=CLASS（按编译期注解处理）；SOURCE 不会进入检查记录",
            "ignoreEntries 只写已核实前缀（包前缀必须以.结尾）；复跑后必须用 compat_result_diff 审计，新增必须为0才算忽略成功；消失数>0 表示忽略生效，前缀本无记录时消失=0 也合法，差异需解释；需要证明逐文件完全一致（a.* 存在性、catch 守卫后缀、c.* 顺序）时用 strict=true，strictPassed=true 才算一致，auditPassed=true 不能替代",
            "项目方自家包（如cn.example.*）缺失不得忽略，必须查明（漏jar/版本不匹配）",
            "最终报告的定级必须与 4.人工确认清单 的建议定级/可达性判定一致或给出明确改判理由"
    ));
}