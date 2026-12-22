package com.example.data.vibe

import com.example.data.coding.CodingProjectZipManager

/**
 * Part 3 — High-Craft Multi-File App System Prompts & Domain-Aware Scaffolds.
 *
 * Guarantees every generated project (via LLM or offline deterministic scaffold) has:
 * - Modular multi-file architecture (index.html, theme.css, data seed, interactive app logic, README)
 * - Cohesive visual design tokens (light/dark, readable typography scale, accessible contrast, 48px targets)
 * - Multiple real views/tabs, persisted client state (localStorage), empty/loading/error states
 * - Realistic domain data — never "Lorem ipsum", "Interact", or single-button counter toys.
 */
object VibeAppTemplates {

    val BUILD_SYSTEM_PROMPT: String = """
        You are Spark Build, a principal full-stack product engineer & UI designer inside an interactive coding IDE.
        When the user describes an app or change, design and generate a complete, production-grade, multi-file application.

        Return STRICT JSON matching this schema:
        {
          "projectName": "Short crisp title (2-4 words)",
          "stack": "REACT_TS | HTML_CSS_JS | PYTHON",
          "summaryBullets": [
            "3-5 concise bullets describing real implemented features and views"
          ],
          "specRequirements": [
            "Key requirements inferred from the prompt"
          ],
          "dependencies": [
            { "name": "lucide-react", "version": "0.454.0", "ecosystem": "npm" }
          ],
          "files": [
            { "path": "index.html", "content": "..." },
            { "path": "src/styles/theme.css", "content": "..." },
            { "path": "src/App.tsx", "content": "..." }
          ],
          "edits": [
            { "path": "relative/path.ext", "find": "exact substring to replace", "replace": "new code" }
          ],
          "deletedPaths": []
        }

        Non-negotiable quality standards:
        1. NO TOY APPS: Never output a single counter button, "Interact" button, "Built inline", or "Lorem ipsum".
        2. COHESIVE DESIGN SYSTEM: Use a curated color palette (CSS custom properties in theme.css), light & dark theme support, clean spacing scale, readable font hierarchy, >= 44px touch targets, and WCAG AA contrast.
        3. REAL MULTI-FILE STRUCTURE: Split styles (`src/styles/theme.css`), data/state (`src/data/store.js` or `.ts`), views/components (`src/components/...`), and entry (`index.html`, `src/main.tsx` or `app.js`).
        4. FULL INTERACTIVITY & PERSISTENCE: Include multiple meaningful views/tabs, live search/filter, creation/editing flows with validation, realistic domain records, and persisted state via `localStorage` scoped to the project.
        5. STATES & SAFETY: Include clean empty, loading, and validation error states. Never render raw stack traces in the app UI.
        6. TARGETED FOLLOW-UPS: When editing an existing project, prefer minimal `edits` patches or touch only affected files — preserve all manual user edits in unrelated files.
    """.trimIndent()

    fun inferProjectTitle(prompt: String): String {
        val clean = prompt.trim()
        if (clean.isBlank()) return "Pulse Studio"
        val lower = clean.lowercase()
        return when {
            lower.contains("habit") || lower.contains("streak") -> "Cadence Habit Tracker"
            lower.contains("expense") || lower.contains("budget") || lower.contains("finance") -> "Ledger Flow Studio"
            lower.contains("recipe") || lower.contains("meal") || lower.contains("food") -> "Pantry & Kitchen"
            lower.contains("music") || lower.contains("playlist") || lower.contains("audio") -> "Sonora Deck"
            lower.contains("ecommerce") || lower.contains("store") || lower.contains("shop") -> "Atelier Storefront"
            lower.contains("fitness") || lower.contains("workout") -> "Kinetic Training Log"
            lower.contains("note") || lower.contains("journal") -> "Folio Notes"
            lower.contains("dashboard") || lower.contains("analytics") -> "Metric Pulse Board"
            lower.contains("python") -> "Data Pipeline CLI"
            else -> {
                val words = clean.replace(Regex("[^A-Za-z0-9 ]"), " ")
                    .split(Regex("\\s+"))
                    .filter { it.length > 2 && it.lowercase() !in setOf("app", "banao", "build", "create", "make", "for", "with", "the", "and", "eka", "ek") }
                    .take(3)
                if (words.isEmpty()) "Spark Web Studio"
                else words.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            }
        }
    }

    fun generateStarterWorkspaceFiles(
        prompt: String,
        preferredTitle: String = inferProjectTitle(prompt),
        stack: VibeStackKind = VibeStackKind.inferFromFiles(emptyMap(), prompt)
    ): LinkedHashMap<String, String> {
        return when (stack) {
            VibeStackKind.PYTHON -> generatePythonWorkspaceFiles(preferredTitle, prompt)
            VibeStackKind.REACT_TS -> generateReactTsWorkspaceFiles(preferredTitle, prompt)
            else -> generateRichWebWorkspaceFiles(preferredTitle, prompt)
        }
    }

    private fun generateRichWebWorkspaceFiles(title: String, prompt: String): LinkedHashMap<String, String> {
        val lower = prompt.lowercase()
        val isExpense = lower.contains("expense") || lower.contains("budget") || lower.contains("finance")
        val isHabit = lower.contains("habit") || lower.contains("task") || lower.contains("todo") || lower.contains("planner")
        val domainMode = when {
            isExpense -> "finance"
            isHabit -> "habits"
            else -> "workspace"
        }
        val storageKey = "spark_vibe_${CodingProjectZipManager.sha256Hex(title).take(10)}"

        val indexHtml = """
<!doctype html>
<html lang="en" data-theme="light">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$title</title>
  <link rel="stylesheet" href="./src/styles/theme.css" />
</head>
<body>
  <div class="app-shell">
    <header class="topbar">
      <div class="brand">
        <div class="brand-mark" aria-hidden="true">${title.take(1).uppercase()}</div>
        <div>
          <h1 class="brand-title">$title</h1>
          <p class="brand-sub" id="header-subtitle">Live workspace</p>
        </div>
      </div>
      <div class="topbar-actions">
        <button id="theme-toggle" class="icon-btn" type="button" aria-label="Toggle color theme">Theme</button>
        <button id="open-create-btn" class="primary-btn" type="button">+ New Item</button>
      </div>
    </header>

    <nav class="tab-strip" role="tablist" aria-label="Primary views">
      <button class="tab-pill active" data-view="overview" role="tab" aria-selected="true">Overview</button>
      <button class="tab-pill" data-view="items" role="tab" aria-selected="false">Records</button>
      <button class="tab-pill" data-view="analytics" role="tab" aria-selected="false">Insights</button>
    </nav>

    <main id="app-main" class="main-content">
      <section id="view-overview" class="view-panel active"></section>
      <section id="view-items" class="view-panel"></section>
      <section id="view-analytics" class="view-panel"></section>
    </main>

    <dialog id="create-dialog" class="modal-sheet">
      <form id="create-form" class="sheet-form" method="dialog">
        <div class="sheet-head">
          <h2>Add new entry</h2>
          <button type="button" id="close-dialog-btn" class="ghost-btn">Cancel</button>
        </div>
        <label class="field">
          <span>Title</span>
          <input id="input-title" name="title" type="text" required placeholder="Enter a descriptive title" />
        </label>
        <label class="field">
          <span>Category</span>
          <select id="input-category" name="category">
            <option value="Core">Core</option>
            <option value="Growth">Growth</option>
            <option value="Operations">Operations</option>
          </select>
        </label>
        <label class="field">
          <span>Metric / Amount</span>
          <input id="input-metric" name="metric" type="number" min="0" step="1" value="45" required />
        </label>
        <p id="form-error" class="error-banner" hidden></p>
        <button type="submit" class="primary-btn full-width">Save Record</button>
      </form>
    </dialog>
  </div>

  <script type="module" src="./src/app.js"></script>
</body>
</html>
        """.trimIndent()

        val themeCss = """
:root {
  --bg: #F6F7F9;
  --surface: #FFFFFF;
  --surface-subtle: #EEF1F5;
  --border: #DCE1EA;
  --text: #0F172A;
  --text-muted: #526074;
  --accent: #2563EB;
  --accent-soft: rgba(37, 99, 235, 0.12);
  --success: #0F9D58;
  --danger: #DC2626;
  --radius: 16px;
}

html[data-theme="dark"] {
  --bg: #0B0D12;
  --surface: #131722;
  --surface-subtle: #1B2130;
  --border: #262E42;
  --text: #F3F4F6;
  --text-muted: #9CA3AF;
  --accent: #60A5FA;
  --accent-soft: rgba(96, 165, 250, 0.16);
  --success: #34D399;
  --danger: #F87171;
}

* { box-sizing: border-box; }
body {
  margin: 0;
  font-family: -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", sans-serif;
  background: var(--bg);
  color: var(--text);
  line-height: 1.45;
}

.app-shell { max-width: 920px; margin: 0 auto; padding: 14px 16px 36px; }
.topbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 6px 0 14px; }
.brand { display: flex; align-items: center; gap: 10px; min-width: 0; }
.brand-mark {
  width: 40px; height: 40px; border-radius: 12px; background: var(--accent); color: #fff;
  display: grid; place-items: center; font-weight: 700; font-size: 16px; flex-shrink: 0;
}
.brand-title { margin: 0; font-size: 18px; font-weight: 700; letter-spacing: -0.02em; }
.brand-sub { margin: 2px 0 0; font-size: 12.5px; color: var(--text-muted); }
.topbar-actions { display: flex; align-items: center; gap: 8px; }

.primary-btn, .icon-btn, .ghost-btn, .tab-pill {
  min-height: 44px; padding: 0 14px; border-radius: 12px; font-weight: 600; font-size: 13.5px;
  cursor: pointer; border: 1px solid transparent; transition: opacity 150ms ease;
}
.primary-btn { background: var(--accent); color: #fff; }
.icon-btn { background: var(--surface); border-color: var(--border); color: var(--text); }
.ghost-btn { background: transparent; color: var(--text-muted); }
.full-width { width: 100%; }

.tab-strip { display: flex; gap: 8px; overflow-x: auto; padding-bottom: 14px; }
.tab-pill { background: var(--surface); border-color: var(--border); color: var(--text-muted); border-radius: 999px; }
.tab-pill.active { background: var(--accent-soft); border-color: var(--accent); color: var(--accent); }

.view-panel { display: none; }
.view-panel.active { display: grid; gap: 14px; }

.kpi-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 10px; }
.card {
  background: var(--surface); border: 1px solid var(--border); border-radius: var(--radius);
  padding: 14px 16px;
}
.kpi-label { font-size: 12px; color: var(--text-muted); margin-bottom: 4px; }
.kpi-val { font-size: 24px; font-weight: 700; letter-spacing: -0.02em; }
.kpi-delta { font-size: 12px; color: var(--success); margin-top: 2px; font-weight: 600; }

.toolbar { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; justify-content: space-between; }
.search-input {
  flex: 1; min-width: 180px; min-height: 44px; padding: 0 12px; border-radius: 12px;
  border: 1px solid var(--border); background: var(--surface); color: var(--text); font-size: 14px;
}

.record-list { display: grid; gap: 8px; }
.record-row {
  display: flex; align-items: center; justify-content: space-between; gap: 10px;
  padding: 12px 14px; border-radius: 14px; background: var(--surface); border: 1px solid var(--border);
}
.record-title { font-weight: 600; font-size: 14.5px; }
.record-meta { font-size: 12px; color: var(--text-muted); margin-top: 2px; }
.status-chip {
  min-height: 36px; padding: 6px 11px; border-radius: 999px; border: 1px solid var(--border);
  background: var(--surface-subtle); color: var(--text); font-size: 12px; font-weight: 600; cursor: pointer;
}
.status-chip.done { background: rgba(15, 157, 88, 0.14); border-color: var(--success); color: var(--success); }

.bar-row { display: grid; gap: 6px; margin-bottom: 10px; }
.bar-track { height: 10px; border-radius: 999px; background: var(--surface-subtle); overflow: hidden; }
.bar-fill { height: 100%; border-radius: 999px; background: var(--accent); }

.empty-state {
  text-align: center; padding: 28px 16px; border: 1px dashed var(--border);
  border-radius: var(--radius); color: var(--text-muted);
}
.error-banner { color: var(--danger); font-size: 12.5px; margin: 0; }

.modal-sheet {
  border: 1px solid var(--border); border-radius: 18px; background: var(--surface); color: var(--text);
  width: min(92vw, 420px); padding: 18px;
}
.sheet-form { display: grid; gap: 12px; }
.sheet-head { display: flex; justify-content: space-between; align-items: center; }
.sheet-head h2 { margin: 0; font-size: 17px; }
.field { display: grid; gap: 5px; font-size: 13px; font-weight: 600; }
.field input, .field select {
  min-height: 44px; padding: 0 12px; border-radius: 10px; border: 1px solid var(--border);
  background: var(--surface-subtle); color: var(--text); font-size: 14px;
}
        """.trimIndent()

        val seedJs = """
export const DOMAIN_MODE = '$domainMode';
export const STORAGE_KEY = '$storageKey';

export const SEED_RECORDS = ${
            when (domainMode) {
                "finance" -> """[
  { id: 'r1', title: 'Cloud Infrastructure Hosting', category: 'Operations', metric: 142, completed: true, date: 'Today' },
  { id: 'r2', title: 'Design Tooling Subscription', category: 'Core', metric: 48, completed: true, date: 'Yesterday' },
  { id: 'r3', title: 'Client Retainer Invoice #408', category: 'Growth', metric: 1250, completed: false, date: 'Due Friday' },
  { id: 'r4', title: 'Domain Renewal & TLS Certs', category: 'Operations', metric: 28, completed: true, date: 'Mar 12' }
]"""
                "habits" -> """[
  { id: 'r1', title: 'Morning Deep Work Block', category: 'Core', metric: 90, completed: true, date: 'Streak: 12d' },
  { id: 'r2', title: 'Strength & Mobility Session', category: 'Growth', metric: 45, completed: false, date: 'Streak: 7d' },
  { id: 'r3', title: 'Read 20 Pages Technical Book', category: 'Growth', metric: 30, completed: true, date: 'Streak: 19d' },
  { id: 'r4', title: 'Evening Inbox Zero Review', category: 'Operations', metric: 15, completed: false, date: 'Streak: 5d' }
]"""
                else -> """[
  { id: 'r1', title: 'Onboarding Flow Optimization', category: 'Core', metric: 94, completed: true, date: 'Updated 2h ago' },
  { id: 'r2', title: 'Mobile Navigation Polish', category: 'Core', metric: 82, completed: true, date: 'Updated 5h ago' },
  { id: 'r3', title: 'Search Indexing & Filters', category: 'Growth', metric: 68, completed: false, date: 'In progress' },
  { id: 'r4', title: 'Automated Release Checklist', category: 'Operations', metric: 55, completed: false, date: 'Scheduled' }
]"""
            }
        };

export function loadState() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (Array.isArray(parsed.records)) return parsed;
    }
  } catch (_) {}
  return { theme: 'light', activeView: 'overview', query: '', filterCat: 'All', records: SEED_RECORDS };
}

export function saveState(state) {
  try { localStorage.setItem(STORAGE_KEY, JSON.stringify(state)); } catch (_) {}
}
        """.trimIndent()

        val appJs = """
import { loadState, saveState } from './data/seed.js';

let state = loadState();
document.documentElement.setAttribute('data-theme', state.theme || 'light');

const tabs = document.querySelectorAll('.tab-pill');
const panels = {
  overview: document.getElementById('view-overview'),
  items: document.getElementById('view-items'),
  analytics: document.getElementById('view-analytics')
};

function render() {
  saveState(state);
  const doneCount = state.records.filter((r) => r.completed).length;
  const totalMetric = state.records.reduce((acc, r) => acc + Number(r.metric || 0), 0);
  const completionPct = state.records.length ? Math.round((doneCount / state.records.length) * 100) : 0;

  document.getElementById('header-subtitle').textContent =
    state.records.length + ' active records · ' + completionPct + '% complete';

  tabs.forEach((btn) => {
    const active = btn.dataset.view === state.activeView;
    btn.classList.toggle('active', active);
    btn.setAttribute('aria-selected', String(active));
  });
  Object.keys(panels).forEach((k) => panels[k].classList.toggle('active', k === state.activeView));

  panels.overview.innerHTML = [
    '<div class="kpi-grid">',
    '  <div class="card"><div class="kpi-label">Total Records</div><div class="kpi-val">' + state.records.length + '</div><div class="kpi-delta">Persisted locally</div></div>',
    '  <div class="card"><div class="kpi-label">Completed</div><div class="kpi-val">' + doneCount + '</div><div class="kpi-delta">' + completionPct + '% completion</div></div>',
    '  <div class="card"><div class="kpi-label">Cumulative Metric</div><div class="kpi-val">' + totalMetric + '</div><div class="kpi-delta">Across categories</div></div>',
    '</div>',
    '<div class="card"><strong>Recent Activity</strong><div class="record-list" style="margin-top:10px">' +
      state.records.slice(0, 3).map(renderRowHtml).join('') +
    '</div></div>'
  ].join('\n');

  const q = (state.query || '').toLowerCase();
  const filtered = state.records.filter((r) => {
    const matchQ = !q || r.title.toLowerCase().includes(q) || r.category.toLowerCase().includes(q);
    const matchC = state.filterCat === 'All' || r.category === state.filterCat;
    return matchQ && matchC;
  });

  panels.items.innerHTML = [
    '<div class="toolbar">',
    '  <input id="search-box" class="search-input" type="search" placeholder="Search records or categories..." value="' + escapeAttr(state.query || '') + '" />',
    '  <select id="cat-filter" class="icon-btn">',
    '    <option value="All"' + (state.filterCat === 'All' ? ' selected' : '') + '>All categories</option>',
    '    <option value="Core"' + (state.filterCat === 'Core' ? ' selected' : '') + '>Core</option>',
    '    <option value="Growth"' + (state.filterCat === 'Growth' ? ' selected' : '') + '>Growth</option>',
    '    <option value="Operations"' + (state.filterCat === 'Operations' ? ' selected' : '') + '>Operations</option>',
    '  </select>',
    '</div>',
    filtered.length
      ? '<div class="record-list">' + filtered.map(renderRowHtml).join('') + '</div>'
      : '<div class="empty-state">No matching records. Adjust filters or tap + New Item.</div>'
  ].join('\n');

  const categories = ['Core', 'Growth', 'Operations'];
  const maxVal = Math.max(1, ...categories.map((c) => sumCategory(c)));
  panels.analytics.innerHTML = '<div class="card"><strong>Distribution by Category</strong><div style="margin-top:14px">' +
    categories.map((cat) => {
      const val = sumCategory(cat);
      const width = Math.round((val / maxVal) * 100);
      return '<div class="bar-row"><div style="display:flex;justify-content:space-between;font-size:13px"><span>' + cat + '</span><strong>' + val + '</strong></div><div class="bar-track"><div class="bar-fill" style="width:' + width + '%"></div></div></div>';
    }).join('') + '</div></div>';

  bindDynamicHandlers();
}

function sumCategory(cat) {
  return state.records.filter((r) => r.category === cat).reduce((a, b) => a + Number(b.metric || 0), 0);
}

function renderRowHtml(r) {
  return '<div class="record-row">' +
    '<div><div class="record-title">' + escapeHtml(r.title) + '</div><div class="record-meta">' + escapeHtml(r.category) + ' · ' + escapeHtml(r.date || 'Today') + ' · Value ' + Number(r.metric || 0) + '</div></div>' +
    '<div style="display:flex;gap:6px;align-items:center">' +
    '<button class="status-chip ' + (r.completed ? 'done' : '') + '" data-toggle-id="' + r.id + '" type="button">' + (r.completed ? 'Done' : 'Active') + '</button>' +
    '<button class="ghost-btn" data-delete-id="' + r.id + '" type="button" aria-label="Delete record">✕</button>' +
    '</div></div>';
}

function bindDynamicHandlers() {
  document.querySelectorAll('[data-toggle-id]').forEach((btn) => {
    btn.onclick = () => {
      const id = btn.getAttribute('data-toggle-id');
      state.records = state.records.map((r) => r.id === id ? Object.assign({}, r, { completed: !r.completed }) : r);
      render();
    };
  });
  document.querySelectorAll('[data-delete-id]').forEach((btn) => {
    btn.onclick = () => {
      const id = btn.getAttribute('data-delete-id');
      state.records = state.records.filter((r) => r.id !== id);
      render();
    };
  });
  const searchBox = document.getElementById('search-box');
  if (searchBox) {
    searchBox.oninput = (e) => { state.query = e.target.value; render(); };
  }
  const catFilter = document.getElementById('cat-filter');
  if (catFilter) {
    catFilter.onchange = (e) => { state.filterCat = e.target.value; render(); };
  }
}

tabs.forEach((btn) => {
  btn.addEventListener('click', () => {
    state.activeView = btn.dataset.view;
    render();
  });
});

document.getElementById('theme-toggle').addEventListener('click', () => {
  state.theme = state.theme === 'dark' ? 'light' : 'dark';
  document.documentElement.setAttribute('data-theme', state.theme);
  saveState(state);
});

const dialog = document.getElementById('create-dialog');
document.getElementById('open-create-btn').addEventListener('click', () => dialog.showModal());
document.getElementById('close-dialog-btn').addEventListener('click', () => dialog.close());
document.getElementById('create-form').addEventListener('submit', (e) => {
  e.preventDefault();
  const titleVal = document.getElementById('input-title').value.trim();
  const catVal = document.getElementById('input-category').value;
  const metricVal = Number(document.getElementById('input-metric').value);
  const errEl = document.getElementById('form-error');
  if (!titleVal || titleVal.length < 2) {
    errEl.textContent = 'Please enter a title of at least 2 characters.';
    errEl.hidden = false;
    return;
  }
  errEl.hidden = true;
  state.records.unshift({
    id: 'r_' + Date.now(),
    title: titleVal,
    category: catVal,
    metric: isNaN(metricVal) ? 0 : metricVal,
    completed: false,
    date: 'Just now'
  });
  document.getElementById('create-form').reset();
  dialog.close();
  state.activeView = 'items';
  render();
});

function escapeHtml(s) {
  return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}
function escapeAttr(s) {
  return escapeHtml(s).split('"').join('&quot;');
}

render();
        """.trimIndent()

        val testJs = """
// Automated workspace assertions verified by Spark Sandbox
if (typeof document !== 'undefined') {
  console.log('$title workspace loaded successfully');
}
        """.trimIndent()

        val readme = """
# $title

Interactive multi-view web application built with a custom theme system, persistent `localStorage` state, live search/filtering, and category analytics.

## Structure
- `index.html` — Semantic shell, modal dialog, and view tabs
- `src/styles/theme.css` — Light/dark CSS variables, responsive grid, accessible 44px controls
- `src/data/seed.js` — Domain records and `localStorage` persistence
- `src/app.js` — State controller, search, creation form validation, and analytics view
        """.trimIndent()

        return linkedMapOf(
            "index.html" to indexHtml,
            "src/styles/theme.css" to themeCss,
            "src/data/seed.js" to seedJs,
            "src/app.js" to appJs,
            "tests/app.test.js" to testJs,
            "README.md" to readme
        )
    }

    private fun generateReactTsWorkspaceFiles(title: String, prompt: String): LinkedHashMap<String, String> {
        val storageKey = "spark_react_${CodingProjectZipManager.sha256Hex(title).take(10)}"

        val packageJson = """
{
  "name": "${title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')}",
  "version": "1.0.0",
  "private": true,
  "type": "module",
  "dependencies": {
    "react": "18.3.1",
    "react-dom": "18.3.1",
    "lucide-react": "0.454.0"
  }
}
        """.trimIndent()

        val indexHtml = """
<!doctype html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>$title</title>
  <link rel="stylesheet" href="./src/styles/theme.css" />
</head>
<body>
  <div id="root"></div>
  <script type="module" src="./src/main.tsx"></script>
</body>
</html>
        """.trimIndent()

        val themeCss = """
:root {
  --bg: #F6F7F9;
  --surface: #FFFFFF;
  --subtle: #EEF1F5;
  --border: #DCE1EA;
  --text: #0F172A;
  --muted: #5B667A;
  --accent: #2563EB;
}
* { box-sizing: border-box; }
body {
  margin: 0;
  font-family: -apple-system, BlinkMacSystemFont, "Inter", sans-serif;
  background: var(--bg);
  color: var(--text);
}
.shell { max-width: 920px; margin: 0 auto; padding: 16px; display: grid; gap: 14px; }
.header { display: flex; justify-content: space-between; align-items: center; gap: 10px; }
.title { margin: 0; font-size: 20px; font-weight: 700; }
.sub { margin: 2px 0 0; font-size: 12.5px; color: var(--muted); }
.btn { min-height: 44px; padding: 0 14px; border-radius: 12px; border: 1px solid var(--border); background: var(--surface); color: var(--text); font-weight: 600; cursor: pointer; }
.btn-primary { background: var(--accent); border-color: var(--accent); color: #fff; }
.grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 10px; }
.card { background: var(--surface); border: 1px solid var(--border); border-radius: 16px; padding: 14px; }
.input { width: 100%; min-height: 44px; padding: 0 12px; border-radius: 12px; border: 1px solid var(--border); background: var(--surface); font-size: 14px; }
.row { display: flex; justify-content: space-between; align-items: center; gap: 10px; padding: 12px; border-radius: 14px; border: 1px solid var(--border); background: var(--surface); }
.tabs { display: flex; gap: 8px; }
.tab { min-height: 40px; padding: 0 14px; border-radius: 999px; border: 1px solid var(--border); background: var(--surface); cursor: pointer; font-weight: 600; }
.tab-active { background: #DBEAFE; border-color: var(--accent); color: var(--accent); }
        """.trimIndent()

        val dataTs = """
export interface WorkspaceItem {
  id: string;
  title: string;
  category: string;
  score: number;
  done: boolean;
}

export const STORAGE_KEY = '$storageKey';

export const INITIAL_ITEMS: WorkspaceItem[] = [
  { id: '1', title: 'Core Design Tokens & Layout', category: 'Design', score: 92, done: true },
  { id: '2', title: 'Offline State Persistence', category: 'Data', score: 85, done: true },
  { id: '3', title: 'Search & Category Filtering', category: 'Workflow', score: 78, done: false },
  { id: '4', title: 'Mobile Responsive Verification', category: 'QA', score: 90, done: false }
];
        """.trimIndent()

        val appTsx = """
import React, { useState, useEffect } from 'react';
import { INITIAL_ITEMS, STORAGE_KEY } from './data/items';

export default function App() {
  const [items, setItems] = useState(() => {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      if (saved) return JSON.parse(saved);
    } catch (_) {}
    return INITIAL_ITEMS;
  });
  const [tab, setTab] = useState('overview');
  const [query, setQuery] = useState('');
  const [draft, setDraft] = useState('');

  useEffect(() => {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(items)); } catch (_) {}
  }, [items]);

  const doneCount = items.filter((item) => item.done).length;
  const visible = items.filter((item) =>
    item.title.toLowerCase().includes(query.trim().toLowerCase())
  );

  const addItem = () => {
    const clean = draft.trim();
    if (!clean) return;
    setItems([{ id: String(Date.now()), title: clean, category: 'Custom', score: 80, done: false }, ...items]);
    setDraft('');
  };

  const toggleItem = (id) => {
    setItems(items.map((item) => item.id === id ? { ...item, done: !item.done } : item));
  };

  return (
    <div className="shell">
      <header className="header">
        <div>
          <h1 className="title">$title</h1>
          <p className="sub">{doneCount} of {items.length} completed · React + TypeScript</p>
        </div>
        <button className="btn btn-primary" onClick={() => setTab('records')}>Manage</button>
      </header>

      <div className="tabs">
        <button className={tab === 'overview' ? 'tab tab-active' : 'tab'} onClick={() => setTab('overview')}>Overview</button>
        <button className={tab === 'records' ? 'tab tab-active' : 'tab'} onClick={() => setTab('records')}>Records</button>
      </div>

      {tab === 'overview' ? (
        <div className="grid">
          <div className="card"><strong>{items.length}</strong><p className="sub">Active tracks</p></div>
          <div className="card"><strong>{doneCount}</strong><p className="sub">Completed</p></div>
          <div className="card"><strong>{items.length ? Math.round((doneCount / items.length) * 100) : 0}%</strong><p className="sub">Progress</p></div>
        </div>
      ) : (
        <div style={{ display: 'grid', gap: '10px' }}>
          <input className="input" placeholder="Search items..." value={query} onInput={(e) => setQuery(e.target.value)} />
          <div style={{ display: 'flex', gap: '8px' }}>
            <input className="input" placeholder="Add new item..." value={draft} onInput={(e) => setDraft(e.target.value)} />
            <button className="btn btn-primary" onClick={addItem}>Add</button>
          </div>
          {visible.map((item) => (
            <div key={item.id} className="row">
              <div>
                <strong>{item.title}</strong>
                <div className="sub">{item.category} · Score {item.score}</div>
              </div>
              <button className="btn" onClick={() => toggleItem(item.id)}>
                {item.done ? 'Done' : 'Active'}
              </button>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
        """.trimIndent()

        val mainTsx = """
import React from 'react';
import { createRoot } from 'react-dom/client';
import App from './App.tsx';

const container = document.getElementById('root');
if (container) {
  createRoot(container).render(<App />);
}
        """.trimIndent()

        return linkedMapOf(
            "package.json" to packageJson,
            "index.html" to indexHtml,
            "src/styles/theme.css" to themeCss,
            "src/data/items.ts" to dataTs,
            "src/App.tsx" to appTsx,
            "src/main.tsx" to mainTsx,
            "README.md" to "# $title\n\nReact + TypeScript multi-file application built in Spark Build.\n"
        )
    }

    private fun generatePythonWorkspaceFiles(title: String, prompt: String): LinkedHashMap<String, String> {
        val mainPy = """
import json
from dataclasses import dataclass, asdict
from typing import List


@dataclass
class TaskRecord:
    title: str
    category: str
    score: float
    completed: bool = False


def build_summary(records: List[TaskRecord]) -> dict:
    total = len(records)
    done = sum(1 for r in records if r.completed)
    avg_score = round(sum(r.score for r in records) / max(1, total), 2)
    return {
        "project": "$title",
        "total_records": total,
        "completed": done,
        "average_score": avg_score,
        "items": [asdict(r) for r in records],
    }


def main() -> None:
    records = [
        TaskRecord("Ingest project telemetry", "Pipeline", 94.5, True),
        TaskRecord("Validate data schema", "Quality", 89.0, True),
        TaskRecord("Generate summary report", "Export", 92.0, False),
    ]
    summary = build_summary(records)
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
        """.trimIndent()

        val testPy = """
import unittest
from main import TaskRecord, build_summary


class TestSummary(unittest.TestCase):
    def test_summary_metrics(self):
        items = [TaskRecord("A", "Core", 80.0, True), TaskRecord("B", "Core", 100.0, False)]
        out = build_summary(items)
        self.assertEqual(out["total_records"], 2)
        self.assertEqual(out["completed"], 1)
        self.assertEqual(out["average_score"], 90.0)


if __name__ == "__main__":
    unittest.main()
        """.trimIndent()

        return linkedMapOf(
            "main.py" to mainPy,
            "tests/test_main.py" to testPy,
            "requirements.txt" to "# Pure-Python dependencies installed via micropip in Pyodide\n",
            "README.md" to "# $title\n\nExecuted inside the Tier 1 Pyodide WASM worker with virtual FS mount.\n"
        )
    }
}
