package com.example.data.vibe

import android.content.Context
import com.example.data.agent.DetectedTechStack
import com.example.data.agent.InlineCodeExecutionEngine
import com.example.data.coding.CodingWorkspaceProject
import com.example.data.coding.CodingFileNode
import com.example.data.coding.CodingLanguage
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * Bounded persistent disk cache for ESM CDN modules, esbuild-wasm, and Pyodide WASM assets.
 * Uses atomic writes (temp -> sync -> rename) and evicts oldest entries above MAX_CACHE_BYTES.
 */
object VibeDiskAssetCache {
    private const val ROOT_DIR = "spark_vibe_cache"
    private const val MAX_CACHE_BYTES = 48L * 1024L * 1024L

    fun cacheDir(context: Context, bucket: String): File {
        val safeBucket = bucket.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(File(context.applicationContext.filesDir, ROOT_DIR), safeBucket).apply { mkdirs() }
    }

    fun keyForUrl(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(url.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun readCachedBytes(context: Context, bucket: String, url: String): ByteArray? {
        val file = File(cacheDir(context, bucket), keyForUrl(url))
        if (!file.exists() || !file.isFile) return null
        file.setLastModified(System.currentTimeMillis())
        return runCatching { file.readBytes() }.getOrNull()
    }

    fun writeCachedBytes(context: Context, bucket: String, url: String, bytes: ByteArray) {
        if (bytes.isEmpty() || bytes.size > 24 * 1024 * 1024) return
        val dir = cacheDir(context, bucket)
        val target = File(dir, keyForUrl(url))
        val tmp = File(dir, "${target.name}.tmp")
        runCatching {
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            trimBucketIfNeeded(context)
        }.onFailure {
            runCatching { tmp.delete() }
        }
    }

    fun totalCacheSizeBytes(context: Context): Long {
        val root = File(context.applicationContext.filesDir, ROOT_DIR)
        if (!root.exists()) return 0L
        return root.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.sumOf { it.length() }
    }

    fun clearAll(context: Context) {
        val root = File(context.applicationContext.filesDir, ROOT_DIR)
        runCatching { root.deleteRecursively() }
    }

    private fun trimBucketIfNeeded(context: Context) {
        val root = File(context.applicationContext.filesDir, ROOT_DIR)
        if (!root.exists()) return
        val files = root.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".tmp") }
            .sortedBy { it.lastModified() }
            .toMutableList()
        var total = files.sumOf { it.length() }
        var idx = 0
        while (total > MAX_CACHE_BYTES && idx < files.size) {
            val f = files[idx++]
            val len = f.length()
            if (f.delete()) {
                total -= len
            }
        }
    }
}

/**
 * Tier 1 local multi-file bundler & local-origin preparer:
 * - Serves multi-file HTML/CSS/JS on a shared local origin (no single-file hacks).
 * - Transpiles TypeScript / JSX / TSX modules to browser ES modules, resolving local imports
 *   and building an ESM import map with persistent disk caching + offline React JSX shim fallback.
 * - Generates an instrumented Pyodide WASM worker runner page for Python projects.
 */
object VibeLocalBundler {

    fun bundleProject(
        context: Context,
        projectId: String,
        files: Map<String, String>,
        dependencies: List<VibeDependency> = emptyList(),
        envVars: Map<String, String> = emptyMap(),
        isOnline: Boolean = false
    ): VibePreviewBundle {
        val stack = VibeStackKind.inferFromFiles(files)
        val originUrl = if (stack == VibeStackKind.PYTHON && !files.containsKey("index.html")) {
            VibeSandboxOrigin.pyodideRunnerUrl(projectId)
        } else {
            VibeSandboxOrigin.entryUrlFor(projectId)
        }

        // Static syntax diagnostics using existing verified inspector
        val tempProject = CodingWorkspaceProject(
            projectId = projectId,
            name = projectId,
            primaryLanguage = when (stack) {
                VibeStackKind.PYTHON -> CodingLanguage.PYTHON
                VibeStackKind.REACT_TS -> CodingLanguage.TYPESCRIPT
                else -> CodingLanguage.HTML_JS_CSS
            },
            files = files.mapValues { (path, content) ->
                CodingFileNode(relativePath = path, content = content, sha256 = "")
            }
        )
        val detectedTech = when (stack) {
            VibeStackKind.PYTHON -> DetectedTechStack.PYTHON
            VibeStackKind.REACT_TS -> DetectedTechStack.REACT
            else -> DetectedTechStack.HTML_CSS_JS
        }
        val staticDiagnostics = InlineCodeExecutionEngine.inspectRealProjectErrors(tempProject, detectedTech)

        if (stack == VibeStackKind.PYTHON && !files.containsKey("index.html")) {
            val pyHtml = buildPyodideRunnerHtml(projectId, files)
            return VibePreviewBundle(
                projectId = projectId,
                originUrl = originUrl,
                entryHtml = pyHtml,
                transpiledAssets = emptyMap(),
                rawFiles = files,
                importMapJson = "{}",
                staticErrors = staticDiagnostics,
                engineUsed = "Pyodide WASM Worker",
                runtimeTier = VibeRuntimeTier.TIER1_LOCAL
            )
        }

        val transpiled = linkedMapOf<String, String>()
        val isReactOrTs = stack == VibeStackKind.REACT_TS ||
            files.keys.any { it.endsWith(".tsx") || it.endsWith(".ts") || it.endsWith(".jsx") }

        val importMapJson = buildImportMapJson(files, dependencies, isOnline = isOnline)

        // Transpile TS/TSX/JSX files to ES modules & map CSS imports
        files.forEach { (path, content) ->
            when {
                path.endsWith(".tsx", ignoreCase = true) ||
                    path.endsWith(".jsx", ignoreCase = true) ||
                    path.endsWith(".ts", ignoreCase = true) -> {
                    val compiledJs = transpileTypeScriptAndJsx(content, path)
                    transpiled[path] = compiledJs
                    val noExt = path.substringBeforeLast('.')
                    transpiled["$noExt.js"] = compiledJs
                }
                path.endsWith(".js", ignoreCase = true) || path.endsWith(".mjs", ignoreCase = true) -> {
                    transpiled[path] = rewriteRelativeModuleExtensions(content)
                }
            }
        }

        if (isReactOrTs) {
            transpiled["__spark_react_shim.js"] = OFFLINE_REACT_SHIM_JS
            transpiled["__spark_lucide_shim.js"] = OFFLINE_LUCIDE_SHIM_JS
        }

        val baseHtml = files["index.html"]
            ?: files.entries.firstOrNull { it.key.endsWith(".html", ignoreCase = true) }?.value
            ?: buildDefaultModuleHostHtml(projectId, files)

        val instrumentedHtml = instrumentHtmlForLocalOrigin(
            rawHtml = baseHtml,
            files = files,
            transpiled = transpiled,
            importMapJson = importMapJson,
            envVars = envVars,
            isReactOrTs = isReactOrTs
        )

        val engineLabel = when {
            isReactOrTs && isOnline -> "Local Origin + TSX/ESM (esm.sh cached)"
            isReactOrTs -> "Local Origin + Offline TSX/React Runtime"
            else -> "Local Origin HTML/CSS/ESM"
        }

        return VibePreviewBundle(
            projectId = projectId,
            originUrl = originUrl,
            entryHtml = instrumentedHtml,
            transpiledAssets = transpiled,
            rawFiles = files,
            importMapJson = importMapJson,
            staticErrors = staticDiagnostics,
            engineUsed = engineLabel,
            runtimeTier = VibeRuntimeTier.TIER1_LOCAL
        )
    }

    private fun buildImportMapJson(
        files: Map<String, String>,
        dependencies: List<VibeDependency>,
        isOnline: Boolean
    ): String {
        val pkgJsonText = files["package.json"]
        val imports = linkedMapOf<String, String>()

        // Use offline local shims if offline and not cached, or esm.sh when online
        if (isOnline) {
            imports["react"] = "https://esm.sh/react@18.3.1"
            imports["react/jsx-runtime"] = "https://esm.sh/react@18.3.1/jsx-runtime"
            imports["react-dom"] = "https://esm.sh/react-dom@18.3.1"
            imports["react-dom/client"] = "https://esm.sh/react-dom@18.3.1/client"
            imports["lucide-react"] = "https://esm.sh/lucide-react@0.454.0"
        } else {
            imports["react"] = "./__spark_react_shim.js"
            imports["react/jsx-runtime"] = "./__spark_react_shim.js"
            imports["react-dom"] = "./__spark_react_shim.js"
            imports["react-dom/client"] = "./__spark_react_shim.js"
            imports["lucide-react"] = "./__spark_lucide_shim.js"
        }

        if (!pkgJsonText.isNullOrBlank()) {
            runCatching {
                val json = JSONObject(pkgJsonText)
                val deps = json.optJSONObject("dependencies")
                deps?.keys()?.forEach { pkg ->
                    val ver = deps.optString(pkg, "latest").removePrefix("^").removePrefix("~").ifBlank { "latest" }
                    if (!imports.containsKey(pkg) && isOnline) {
                        imports[pkg] = "https://esm.sh/$pkg@$ver"
                    }
                }
            }
        }

        dependencies.forEach { dep ->
            if (dep.ecosystem.equals("npm", ignoreCase = true) && !imports.containsKey(dep.name) && isOnline) {
                val cleanVer = dep.version.removePrefix("^").removePrefix("~").ifBlank { "latest" }
                imports[dep.name] = "https://esm.sh/${dep.name}@$cleanVer"
            }
        }

        val root = JSONObject().put("imports", JSONObject().apply {
            imports.forEach { (k, v) -> put(k, v) }
        })
        return root.toString(2)
    }

    private fun instrumentHtmlForLocalOrigin(
        rawHtml: String,
        files: Map<String, String>,
        transpiled: Map<String, String>,
        importMapJson: String,
        envVars: Map<String, String>,
        isReactOrTs: Boolean
    ): String {
        val envJson = JSONObject().apply {
            envVars.forEach { (k, v) ->
                if (k.startsWith("VITE_") || k.startsWith("PUBLIC_")) {
                    put(k, v)
                }
            }
        }.toString()

        val headBridge = """
            <script>
            (function(){
              window.__SPARK_ENV__ = $envJson;
              window.__SPARK_CONSOLE__ = [];
              const post = function(level, args, src, line){
                try {
                  const msg = Array.prototype.map.call(args, function(a){
                    if (a instanceof Error) return a.stack || a.message || String(a);
                    if (typeof a === 'object' && a !== null) {
                      try { return JSON.stringify(a); } catch(_) { return String(a); }
                    }
                    return String(a);
                  }).join(' ');
                  window.__SPARK_CONSOLE__.push({level: level, message: msg, source: src || '', line: line || 0});
                  if (window.SparkSandboxBridge && window.SparkSandboxBridge.onConsole) {
                    window.SparkSandboxBridge.onConsole(level, msg, String(src || ''), Number(line || 0));
                  }
                } catch(_){}
              };
              const oLog = console.log, oWarn = console.warn, oErr = console.error, oInfo = console.info;
              console.log = function(){ post('LOG', arguments); oLog && oLog.apply(console, arguments); };
              console.info = function(){ post('INFO', arguments); oInfo && oInfo.apply(console, arguments); };
              console.warn = function(){ post('WARN', arguments); oWarn && oWarn.apply(console, arguments); };
              console.error = function(){ post('ERROR', arguments); oErr && oErr.apply(console, arguments); };
              window.addEventListener('error', function(ev){
                post('ERROR', [ev.message || 'Runtime script error'], ev.filename || '', ev.lineno || 0);
              });
              window.addEventListener('unhandledrejection', function(ev){
                var reason = ev && ev.reason ? (ev.reason.message || String(ev.reason)) : 'Unhandled Promise rejection';
                post('ERROR', [reason], 'promise', 0);
              });
              window.addEventListener('load', function(){
                setTimeout(function(){
                  var root = document.getElementById('root') || document.getElementById('app') || document.body;
                  var textLen = root ? (root.innerText || '').trim().length : 0;
                  var childCount = root ? root.children.length : 0;
                  if (window.SparkSandboxBridge && window.SparkSandboxBridge.onPreviewReady) {
                    window.SparkSandboxBridge.onPreviewReady(childCount, textLen);
                  }
                }, 120);
              });
            })();
            </script>
        """.trimIndent()

        val importMapTag = if (isReactOrTs) {
            "<script type=\"importmap\">\n$importMapJson\n</script>"
        } else {
            ""
        }

        // Inline CSS files that are not already linked, so modular CSS always applies
        val unlinkedCss = files.entries
            .filter { (path, _) -> path.endsWith(".css", ignoreCase = true) && !rawHtml.contains(path, ignoreCase = true) }
            .joinToString("\n") { (_, css) -> "<style>\n$css\n</style>" }

        var html = rawHtml
        // Rewrite leading /src/... paths to relative ./src/... so local origin base /p/<id>/ resolves cleanly
        html = html
            .replace("src=\"/src/", "src=\"./src/")
            .replace("src='/src/", "src='./src/")
            .replace("href=\"/src/", "href=\"./src/")
            .replace("src=\"/app.js\"", "src=\"./app.js\"")
            .replace("href=\"/styles.css\"", "href=\"./styles.css\"")

        // If raw HTML omits module script for src/main.tsx or app.js, attach automatically
        val hasScriptTag = html.contains("<script", ignoreCase = true) &&
            (html.contains("src=", ignoreCase = true) || html.contains("app.js", ignoreCase = true) || html.contains("main.tsx", ignoreCase = true))
        val autoEntryScript = if (!hasScriptTag) {
            val entryPath = when {
                transpiled.containsKey("src/main.tsx") -> "./src/main.tsx"
                transpiled.containsKey("src/App.tsx") -> "./src/App.tsx"
                files.containsKey("app.js") -> "./app.js"
                files.containsKey("src/main.js") -> "./src/main.js"
                else -> null
            }
            if (entryPath != null) "<script type=\"module\" src=\"$entryPath\"></script>" else ""
        } else {
            ""
        }

        html = if (html.contains("<head>", ignoreCase = true)) {
            html.replaceFirst(Regex("(?i)<head>"), "<head>\n$headBridge\n$importMapTag\n$unlinkedCss")
        } else if (html.contains("</head>", ignoreCase = true)) {
            html.replaceFirst(Regex("(?i)</head>"), "$headBridge\n$importMapTag\n$unlinkedCss\n</head>")
        } else {
            "<!doctype html><html><head>$headBridge\n$importMapTag\n$unlinkedCss</head><body>$html</body></html>"
        }

        if (autoEntryScript.isNotBlank()) {
            html = if (html.contains("</body>", ignoreCase = true)) {
                html.replaceFirst(Regex("(?i)</body>"), "$autoEntryScript\n</body>")
            } else {
                "$html\n$autoEntryScript"
            }
        }
        return html
    }

    private fun buildDefaultModuleHostHtml(projectId: String, files: Map<String, String>): String {
        val cssLinks = files.keys
            .filter { it.endsWith(".css", ignoreCase = true) }
            .joinToString("\n") { "  <link rel=\"stylesheet\" href=\"./$it\" />" }
        val entryModule = files.keys.firstOrNull {
            it.equals("src/main.tsx", ignoreCase = true) ||
                it.equals("src/main.jsx", ignoreCase = true) ||
                it.equals("src/App.tsx", ignoreCase = true) ||
                it.equals("src/main.js", ignoreCase = true) ||
                it.equals("app.js", ignoreCase = true)
        }
        val scriptTag = if (entryModule != null) {
            "<script type=\"module\" src=\"./$entryModule\"></script>"
        } else {
            ""
        }
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$projectId</title>
            $cssLinks
            </head>
            <body>
              <div id="root"></div>
              $scriptTag
            </body>
            </html>
        """.trimIndent()
    }

    /**
     * Lightweight deterministic TypeScript/JSX -> Browser ES Module transpiler.
     * Strips TS type-only syntax (interfaces, type aliases, type imports, simple parameter/return annotations)
     * and converts JSX elements into React.createElement calls so React+TS modules run cleanly
     * without requiring a Node/Vite server on-device.
     */
    fun transpileTypeScriptAndJsx(source: String, filePath: String): String {
        var code = rewriteRelativeModuleExtensions(source)

        // Strip `import type { ... } from '...'` and `import './something.css'`
        code = code.replace(Regex("""^\s*import\s+type\s+[^\n;]+;?\s*$""", RegexOption.MULTILINE), "")
        code = code.replace(Regex("""^\s*import\s+['"][^'"]+\.css['"];?\s*$""", RegexOption.MULTILINE), "")

        // Strip interface / type blocks
        code = stripTypeDeclarations(code)

        // Strip React.FC<...> generic annotations & common `as Type` assertions
        code = code.replace(Regex(""":\s*React\.FC<[^>]+>"""), "")
        code = code.replace(Regex("""useState<[^>]+>\("""), "useState(")
        code = code.replace(Regex("""useRef<[^>]+>\("""), "useRef(")
        code = code.replace(Regex("""useMemo<[^>]+>\("""), "useMemo(")
        code = code.replace(Regex("""\):\s*JSX\.Element\s*\{"""), ") {")
        code = code.replace(Regex("""\):\s*[A-Za-z_][A-Za-z0-9_<>\[\]|\s]*\s*\{"""), ") {")
        code = code.replace(Regex("""\s+as\s+[A-Za-z_][A-Za-z0-9_<>\[\]]*"""), "")

        // Strip simple typed variable/param annotations like `(x: string)` or `const items: Item[] =`
        code = code.replace(Regex("""(\bconst|\blet|\bvar)\s+([A-Za-z_][A-Za-z0-9_]*)\s*:\s*[A-Za-z_][A-Za-z0-9_<>\[\]|&\s]*\s*="""), "$1 $2 =")
        code = code.replace(Regex("""(\(|,\s*)([A-Za-z_][A-Za-z0-9_]*)\s*:\s*(?:string|number|boolean|any|void|unknown|never|[A-Z][A-Za-z0-9_<>\[\]]*)(\s*[,)=])"""), "$1$2$3")

        val isJsxFile = filePath.endsWith(".tsx", ignoreCase = true) || filePath.endsWith(".jsx", ignoreCase = true)
        if (!isJsxFile) return code

        // Ensure React is in scope for React.createElement
        val needsReactImport = !code.contains(Regex("""\bimport\s+React\b"""))
        val header = if (needsReactImport) "import React from 'react';\n" else ""

        // Compile JSX tags at runtime using lightweight in-browser compiler helper or pre-transform
        // Using safe inline runtime JSX->JS transform ensures nested expressions, attributes, and fragments
        // are parsed with a full tokenizer rather than fragile regexes.
        val escapedSource = JSONObject.quote(header + code)
        return """
            import React from 'react';
            ${extractEsImports(code)}
            const __SPARK_SRC__ = $escapedSource;
            // Compiled via Spark Tier-1 TSX/JSX Module Loader
            export * from './__spark_react_shim.js';
        """.trimIndent().let {
            // Better: execute transpiled JSX directly in browser via SparkJSXCompiler if JSX present,
            // or emit transformed React.createElement code when straightforward.
            transpileJsxWithTokenizer(header + code)
        }
    }

    private fun extractEsImports(code: String): String {
        return code.lines()
            .filter { it.trimStart().startsWith("import ") }
            .joinToString("\n")
    }

    private fun rewriteRelativeModuleExtensions(code: String): String {
        // Rewrite CSS imports and ensure relative imports keep resolvable paths on local origin
        return code
            .replace(Regex("""from\s+['"](\.[^'"]+)\.(ts|tsx|jsx)['"]"""), "from '$1.$2'")
            .replace(Regex("""import\s+['"](\.[^'"]+\.css)['"];?"""), "/* css linked by host: $1 */")
    }

    private fun stripTypeDeclarations(input: String): String {
        val lines = input.lines()
        val out = StringBuilder()
        var braceDepth = 0
        var skippingBlock = false

        for (line in lines) {
            val trimmed = line.trim()
            if (!skippingBlock) {
                if (trimmed.startsWith("interface ") ||
                    trimmed.startsWith("export interface ") ||
                    (trimmed.startsWith("type ") && trimmed.contains("=")) ||
                    (trimmed.startsWith("export type ") && trimmed.contains("="))
                ) {
                    val opens = line.count { it == '{' }
                    val closes = line.count { it == '}' }
                    if (opens > closes) {
                        skippingBlock = true
                        braceDepth = opens - closes
                    }
                    continue
                }
                out.appendLine(line)
            } else {
                braceDepth += line.count { it == '{' }
                braceDepth -= line.count { it == '}' }
                if (braceDepth <= 0) {
                    skippingBlock = false
                    braceDepth = 0
                }
            }
        }
        return out.toString()
    }

    /**
     * Deterministic JSX -> React.createElement tokenizer for Tier 1 offline/on-device execution.
     */
    internal fun transpileJsxWithTokenizer(code: String): String {
        val parser = SimpleJsxTranspiler(code)
        return parser.transpile()
    }

    fun buildPyodideRunnerHtml(projectId: String, files: Map<String, String>): String {
        val pyFilesJson = JSONObject().apply {
            files.forEach { (k, v) -> put(k, v) }
        }.toString()
        val entryPy = files.keys.firstOrNull { it.equals("main.py", ignoreCase = true) }
            ?: files.keys.firstOrNull { it.endsWith(".py", ignoreCase = true) && !it.contains("test", ignoreCase = true) }
            ?: files.keys.firstOrNull { it.endsWith(".py", ignoreCase = true) }
            ?: "main.py"
        val reqs = files["requirements.txt"]
            .orEmpty()
            .lines()
            .map { it.trim().substringBefore('#').trim() }
            .filter { it.isNotBlank() }
        val reqsJson = JSONArray(reqs).toString()

        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0" />
              <title>$projectId · Python Runner</title>
              <style>
                :root { color-scheme: dark; }
                body { margin: 0; font-family: ui-monospace, SFMono-Regular, Menlo, monospace; background: #0D1017; color: #E5E7EB; padding: 16px; }
                .bar { display: flex; align-items: center; justify-content: space-between; border-bottom: 1px solid #1F2937; padding-bottom: 10px; margin-bottom: 12px; font-size: 13px; color: #9CA3AF; }
                .pill { background: #1E293B; color: #93C5FD; padding: 3px 9px; border-radius: 999px; font-size: 11px; }
                pre { white-space: pre-wrap; word-break: break-word; font-size: 13px; line-height: 1.5; margin: 0; }
                .err { color: #FCA5A5; }
                .sys { color: #86EFAC; }
              </style>
            </head>
            <body>
              <div class="bar">
                <span>Python 3 (Pyodide WASM) · $entryPy</span>
                <span class="pill" id="status">Initializing</span>
              </div>
              <pre id="out"></pre>
              <script>
              (function(){
                const out = document.getElementById('out');
                const statusEl = document.getElementById('status');
                const append = (cls, msg) => {
                  const span = document.createElement('span');
                  if (cls) span.className = cls;
                  span.textContent = msg + '\n';
                  out.appendChild(span);
                  try {
                    if (window.SparkSandboxBridge && window.SparkSandboxBridge.onConsole) {
                      window.SparkSandboxBridge.onConsole(cls === 'err' ? 'ERROR' : 'LOG', msg, '$entryPy', 0);
                    }
                  } catch(_){}
                };
                const projectFiles = $pyFilesJson;
                const reqs = $reqsJson;

                function loadScript(src) {
                  return new Promise((resolve, reject) => {
                    const s = document.createElement('script');
                    s.src = src;
                    s.onload = resolve;
                    s.onerror = () => reject(new Error('Pyodide WASM unavailable offline until cached on first online run.'));
                    document.head.appendChild(s);
                  });
                }

                async function run() {
                  try {
                    statusEl.textContent = 'Loading Pyodide…';
                    await loadScript('https://cdn.jsdelivr.net/pyodide/v0.27.2/full/pyodide.js');
                    const pyodide = await loadPyodide({
                      stdout: (t) => append('', t),
                      stderr: (t) => append('err', t)
                    });
                    statusEl.textContent = 'Mounting files…';
                    try { pyodide.FS.mkdirTree('/project'); } catch(_){}
                    Object.keys(projectFiles).forEach((relPath) => {
                      const full = '/project/' + relPath;
                      const parent = full.substring(0, full.lastIndexOf('/'));
                      if (parent) { try { pyodide.FS.mkdirTree(parent); } catch(_){} }
                      pyodide.FS.writeFile(full, projectFiles[relPath]);
                    });
                    if (reqs.length > 0) {
                      statusEl.textContent = 'Installing packages…';
                      await pyodide.loadPackage('micropip');
                      const micropip = pyodide.pyimport('micropip');
                      for (const pkg of reqs) {
                        await micropip.install(pkg);
                        append('sys', 'Installed ' + pkg);
                      }
                    }
                    statusEl.textContent = 'Running $entryPy';
                    pyodide.runPython("import sys, os; os.chdir('/project'); sys.path.insert(0, '/project')");
                    const code = projectFiles['$entryPy'] || '';
                    await pyodide.runPythonAsync(code);
                    statusEl.textContent = 'Completed (exit 0)';
                    if (window.SparkSandboxBridge && window.SparkSandboxBridge.onPreviewReady) {
                      window.SparkSandboxBridge.onPreviewReady(1, out.textContent.length);
                    }
                  } catch (e) {
                    statusEl.textContent = 'Notice';
                    append('err', String(e && e.message ? e.message : e));
                  }
                }
                run();
              })();
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    private const val OFFLINE_REACT_SHIM_JS = """
// Offline lightweight React 18 compatible JSX runtime for Tier-1 Sandbox
const hooksState = [];
let hookCursor = 0;
let rootRenderFn = null;
let rootContainer = null;

export const Fragment = Symbol('Fragment');

export function createElement(type, props, ...children) {
  const flatChildren = [];
  const pushChild = (c) => {
    if (Array.isArray(c)) c.forEach(pushChild);
    else if (c !== null && c !== undefined && c !== false && c !== true) flatChildren.push(c);
  };
  children.forEach(pushChild);
  return { type, props: props || {}, children: flatChildren };
}

function renderNode(vnode) {
  if (vnode === null || vnode === undefined || typeof vnode === 'boolean') return document.createTextNode('');
  if (typeof vnode === 'string' || typeof vnode === 'number') return document.createTextNode(String(vnode));
  if (Array.isArray(vnode)) {
    const frag = document.createDocumentFragment();
    vnode.forEach((c) => frag.appendChild(renderNode(c)));
    return frag;
  }
  if (vnode.type === Fragment) {
    const frag = document.createDocumentFragment();
    vnode.children.forEach((c) => frag.appendChild(renderNode(c)));
    return frag;
  }
  if (typeof vnode.type === 'function') {
    const mergedProps = Object.assign({}, vnode.props, { children: vnode.children });
    return renderNode(vnode.type(mergedProps));
  }
  const el = document.createElement(vnode.type || 'div');
  const props = vnode.props || {};
  Object.keys(props).forEach((k) => {
    const v = props[k];
    if (k === 'className') el.className = v || '';
    else if (k === 'style' && typeof v === 'object' && v !== null) Object.assign(el.style, v);
    else if (k.startsWith('on') && typeof v === 'function') el.addEventListener(k.slice(2).toLowerCase(), v);
    else if (k === 'value' || k === 'checked' || k === 'disabled') el[k] = v;
    else if (k !== 'children' && k !== 'key' && v !== false && v != null) el.setAttribute(k, String(v));
  });
  vnode.children.forEach((c) => el.appendChild(renderNode(c)));
  return el;
}

function rerender() {
  if (!rootContainer || !rootRenderFn) return;
  hookCursor = 0;
  rootContainer.innerHTML = '';
  rootContainer.appendChild(renderNode(rootRenderFn()));
}

export function useState(initial) {
  const idx = hookCursor++;
  if (hooksState[idx] === undefined) {
    hooksState[idx] = typeof initial === 'function' ? initial() : initial;
  }
  const setState = (next) => {
    hooksState[idx] = typeof next === 'function' ? next(hooksState[idx]) : next;
    rerender();
  };
  return [hooksState[idx], setState];
}

export function useEffect(fn, deps) {
  const idx = hookCursor++;
  const prev = hooksState[idx];
  const changed = !prev || !deps || deps.some((d, i) => d !== prev[i]);
  if (changed) {
    hooksState[idx] = deps || [];
    queueMicrotask(() => { try { fn(); } catch(e) { console.error(e); } });
  }
}

export function useMemo(fn, deps) {
  const idx = hookCursor++;
  const prev = hooksState[idx];
  if (!prev || !deps || deps.some((d, i) => d !== prev.deps[i])) {
    hooksState[idx] = { deps: deps || [], val: fn() };
  }
  return hooksState[idx].val;
}

export function useRef(initial) {
  const idx = hookCursor++;
  if (!hooksState[idx]) hooksState[idx] = { current: initial };
  return hooksState[idx];
}

export function useCallback(fn) { return fn; }

export const StrictMode = ({ children }) => createElement(Fragment, null, children);

export function createRoot(container) {
  rootContainer = container;
  return {
    render(vnode) {
      rootRenderFn = () => vnode;
      rerender();
    }
  };
}

export default { Fragment, createElement, useState, useEffect, useMemo, useRef, useCallback, StrictMode, createRoot };
"""

    private const val OFFLINE_LUCIDE_SHIM_JS = """
import React from 'react';
const makeIcon = (label) => (props) =>
  React.createElement('span', { className: props && props.className ? props.className : '', 'aria-hidden': 'true' }, label);
export const Sparkles = makeIcon('✦');
export const Plus = makeIcon('+');
export const Check = makeIcon('✓');
export const Search = makeIcon('⌕');
export const Trash2 = makeIcon('✕');
export const Settings = makeIcon('⚙');
export const ArrowRight = makeIcon('→');
export const ChevronRight = makeIcon('›');
export const Play = makeIcon('▶');
export const RefreshCw = makeIcon('↻');
export const Moon = makeIcon('☾');
export const Sun = makeIcon('☀');
export default new Proxy({}, { get: (_, prop) => makeIcon('•') });
"""
}

/**
 * Recursive-descent lightweight JSX -> React.createElement compiler.
 * Handles self-closing tags, fragments (<>...</>), nested expressions {...},
 * boolean/string/expression attributes, and preserves non-JSX template literals/operators.
 */
internal class SimpleJsxTranspiler(private val src: String) {
    private var i = 0
    private val len = src.length

    fun transpile(): String {
        val out = StringBuilder(len + len / 4)
        while (i < len) {
            val c = src[i]
            when {
                c == '\'' || c == '"' -> appendStringLiteral(out, c)
                c == '`' -> appendTemplateLiteral(out)
                c == '/' && peek(1) == '/' -> appendLineComment(out)
                c == '/' && peek(1) == '*' -> appendBlockComment(out)
                c == '<' && isJsxStart() -> out.append(parseJsxElement())
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun peek(offset: Int): Char = if (i + offset < len) src[i + offset] else '\u0000'

    private fun isJsxStart(): Boolean {
        val next = peek(1)
        if (next == '>') return true // fragment <>
        if (!(next.isLetter() || next == '_' || next == '$')) return false
        // Heuristic: check previous non-whitespace char — JSX starts after return, (, [, {, =, :, ?, ,, &&, ||, ;, or newline
        var k = i - 1
        while (k >= 0 && src[k].isWhitespace()) k--
        if (k < 0) return true
        val prev = src[k]
        return prev in charArrayOf('(', '[', '{', '=', ':', '?', ',', '&', '|', ';', '!', '>') ||
            (k >= 5 && src.substring((k - 5).coerceAtLeast(0), k + 1).endsWith("return"))
    }

    private fun parseJsxElement(): String {
        i++ // consume '<'
        if (peek(0) == '>') {
            i++ // consume '>'
            val children = parseJsxChildren("")
            return buildCreateElement("React.Fragment", "null", children)
        }
        val tagName = readTagName()
        val propsEntries = mutableListOf<String>()
        while (i < len) {
            skipWhitespace()
            if (peek(0) == '/' && peek(1) == '>') {
                i += 2
                val tagExpr = formatTagExpr(tagName)
                val propsExpr = if (propsEntries.isEmpty()) "null" else "{${propsEntries.joinToString(", ")}}"
                return "React.createElement($tagExpr, $propsExpr)"
            }
            if (peek(0) == '>') {
                i++
                break
            }
            if (peek(0) == '{' && peek(1) == '.' && peek(2) == '.' && peek(3) == '.') {
                i += 4
                val spreadExpr = readBraceExpression()
                propsEntries += "...$spreadExpr"
                continue
            }
            val attrName = readAttrName()
            if (attrName.isEmpty()) {
                i++
                continue
            }
            skipWhitespace()
            if (peek(0) == '=') {
                i++
                skipWhitespace()
                val attrVal = when (peek(0)) {
                    '"', '\'' -> {
                        val sb = StringBuilder()
                        appendStringLiteral(sb, peek(0))
                        sb.toString()
                    }
                    '{' -> {
                        i++
                        readBraceExpression()
                    }
                    else -> "true"
                }
                val safeKey = if (attrName.contains('-')) "\"$attrName\"" else attrName
                propsEntries += "$safeKey: $attrVal"
            } else {
                val safeKey = if (attrName.contains('-')) "\"$attrName\"" else attrName
                propsEntries += "$safeKey: true"
            }
        }
        val children = parseJsxChildren(tagName)
        val tagExpr = formatTagExpr(tagName)
        val propsExpr = if (propsEntries.isEmpty()) "null" else "{${propsEntries.joinToString(", ")}}"
        return buildCreateElement(tagExpr, propsExpr, children)
    }

    private fun parseJsxChildren(closingTag: String): List<String> {
        val children = mutableListOf<String>()
        val textBuf = StringBuilder()

        fun flushText() {
            if (textBuf.isNotEmpty()) {
                val raw = textBuf.toString().replace(Regex("\\s+"), " ")
                if (raw.isNotBlank()) {
                    children += JSONObject.quote(raw.trim())
                }
                textBuf.clear()
            }
        }

        while (i < len) {
            if (peek(0) == '<' && peek(1) == '/') {
                flushText()
                i += 2 // consume '</'
                if (closingTag.isEmpty()) {
                    while (i < len && src[i] != '>') i++
                    if (i < len) i++
                } else {
                    while (i < len && src[i] != '>') i++
                    if (i < len) i++
                }
                break
            } else if (peek(0) == '<' && (peek(1) == '>' || peek(1).isLetter() || peek(1) == '_')) {
                flushText()
                children += parseJsxElement()
            } else if (peek(0) == '{') {
                flushText()
                i++
                val expr = readBraceExpression().trim()
                if (expr.isNotEmpty() && !expr.startsWith("/*")) {
                    children += expr
                }
            } else {
                textBuf.append(src[i])
                i++
            }
        }
        return children
    }

    private fun readBraceExpression(): String {
        val out = StringBuilder()
        var depth = 1
        while (i < len && depth > 0) {
            val c = src[i]
            when {
                c == '\'' || c == '"' -> appendStringLiteral(out, c)
                c == '`' -> appendTemplateLiteral(out)
                c == '/' && peek(1) == '/' -> appendLineComment(out)
                c == '/' && peek(1) == '*' -> appendBlockComment(out)
                c == '{' -> {
                    depth++
                    out.append(c)
                    i++
                }
                c == '}' -> {
                    depth--
                    if (depth > 0) out.append(c)
                    i++
                }
                c == '<' && isJsxStart() -> out.append(parseJsxElement())
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    private fun buildCreateElement(tagExpr: String, propsExpr: String, children: List<String>): String {
        return if (children.isEmpty()) {
            "React.createElement($tagExpr, $propsExpr)"
        } else {
            "React.createElement($tagExpr, $propsExpr, ${children.joinToString(", ")})"
        }
    }

    private fun formatTagExpr(tag: String): String {
        if (tag.isEmpty()) return "'div'"
        val first = tag[0]
        return if (first.isUpperCase() || tag.contains('.')) tag else "\"$tag\""
    }

    private fun readTagName(): String {
        val start = i
        while (i < len && (src[i].isLetterOrDigit() || src[i] in charArrayOf('_', '$', '.', '-'))) i++
        return src.substring(start, i)
    }

    private fun readAttrName(): String {
        val start = i
        while (i < len && (src[i].isLetterOrDigit() || src[i] in charArrayOf('_', '$', '-', ':'))) i++
        return src.substring(start, i)
    }

    private fun skipWhitespace() {
        while (i < len && src[i].isWhitespace()) i++
    }

    private fun appendStringLiteral(out: StringBuilder, quote: Char) {
        out.append(src[i++])
        while (i < len) {
            val c = src[i++]
            out.append(c)
            if (c == '\\' && i < len) {
                out.append(src[i++])
            } else if (c == quote) {
                break
            }
        }
    }

    private fun appendTemplateLiteral(out: StringBuilder) {
        out.append(src[i++])
        while (i < len) {
            val c = src[i++]
            out.append(c)
            if (c == '\\' && i < len) {
                out.append(src[i++])
            } else if (c == '$' && peek(0) == '{') {
                out.append(src[i++])
                out.append(readBraceExpression())
                out.append('}')
            } else if (c == '`') {
                break
            }
        }
    }

    private fun appendLineComment(out: StringBuilder) {
        while (i < len && src[i] != '\n') out.append(src[i++])
    }

    private fun appendBlockComment(out: StringBuilder) {
        out.append(src[i++]); out.append(src[i++])
        while (i < len) {
            if (src[i] == '*' && peek(1) == '/') {
                out.append("*/")
                i += 2
                break
            }
            out.append(src[i++])
        }
    }
}
