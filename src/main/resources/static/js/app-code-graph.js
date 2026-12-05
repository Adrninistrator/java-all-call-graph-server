/**
 * Java All Call Graph Server 前端应用 - 代码图谱模块
 * 包含：代码图谱数据浏览、查询SQL管理
 */

// ============ 代码图谱缓存 ============
let codeGraphCache = {
    projectId: null,
    tables: [],        // [{tableName, comment}]
    columns: new Map() // tableName -> [{columnName, columnType, columnComment}]
};

// 代码图谱状态
let codeGraphState = {
    selectedTable: null,
    pageNum: 1,
    pageSize: 20,
    total: 0,
    colWidths: {}  // 列名 -> 宽度（用户拖拽后保留）
};

// ============ 代码图谱数据浏览 ============

/**
 * 打开代码图谱模态框
 */
function showCodeGraphModal() {
    if (!currentProject) {
        showToast('请先选择项目', 'warning');
        return;
    }

    const projectId = currentProject.projectId;
    document.getElementById('codeGraphModalTitle').textContent = '代码图谱 - ' + (currentProject.description || projectId);
    document.getElementById('codeGraphModal').classList.remove('hidden');

    // 初始化缓存
    codeGraphCache.projectId = projectId;
    codeGraphCache.tables = [];
    codeGraphCache.columns.clear();

    // 重置状态
    codeGraphState.selectedTable = null;
    codeGraphState.pageNum = 1;
    codeGraphState.pageSize = 20;
    codeGraphState.total = 0;
    codeGraphState.colWidths = {};

    // 重置界面
    document.getElementById('codeGraphTableFilter').value = '';
    document.getElementById('codeGraphTableList').innerHTML = '<div class="code-graph-empty">加载中...</div>';
    document.getElementById('codeGraphResultGrid').innerHTML = '<div class="code-graph-empty">请从左侧选择一张表查看数据</div>';
    document.getElementById('codeGraphResultTitle').textContent = '请选择表';
    document.getElementById('codeGraphViewDdlLink').style.display = 'none';
    document.getElementById('codeGraphSqlInfo').textContent = '';
    document.getElementById('codeGraphPagination').innerHTML = '';
    document.getElementById('codeGraphSqlInput').value = '';

    // 加载表列表
    loadCodeGraphTables(projectId);

    // 初始化SQL自动补全
    initSqlAutocomplete();
}

/**
 * 关闭代码图谱模态框并清空缓存（前端缓存 + 后端表结构缓存）
 */
function closeCodeGraphModal() {
    document.getElementById('codeGraphModal').classList.add('hidden');
    hideSqlAutocomplete();
    // 关闭页面时通知后台释放该项目的数据库表相关缓存（表名+注释、表结构信息），避免长期占用内存
    const projectId = codeGraphCache.projectId;
    clearCodeGraphCache();
    if (projectId) {
        clearCodeGraphCacheOnServer(projectId);
    }
}

/**
 * 通知后台释放指定项目的代码图谱相关缓存（表名+注释、表结构信息）
 * 不关闭数据库连接（连接仅在项目删除时关闭）；fire-and-forget，不阻塞关闭页面
 */
function clearCodeGraphCacheOnServer(projectId) {
    fetch(`${API_BASE}/projects/${projectId}/code-graph/cache`, { method: 'DELETE' })
        .catch(e => console.error('清理后台代码图谱缓存失败', e));
}

/**
 * 清空代码图谱缓存
 */
function clearCodeGraphCache() {
    codeGraphCache.projectId = null;
    codeGraphCache.tables = [];
    codeGraphCache.columns.clear();
}

/**
 * 刷新代码图谱缓存（清空后重新加载表列表）
 */
function refreshCodeGraphCache() {
    codeGraphCache.tables = [];
    codeGraphCache.columns.clear();
    document.getElementById('codeGraphTableFilter').value = '';
    document.getElementById('codeGraphTableList').innerHTML = '<div class="code-graph-empty">加载中...</div>';
    loadCodeGraphTables(codeGraphCache.projectId);
}

/**
 * 加载代码图谱表列表
 */
async function loadCodeGraphTables(projectId) {
    try {
        const resp = await fetch(`${API_BASE}/projects/${projectId}/code-graph/tables`);
        const result = await resp.json();
        if (result.code === 200) {
            codeGraphCache.tables = result.data.tables || [];
            // 如果后端返回了错误信息（如"未执行静态分析"），优先展示
            if (result.data.errorMessage) {
                document.getElementById('codeGraphTableList').innerHTML =
                    '<div class="code-graph-empty code-graph-error">' + escapeHtml(result.data.errorMessage) + '</div>';
            } else {
                renderCodeGraphTableList(codeGraphCache.tables);
            }
        } else {
            document.getElementById('codeGraphTableList').innerHTML =
                '<div class="code-graph-empty">加载失败: ' + escapeHtml(result.message) + '</div>';
        }
    } catch (e) {
        console.error('加载表列表失败', e);
        document.getElementById('codeGraphTableList').innerHTML =
            '<div class="code-graph-empty">加载失败</div>';
    }
}

/**
 * 渲染表名列表
 */
function renderCodeGraphTableList(tables) {
    const listEl = document.getElementById('codeGraphTableList');
    if (!tables || tables.length === 0) {
        listEl.innerHTML = '<div class="code-graph-empty">未查询到数据库表，请确认项目已完成静态分析</div>';
        return;
    }

    let html = '';
    for (const t of tables) {
        const shortName = getShortTableName(t.tableName);
        const isSelected = codeGraphState.selectedTable === t.tableName;
        html += '<div class="code-graph-table-item' + (isSelected ? ' active' : '') + '" ' +
                'title="' + escapeHtml(t.tableName) + (t.comment ? ' (' + escapeHtml(t.comment) + ')' : '') + '" ' +
                'onclick="selectCodeGraphTable(\'' + escapeHtml(t.tableName) + '\')">' +
                escapeHtml(shortName) +
                (t.comment ? ' <span class="code-graph-table-comment">' + escapeHtml(t.comment) + '</span>' : '') +
                '</div>';
    }
    listEl.innerHTML = html;
}

/**
 * 获取表名简短显示（去掉 jacg_ 前缀和 _appName 后缀）
 */
function getShortTableName(tableName) {
    if (!tableName) return '';
    // 去掉 jacg_ 前缀
    let name = tableName;
    if (name.startsWith('jacg_')) {
        name = name.substring(5);
    }
    // 去掉 _appName 后缀（最后一个下划线后的部分，如果是小写字母开头则视为appName）
    const lastUnderscore = name.lastIndexOf('_');
    if (lastUnderscore > 0 && lastUnderscore < name.length - 1) {
        const suffix = name.substring(lastUnderscore + 1);
        if (suffix.length <= 20 && /^[a-z0-9]+$/.test(suffix)) {
            name = name.substring(0, lastUnderscore);
        }
    }
    return name;
}

/**
 * 过滤表名（前端过滤）
 */
function filterCodeGraphTables(keyword) {
    if (!keyword || keyword.trim() === '') {
        renderCodeGraphTableList(codeGraphCache.tables);
        return;
    }
    const kw = keyword.trim().toLowerCase();
    const filtered = codeGraphCache.tables.filter(t =>
        t.tableName.toLowerCase().includes(kw) ||
        (t.comment && t.comment.toLowerCase().includes(kw)) ||
        getShortTableName(t.tableName).toLowerCase().includes(kw)
    );
    renderCodeGraphTableList(filtered);
}

/**
 * 选中某张表，加载首页数据
 */
function selectCodeGraphTable(tableName) {
    codeGraphState.selectedTable = tableName;
    codeGraphState.pageNum = 1;
    codeGraphState.colWidths = {};

    // 更新列表选中状态
    const items = document.querySelectorAll('#codeGraphTableList .code-graph-table-item');
    items.forEach(item => {
        item.classList.remove('active');
        if (item.getAttribute('onclick').includes("'" + tableName + "'")) {
            item.classList.add('active');
        }
    });

    // 加载列名到缓存（供SQL自动补全使用）
    getCachedColumns(tableName);

    // 显示"建表语句"链接（仅在选中表后出现）
    document.getElementById('codeGraphViewDdlLink').style.display = 'inline';

    // 加载表数据
    loadTableData(codeGraphCache.projectId, tableName, 1, codeGraphState.pageSize);
}

/**
 * 加载指定表的分页数据
 */
async function loadTableData(projectId, tableName, pageNum, pageSize) {
    document.getElementById('codeGraphResultTitle').textContent = '加载中...';
    document.getElementById('codeGraphSqlInfo').textContent = '';
    document.getElementById('codeGraphResultGrid').innerHTML = '<div class="code-graph-empty">加载中...</div>';
    document.getElementById('codeGraphPagination').innerHTML = '';

    try {
        const resp = await fetch(
            `${API_BASE}/projects/${projectId}/code-graph/tables/${tableName}/data?pageNum=${pageNum}&pageSize=${pageSize}`);
        const result = await resp.json();
        if (result.code === 200) {
            codeGraphState.pageNum = result.data.pageNum;
            codeGraphState.pageSize = result.data.pageSize;
            codeGraphState.total = result.data.total;
            document.getElementById('codeGraphResultTitle').textContent = tableName + ' (' + result.data.total + ' 行)';
            renderCodeGraphResultGrid(result.data.rows || []);
            renderCodeGraphPagination(result.data);
        } else {
            document.getElementById('codeGraphResultGrid').innerHTML =
                '<div class="code-graph-empty">加载失败: ' + escapeHtml(result.message) + '</div>';
            document.getElementById('codeGraphResultTitle').textContent = tableName;
        }
    } catch (e) {
        console.error('加载表数据失败', e);
        document.getElementById('codeGraphResultGrid').innerHTML =
            '<div class="code-graph-empty">加载失败</div>';
        document.getElementById('codeGraphResultTitle').textContent = tableName;
    }
}

/**
 * 渲染结果网格（动态列）
 */
function renderCodeGraphResultGrid(rows) {
    const gridEl = document.getElementById('codeGraphResultGrid');

    if (!rows || rows.length === 0) {
        gridEl.innerHTML = '<div class="code-graph-empty">该表无数据</div>';
        return;
    }

    // 获取列名（取第一行的key）
    const columns = Object.keys(rows[0]);

    let html = '<div class="code-graph-table-wrapper"><table class="code-graph-result-table"><colgroup>';
    for (const col of columns) {
        const width = codeGraphState.colWidths[col] || '';
        html += '<col data-col="' + escapeHtml(col) + '"' + (width ? ' style="width:' + width + 'px"' : '') + '>';
    }
    html += '</colgroup><thead><tr>';
    for (const col of columns) {
        html += '<th><span class="code-graph-th-text">' + escapeHtml(col) + '</span><span class="col-resizer" data-col="' + escapeHtml(col) + '"></span></th>';
    }
    html += '</tr></thead><tbody>';
    for (const row of rows) {
        html += '<tr>';
        for (const col of columns) {
            const val = row[col];
            const display = val !== null && val !== undefined ? String(val) : '';
            const truncated = display.length > 200 ? display.substring(0, 200) + '...' : display;
            html += '<td title="' + escapeHtml(display) + '">' + escapeHtml(truncated) + '</td>';
        }
        html += '</tr>';
    }
    html += '</tbody></table></div>';

    gridEl.innerHTML = html;

    // 初始化列宽拖拽
    initColResize();
}

/**
 * 初始化列宽拖拽
 */
function initColResize() {
    const resizers = document.querySelectorAll('#codeGraphResultGrid .col-resizer');
    resizers.forEach(resizer => {
        resizer.addEventListener('mousedown', function(e) {
            e.preventDefault();
            const th = this.parentElement;
            const colName = this.getAttribute('data-col');
            const col = document.querySelector('col[data-col="' + colName + '"]');
            if (!col) return;

            const startX = e.pageX;
            const startWidth = th.offsetWidth;

            function onMouseMove(e) {
                const newWidth = Math.max(50, startWidth + e.pageX - startX);
                col.style.width = newWidth + 'px';
                codeGraphState.colWidths[colName] = newWidth;
            }

            function onMouseUp() {
                document.removeEventListener('mousemove', onMouseMove);
                document.removeEventListener('mouseup', onMouseUp);
            }

            document.addEventListener('mousemove', onMouseMove);
            document.addEventListener('mouseup', onMouseUp);
        });
    });
}

/**
 * 渲染分页控件
 */
function renderCodeGraphPagination(data) {
    const paginationEl = document.getElementById('codeGraphPagination');
    const total = data.total || 0;
    const pageNum = data.pageNum || 1;
    const pageSize = data.pageSize || 20;
    const totalPages = Math.ceil(total / pageSize);

    if (totalPages <= 0) {
        paginationEl.innerHTML = '';
        return;
    }

    let html = '<div class="code-graph-pagination-info">第 ' + pageNum + ' / ' + totalPages + ' 页</div>';
    html += '<div class="code-graph-pagination-controls">';

    // 上一页
    html += '<button class="btn btn-sm" ' + (pageNum <= 1 ? 'disabled' : '') +
            ' onclick="changeCodeGraphPage(' + (pageNum - 1) + ')">&lt;</button>';

    // 页码按钮
    const startPage = Math.max(1, pageNum - 2);
    const endPage = Math.min(totalPages, pageNum + 2);
    for (let i = startPage; i <= endPage; i++) {
        if (i === pageNum) {
            html += '<button class="btn btn-sm btn-primary" disabled>' + i + '</button>';
        } else {
            html += '<button class="btn btn-sm" onclick="changeCodeGraphPage(' + i + ')">' + i + '</button>';
        }
    }

    // 下一页
    html += '<button class="btn btn-sm" ' + (pageNum >= totalPages ? 'disabled' : '') +
            ' onclick="changeCodeGraphPage(' + (pageNum + 1) + ')">&gt;</button>';

    html += '</div>';

    // 每页数量
    html += '<div class="code-graph-page-size">每页 <select onchange="changeCodeGraphPageSize(this.value)">';
    [10, 20, 50, 100].forEach(s => {
        html += '<option value="' + s + '"' + (s === pageSize ? ' selected' : '') + '>' + s + '</option>';
    });
    html += '</select> 条</div>';

    // 跳转到指定页
    html += '<div class="code-graph-jump-page">跳转到 <input type="number" min="1" max="' + totalPages +
            '" value="' + pageNum + '" id="codeGraphJumpInput"> 页 ' +
            '<button class="btn btn-sm" onclick="jumpToCodeGraphPage(' + totalPages + ')">跳转</button></div>';

    paginationEl.innerHTML = html;
}

/**
 * 切换页码
 */
function changeCodeGraphPage(pageNum) {
    if (pageNum < 1) return;
    codeGraphState.pageNum = pageNum;
    loadTableData(codeGraphCache.projectId, codeGraphState.selectedTable, pageNum, codeGraphState.pageSize);
}

/**
 * 跳转到指定页（输入框值钳制到 [1, totalPages] 后复用 changeCodeGraphPage）
 */
function jumpToCodeGraphPage(totalPages) {
    const input = document.getElementById('codeGraphJumpInput');
    if (!input) return;
    let p = parseInt(input.value);
    if (isNaN(p) || p < 1) {
        p = 1;
    }
    if (p > totalPages) {
        p = totalPages;
    }
    changeCodeGraphPage(p);
}

/**
 * 切换每页数量
 */
function changeCodeGraphPageSize(pageSize) {
    codeGraphState.pageSize = parseInt(pageSize);
    codeGraphState.pageNum = 1;
    loadTableData(codeGraphCache.projectId, codeGraphState.selectedTable, 1, codeGraphState.pageSize);
}

/**
 * 执行自定义SQL查询
 */
async function executeCodeGraphQuery() {
    const projectId = codeGraphCache.projectId;
    if (!projectId) {
        showToast('请先选择项目', 'warning');
        return;
    }

    const sqlInput = document.getElementById('codeGraphSqlInput');
    const sql = sqlInput.value.trim();
    if (!sql) {
        showToast('请输入SQL语句', 'warning');
        return;
    }

    document.getElementById('codeGraphResultTitle').textContent = '查询中...';
    document.getElementById('codeGraphSqlInfo').textContent = '';
    document.getElementById('codeGraphResultGrid').innerHTML = '<div class="code-graph-empty">查询中...</div>';
    document.getElementById('codeGraphPagination').innerHTML = '';

    try {
        const resp = await fetch(`${API_BASE}/projects/${projectId}/code-graph/query`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ sql: sql, pageSize: codeGraphState.pageSize })
        });
        const result = await resp.json();
        if (result.code === 200) {
            const data = result.data;
            document.getElementById('codeGraphResultTitle').textContent = '查询结果 (' + data.rowCount + ' 行)';

            // 展示SQL解析信息
            if (data.sqlInfoList && data.sqlInfoList.length > 0) {
                const infoText = data.sqlInfoList.map(info =>
                    '[' + info.sqlType.toUpperCase() + '] ' + info.tableName
                ).join(', ');
                document.getElementById('codeGraphSqlInfo').textContent = infoText;
            }

            renderCodeGraphResultGrid(data.rows || []);
            document.getElementById('codeGraphPagination').innerHTML = '';
        } else {
            document.getElementById('codeGraphResultGrid').innerHTML =
                '<div class="code-graph-empty code-graph-error">查询失败: ' + escapeHtml(result.message) + '</div>';
            document.getElementById('codeGraphResultTitle').textContent = '查询失败';
        }
    } catch (e) {
        console.error('执行查询失败', e);
        document.getElementById('codeGraphResultGrid').innerHTML =
            '<div class="code-graph-empty code-graph-error">查询失败</div>';
        document.getElementById('codeGraphResultTitle').textContent = '查询失败';
    }
}

/**
 * SQL 语法着色（轻量级高亮）
 * 将 SQL 文本转为带语法高亮的 HTML，识别：注释、字符串、数字、关键字、数据类型
 * 用于建表语句（DDL）展示，提升可读性。HTML 内容均已转义，避免注入。
 */
// SQL 关键字集合（大写匹配，原样输出保留大小写）
const SQL_HIGHLIGHT_KEYWORDS = new Set([
    'CREATE', 'TABLE', 'NOT', 'NULL', 'DEFAULT', 'PRIMARY', 'KEY', 'UNIQUE', 'INDEX',
    'COMMENT', 'ON', 'IS', 'AS', 'REFERENCES', 'CONSTRAINT', 'CHECK', 'IF', 'EXISTS',
    'ALTER', 'ADD', 'COLUMN', 'FOREIGN', 'USING', 'SELECT', 'FROM', 'WHERE', 'INSERT',
    'UPDATE', 'DELETE', 'INTO', 'VALUES', 'SET', 'AND', 'OR', 'LIMIT', 'ORDER', 'BY',
    'GROUP', 'HAVING', 'JOIN', 'INNER', 'LEFT', 'RIGHT', 'OUTER', 'DISTINCT', 'UNION',
    'ALL', 'ASC', 'DESC', 'CASE', 'WHEN', 'THEN', 'ELSE', 'END', 'IDENTITY', 'AUTO_INCREMENT'
]);
// SQL 数据类型集合（大写）
const SQL_HIGHLIGHT_TYPES = new Set([
    'INTEGER', 'INT', 'BIGINT', 'SMALLINT', 'TINYINT', 'BOOLEAN', 'BOOL', 'CHARACTER',
    'VARYING', 'VARCHAR', 'CHAR', 'NVARCHAR', 'NUMERIC', 'DECIMAL', 'NUMBER', 'DATE',
    'TIME', 'TIMESTAMP', 'CLOB', 'BLOB', 'BINARY', 'VARBINARY', 'DOUBLE', 'FLOAT',
    'REAL', 'TEXT', 'JSON', 'UUID'
]);

function highlightSql(sql) {
    if (!sql) return '';
    // 匹配顺序：块注释 | 行注释 | 字符串(含''转义) | 数字 | 标识符 | 其他(标点/空白)
    const tokenRe = /(\/\*[\s\S]*?\*\/|--[^\n]*)|('(?:[^']|'')*')|(\d+(?:\.\d+)?)|([A-Za-z_][A-Za-z0-9_]*)|([^\sA-Za-z0-9_]+|\s+)/g;
    let result = '';
    let m;
    while ((m = tokenRe.exec(sql)) !== null) {
        if (m[1]) {
            result += '<span class="sql-tok-comment">' + escapeHtml(m[1]) + '</span>';
        } else if (m[2]) {
            result += '<span class="sql-tok-string">' + escapeHtml(m[2]) + '</span>';
        } else if (m[3]) {
            result += '<span class="sql-tok-number">' + escapeHtml(m[3]) + '</span>';
        } else if (m[4]) {
            const upper = m[4].toUpperCase();
            if (SQL_HIGHLIGHT_KEYWORDS.has(upper)) {
                result += '<span class="sql-tok-keyword">' + escapeHtml(m[4]) + '</span>';
            } else if (SQL_HIGHLIGHT_TYPES.has(upper)) {
                result += '<span class="sql-tok-type">' + escapeHtml(m[4]) + '</span>';
            } else {
                result += escapeHtml(m[4]);
            }
        } else if (m[5]) {
            result += escapeHtml(m[5]);
        }
    }
    return result;
}

/**
 * 查看当前选中表的建表语句（DDL）
 * 复用后端 GET /code-graph/tables/{tableName}/ddl 接口，弹出模态框展示（SQL 语法着色）
 */
async function showCodeGraphDdl() {
    const projectId = codeGraphCache.projectId;
    const tableName = codeGraphState.selectedTable;
    if (!projectId || !tableName) {
        showToast('请先选择表', 'warning');
        return;
    }

    const titleEl = document.getElementById('codeGraphDdlModalTitle');
    const contentEl = document.getElementById('codeGraphDdlContent');
    titleEl.textContent = '建表语句 - ' + tableName;
    contentEl.textContent = '加载中...';
    document.getElementById('codeGraphDdlModal').classList.remove('hidden');

    try {
        const resp = await fetch(`${API_BASE}/projects/${projectId}/code-graph/tables/${encodeURIComponent(tableName)}/ddl`);
        const result = await resp.json();
        if (result.code === 200) {
            const ddl = (result.data && result.data.createTableSql) ? result.data.createTableSql : '';
            // 成功时使用 SQL 语法着色渲染；空结果走转义纯文本
            contentEl.innerHTML = ddl ? highlightSql(ddl) : escapeHtml('未获取到建表语句');
        } else {
            contentEl.textContent = '获取建表语句失败: ' + (result.message || '');
        }
    } catch (e) {
        console.error('获取建表语句失败', e);
        contentEl.textContent = '获取建表语句失败';
    }
}

/**
 * 关闭建表语句展示模态框
 */
function closeCodeGraphDdlModal() {
    document.getElementById('codeGraphDdlModal').classList.add('hidden');
}

/**
 * 获取缓存的列名信息（懒加载）
 */
async function getCachedColumns(tableName) {
    if (codeGraphCache.columns.has(tableName)) {
        return codeGraphCache.columns.get(tableName);
    }

    try {
        const resp = await fetch(
            `${API_BASE}/projects/${codeGraphCache.projectId}/code-graph/tables/${tableName}/columns`);
        const result = await resp.json();
        if (result.code === 200 && result.data.columns) {
            codeGraphCache.columns.set(tableName, result.data.columns);
            return result.data.columns;
        }
    } catch (e) {
        console.error('加载列信息失败', e);
    }
    return [];
}

// ============ 代码图谱查询SQL管理 ============

/**
 * 打开查询SQL管理模态框
 */
function showCodeGraphQuerySqlModal() {
    if (!currentProject) {
        showToast('请先选择项目', 'warning');
        return;
    }
    if (!isAnalysisMode()) {
        showToast('兼容性分析模式不支持该功能，请以 analysis 模式启动后使用', 'warning');
        return;
    }

    const projectId = currentProject.projectId;
    document.getElementById('codeGraphQuerySqlModalTitle').textContent =
        '代码图谱查询SQL管理 - ' + (currentProject.description || projectId);
    document.getElementById('codeGraphQuerySqlModal').classList.remove('hidden');
    document.getElementById('codeGraphQuerySqlKeyword').value = '';

    loadCodeGraphQuerySqlList();
}

/**
 * 关闭查询SQL管理模态框
 */
function closeCodeGraphQuerySqlModal() {
    document.getElementById('codeGraphQuerySqlModal').classList.add('hidden');
}

/**
 * 加载查询SQL记录列表
 */
async function loadCodeGraphQuerySqlList() {
    const projectId = currentProject.projectId;
    const keyword = document.getElementById('codeGraphQuerySqlKeyword').value.trim();
    const listEl = document.getElementById('codeGraphQuerySqlList');

    listEl.innerHTML = '<div class="text-center" style="padding:1rem;color:#666;">加载中...</div>';

    try {
        let url = `${API_BASE}/projects/${projectId}/code-graph-query-sql`;
        if (keyword) {
            url += '?scenarioKeyword=' + encodeURIComponent(keyword);
        }
        const resp = await fetch(url);
        const result = await resp.json();
        if (result.code === 200) {
            renderCodeGraphQuerySqlList(result.data.rows || [], result.data.rowCount || 0);
        } else {
            listEl.innerHTML = '<div class="text-center" style="padding:1rem;color:#dc3545;">加载失败: ' + escapeHtml(result.message) + '</div>';
        }
    } catch (e) {
        console.error('加载查询SQL列表失败', e);
        listEl.innerHTML = '<div class="text-center" style="padding:1rem;color:#dc3545;">加载失败</div>';
    }
}

/**
 * 渲染查询SQL记录列表
 */
function renderCodeGraphQuerySqlList(rows, totalCount) {
    const listEl = document.getElementById('codeGraphQuerySqlList');

    if (!rows || rows.length === 0) {
        listEl.innerHTML = '<div class="text-center" style="padding:2rem;color:#666;">暂无预置查询SQL模板</div>';
        return;
    }

    let html = '<table class="record-table"><thead><tr>' +
               '<th style="width:200px;">场景</th>' +
               '<th>SQL语句</th>' +
               '<th style="width:120px;">备注</th>' +
               '<th style="width:140px;">更新时间</th>' +
               '</tr></thead><tbody>';

    for (const row of rows) {
        const sqlTruncated = row.sqlStatement && row.sqlStatement.length > 80
            ? row.sqlStatement.substring(0, 80) + '...' : (row.sqlStatement || '');
        const updateTime = row.updateTime ? formatDateTime(new Date(row.updateTime).getTime()) : '-';

        html += '<tr>' +
                '<td title="' + escapeHtml(row.scenario || '') + '">' + escapeHtml(row.scenario || '') + '</td>' +
                '<td title="' + escapeHtml(row.sqlStatement || '') + '"><code>' + escapeHtml(sqlTruncated) + '</code></td>' +
                '<td title="' + escapeHtml(row.remark || '') + '">' + escapeHtml(row.remark || '-') + '</td>' +
                '<td>' + updateTime + '</td>' +
                '</tr>';
    }

    html += '</tbody></table>';
    html += '<div style="text-align:right;margin-top:0.5rem;color:#666;font-size:0.85rem;">共 ' + totalCount + ' 条预置模板</div>';
    listEl.innerHTML = html;
}

// §四：写功能已移除，以下前端函数已删除（后端无 PUT/DELETE 端点，列表只读）：
//   editCodeGraphQuerySql / saveCodeGraphQuerySql / deleteCodeGraphQuerySql / closeCodeGraphQuerySqlEditModal

// ============ SQL 自动补全 ============

// SQL 关键字列表
const SQL_KEYWORDS = [
    'SELECT', 'FROM', 'WHERE', 'AND', 'OR', 'NOT', 'IN', 'LIKE', 'BETWEEN',
    'IS', 'NULL', 'AS', 'ON', 'JOIN', 'INNER', 'LEFT', 'RIGHT', 'OUTER',
    'CROSS', 'FULL', 'GROUP', 'BY', 'ORDER', 'ASC', 'DESC', 'HAVING',
    'LIMIT', 'OFFSET', 'DISTINCT', 'UNION', 'ALL', 'INSERT', 'INTO',
    'VALUES', 'UPDATE', 'SET', 'DELETE', 'CREATE', 'TABLE', 'DROP',
    'ALTER', 'INDEX', 'VIEW', 'COUNT', 'SUM', 'AVG', 'MIN', 'MAX',
    'EXISTS', 'CASE', 'WHEN', 'THEN', 'ELSE', 'END', 'CAST', 'CONVERT',
    'TRUE', 'FALSE', 'PRIMARY', 'KEY', 'FOREIGN', 'REFERENCES', 'CONSTRAINT',
    'DEFAULT', 'CHECK', 'UNIQUE', 'NOT'
];

// 自动补全状态
let sqlAutocompleteState = {
    visible: false,
    items: [],
    selectedIndex: -1,
    prefix: ''
};

// SQL输入框自动补全是否已初始化（避免重复打开模态框时重复绑定监听器）
let sqlAutocompleteInited = false;

/**
 * 初始化SQL输入框自动补全
 * 仅绑定一次监听器，重复打开模态框不会累积监听器
 */
function initSqlAutocomplete() {
    if (sqlAutocompleteInited) {
        return;
    }
    const sqlInput = document.getElementById('codeGraphSqlInput');
    if (!sqlInput) return;
    sqlAutocompleteInited = true;

    sqlInput.addEventListener('input', function(e) {
        handleSqlInput(this);
    });

    sqlInput.addEventListener('keydown', function(e) {
        if (sqlAutocompleteState.visible) {
            if (e.key === 'ArrowDown') {
                e.preventDefault();
                selectAutocompleteItem(sqlAutocompleteState.selectedIndex + 1);
            } else if (e.key === 'ArrowUp') {
                e.preventDefault();
                selectAutocompleteItem(sqlAutocompleteState.selectedIndex - 1);
            } else if (e.key === 'Enter' || e.key === 'Tab') {
                if (sqlAutocompleteState.selectedIndex >= 0) {
                    e.preventDefault();
                    insertAutocompleteItem(sqlAutocompleteState.items[sqlAutocompleteState.selectedIndex]);
                }
            } else if (e.key === 'Escape') {
                hideSqlAutocomplete();
            }
        }
        // Ctrl+Space 手动触发补全
        if (e.key === ' ' && e.ctrlKey) {
            e.preventDefault();
            handleSqlInput(this);
        }
    });

    // 点击其他区域关闭补全
    document.addEventListener('click', function(e) {
        if (sqlAutocompleteState.visible && !e.target.closest('.sql-autocomplete-popup') && e.target !== sqlInput) {
            hideSqlAutocomplete();
        }
    });
}

/**
 * 处理SQL输入，触发自动补全
 */
function handleSqlInput(textarea) {
    const text = textarea.value;
    const cursorPos = textarea.selectionStart;

    // 获取光标前当前正在输入的单词
    const wordInfo = getCurrentWord(text, cursorPos);

    if (!wordInfo || wordInfo.word.length < 1) {
        hideSqlAutocomplete();
        return;
    }

    // 检查是否在表名.后面（输入列名）
    const beforeDot = text.substring(0, wordInfo.start).trimEnd();
    if (beforeDot.endsWith('.')) {
        // 提取表名（点号前的单词）
        const tableWordInfo = getCurrentWord(text, beforeDot.length - 1);
        if (tableWordInfo && tableWordInfo.word) {
            showColumnAutocomplete(tableWordInfo.word, wordInfo.word, textarea, wordInfo);
            return;
        }
    }

    // 显示关键字+表名补全
    showKeywordAndTableAutocomplete(wordInfo.word, textarea, wordInfo);
}

/**
 * 获取光标位置当前正在输入的单词
 */
function getCurrentWord(text, cursorPos) {
    if (cursorPos <= 0) return null;

    let start = cursorPos - 1;
    while (start >= 0 && /[\w.]/.test(text[start])) {
        start--;
    }
    start++;

    if (start >= cursorPos) return null;

    const word = text.substring(start, cursorPos);
    if (!word) return null;

    return { word: word, start: start, end: cursorPos };
}

/**
 * 显示关键字+表名自动补全
 */
function showKeywordAndTableAutocomplete(prefix, textarea, wordInfo) {
    const lowerPrefix = prefix.toLowerCase();
    const items = [];

    // 匹配SQL关键字
    for (const kw of SQL_KEYWORDS) {
        if (kw.toLowerCase().startsWith(lowerPrefix)) {
            items.push({ text: kw, type: 'keyword', display: kw });
        }
    }

    // 匹配表名
    if (codeGraphCache.tables) {
        for (const t of codeGraphCache.tables) {
            if (t.tableName.toLowerCase().startsWith(lowerPrefix) ||
                getShortTableName(t.tableName).toLowerCase().startsWith(lowerPrefix)) {
                items.push({
                    text: t.tableName,
                    type: 'table',
                    display: t.tableName + (t.comment ? '  (' + t.comment + ')' : '')
                });
            }
        }
    }

    if (items.length === 0) {
        hideSqlAutocomplete();
        return;
    }

    showSqlAutocomplete(items, textarea, wordInfo);
}

/**
 * 显示列名自动补全
 */
async function showColumnAutocomplete(tableName, prefix, textarea, wordInfo) {
    // 查找完整表名（可能用户输入的是简短名）
    let fullTableName = tableName;
    if (codeGraphCache.tables) {
        // 先精确匹配
        const exactMatch = codeGraphCache.tables.find(t => t.tableName === tableName);
        if (!exactMatch) {
            // 尝试通过简短名匹配（加上 jacg_ 前缀和 _appName 后缀）
            const matched = codeGraphCache.tables.find(t =>
                getShortTableName(t.tableName).toLowerCase() === tableName.toLowerCase() ||
                t.tableName.toLowerCase() === tableName.toLowerCase()
            );
            if (matched) {
                fullTableName = matched.tableName;
            }
        }
    }

    // 懒加载列名
    const columns = await getCachedColumns(fullTableName);
    if (!columns || columns.length === 0) {
        hideSqlAutocomplete();
        return;
    }

    const lowerPrefix = prefix.toLowerCase();
    const items = [];
    for (const col of columns) {
        if (col.columnName.toLowerCase().startsWith(lowerPrefix)) {
            items.push({
                text: col.columnName,
                type: 'column',
                display: col.columnName + '  ' + (col.columnType || '') + (col.columnComment ? '  (' + col.columnComment + ')' : '')
            });
        }
    }

    if (items.length === 0) {
        hideSqlAutocomplete();
        return;
    }

    showSqlAutocomplete(items, textarea, wordInfo);
}

/**
 * 显示自动补全弹出框
 */
function showSqlAutocomplete(items, textarea, wordInfo) {
    sqlAutocompleteState.items = items;
    sqlAutocompleteState.selectedIndex = 0;
    sqlAutocompleteState.prefix = wordInfo.word;

    // 创建或获取弹出框
    let popup = document.getElementById('sqlAutocompletePopup');
    if (!popup) {
        popup = document.createElement('div');
        popup.id = 'sqlAutocompletePopup';
        popup.className = 'sql-autocomplete-popup';
        document.body.appendChild(popup);
    }

    // 渲染候选项
    let html = '';
    const maxItems = Math.min(items.length, 15);
    for (let i = 0; i < maxItems; i++) {
        const item = items[i];
        const typeClass = 'sql-ac-type-' + item.type;
        const typeLabel = item.type === 'keyword' ? 'K' : (item.type === 'table' ? 'T' : 'C');
        html += '<div class="sql-ac-item' + (i === 0 ? ' selected' : '') + '" data-index="' + i + '">' +
                 '<span class="sql-ac-type ' + typeClass + '">' + typeLabel + '</span>' +
                 '<span class="sql-ac-text">' + escapeHtml(item.display) + '</span>' +
                 '</div>';
    }
    if (items.length > maxItems) {
        html += '<div class="sql-ac-more">还有 ' + (items.length - maxItems) + ' 项...</div>';
    }
    popup.innerHTML = html;

    // 计算弹出框位置（基于textarea光标位置）
    const textareaRect = textarea.getBoundingClientRect();
    const lineHeight = parseFloat(getComputedStyle(textarea).lineHeight) || 20;

    // 简单估算光标所在行的位置
    const textBeforeCursor = textarea.value.substring(0, textarea.selectionStart);
    const lines = textBeforeCursor.split('\n');
    const currentLine = lines.length - 1;
    const yOffset = currentLine * lineHeight + lineHeight + 5;

    popup.style.left = (textareaRect.left + 10) + 'px';
    popup.style.top = (textareaRect.top + yOffset) + 'px';
    popup.style.display = 'block';

    sqlAutocompleteState.visible = true;

    // 绑定点击事件
    popup.querySelectorAll('.sql-ac-item').forEach(el => {
        el.addEventListener('mousedown', function(e) {
            e.preventDefault();
            const index = parseInt(this.getAttribute('data-index'));
            insertAutocompleteItem(sqlAutocompleteState.items[index]);
        });
    });
}

/**
 * 隐藏自动补全弹出框
 */
function hideSqlAutocomplete() {
    const popup = document.getElementById('sqlAutocompletePopup');
    if (popup) {
        popup.style.display = 'none';
    }
    sqlAutocompleteState.visible = false;
    sqlAutocompleteState.selectedIndex = -1;
}

/**
 * 选择自动补全项（键盘上下键）
 */
function selectAutocompleteItem(index) {
    if (index < 0 || index >= sqlAutocompleteState.items.length) return;

    sqlAutocompleteState.selectedIndex = index;

    const popup = document.getElementById('sqlAutocompletePopup');
    if (!popup) return;

    popup.querySelectorAll('.sql-ac-item').forEach((el, i) => {
        el.classList.toggle('selected', i === index);
    });

    // 确保选中项可见
    const selectedEl = popup.querySelector('.sql-ac-item.selected');
    if (selectedEl) {
        selectedEl.scrollIntoView({ block: 'nearest' });
    }
}

/**
 * 插入自动补全项
 */
function insertAutocompleteItem(item) {
    if (!item) return;

    const textarea = document.getElementById('codeGraphSqlInput');
    const text = textarea.value;
    const cursorPos = textarea.selectionStart;

    // 获取当前单词的位置
    const wordInfo = getCurrentWord(text, cursorPos);
    if (!wordInfo) return;

    // 替换当前单词为补全文本
    const before = text.substring(0, wordInfo.start);
    const after = text.substring(cursorPos);

    // 对于表名补全，如果用户输入的是简短名前缀，替换为完整表名
    const insertText = item.text;

    textarea.value = before + insertText + after;
    const newPos = wordInfo.start + insertText.length;
    textarea.setSelectionRange(newPos, newPos);
    textarea.focus();

    hideSqlAutocomplete();
}
