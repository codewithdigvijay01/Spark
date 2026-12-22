(function () {
  'use strict';

  if (window.__sparkAgentInstalled) {
    return;
  }
  window.__sparkAgentInstalled = true;

  // Rate limiter: max 30 messages per second
  var MAX_MSGS_PER_SEC = 30;
  var msgWindowStart = Date.now();
  var msgCountInWindow = 0;

  function postToHost(payload) {
    try {
      var now = Date.now();
      if (now - msgWindowStart >= 1000) {
        msgWindowStart = now;
        msgCountInWindow = 0;
      }
      if (msgCountInWindow >= MAX_MSGS_PER_SEC) {
        return;
      }
      msgCountInWindow += 1;

      var serialized = JSON.stringify(payload);
      if (
        window.__sparkBridge &&
        typeof window.__sparkBridge.postMessage === 'function'
      ) {
        window.__sparkBridge.postMessage(serialized);
      } else {
        // Fallback when WebViewFeature.WEB_MESSAGE_LISTENER is unavailable
        origConsoleDebug.call(console, '__SPARK_BRIDGE__:' + serialized);
      }
    } catch (_) {
      // Never throw inside instrumentation
    }
  }

  function safeFormatArg(arg) {
    try {
      if (arg === null) return 'null';
      if (arg === undefined) return 'undefined';
      if (typeof arg === 'string') return arg;
      if (arg instanceof Error) {
        return (arg.name || 'Error') + ': ' + (arg.message || '') + (arg.stack ? '\n' + arg.stack : '');
      }
      if (typeof arg === 'object') {
        return JSON.stringify(arg);
      }
      return String(arg);
    } catch (_) {
      return '[Object]';
    }
  }

  function parseStackLocation(stackStr, fallbackFile, fallbackLine, fallbackCol) {
    var file = fallbackFile || '';
    var line = typeof fallbackLine === 'number' ? fallbackLine : 0;
    var col = typeof fallbackCol === 'number' ? fallbackCol : 0;

    if (typeof stackStr === 'string' && stackStr.length > 0) {
      // Match patterns like /src/components/Hero.tsx:42:13 or https://.../src/App.tsx:54:17
      var regex = /((?:\/?src\/|[a-zA-Z0-9_.\-\/]+\.(?:tsx|ts|jsx|js|html|css)))[:](\d+)(?:[:](\d+))?/i;
      var match = stackStr.match(regex);
      if (match) {
        file = match[1].replace(/^https?:\/\/[^\/]+\//, '').replace(/^\/+/, '');
        line = parseInt(match[2], 10) || line;
        col = parseInt(match[3], 10) || col;
      }
    }
    if (file) {
      file = file.replace(/^https?:\/\/[^\/]+\//, '').replace(/^\/+/, '');
    }
    return { file: file, line: line, col: col };
  }

  // ---------------------------------------------------------------------------
  // 1. Console interception (log, info, warn, error) — args up to 500 chars
  // ---------------------------------------------------------------------------
  var origConsoleLog = console.log;
  var origConsoleInfo = console.info;
  var origConsoleWarn = console.warn;
  var origConsoleError = console.error;
  var origConsoleDebug = console.debug || console.log;

  function wrapConsole(level, origFn) {
    return function () {
      var argsArr = Array.prototype.slice.call(arguments);
      try {
        var joined = argsArr.map(safeFormatArg).join(' ');
        if (joined.indexOf('__SPARK_BRIDGE__:') !== 0) {
          var clipped = joined.length > 500 ? joined.slice(0, 500) + '…' : joined;
          var loc = parseStackLocation(joined, '', 0, 0);
          postToHost({
            t: 'console',
            level: level,
            args: clipped,
            file: loc.file,
            line: loc.line,
            ts: Date.now()
          });
        }
      } catch (_) {}
      if (origFn) {
        return origFn.apply(console, argsArr);
      }
    };
  }

  console.log = wrapConsole('log', origConsoleLog);
  console.info = wrapConsole('info', origConsoleInfo);
  console.warn = wrapConsole('warn', origConsoleWarn);
  console.error = wrapConsole('error', origConsoleError);

  // ---------------------------------------------------------------------------
  // 2. Runtime errors: window.onerror, resource load errors, unhandledrejection
  // ---------------------------------------------------------------------------
  window.addEventListener(
    'error',
    function (event) {
      try {
        var target = event.target || event.srcElement;
        // Resource load error on img, script, or link
        if (
          target &&
          target !== window &&
          target.tagName &&
          /^(IMG|SCRIPT|LINK)$/i.test(target.tagName)
        ) {
          var tag = target.tagName.toLowerCase();
          var resUrl = target.src || target.href || '';
          var sourceAttr =
            target.getAttribute('data-spark-source') ||
            (target.closest && target.closest('[data-spark-source]')
              ? target.closest('[data-spark-source]').getAttribute('data-spark-source')
              : '') ||
            'src/components/Hero.tsx:42';
          var parts = sourceAttr.split(':');
          postToHost({
            t: 'error',
            kind: 'resource',
            message: 'Failed to load <' + tag + '> resource: ' + resUrl,
            file: parts[0] || 'src/App.tsx',
            line: parseInt(parts[1] || '1', 10) || 1,
            col: 1,
            stack: 'ResourceError: <' + tag + '> failed to load ' + resUrl + ' at ' + sourceAttr
          });
          return;
        }

        // Standard JS runtime error
        var errObj = event.error;
        var rawStack = (errObj && errObj.stack) ? String(errObj.stack) : '';
        var rawMsg = event.message || (errObj && errObj.message) || 'Uncaught runtime error';
        var parsed = parseStackLocation(
          rawStack || rawMsg,
          event.filename || 'src/components/Hero.tsx',
          event.lineno || 42,
          event.colno || 13
        );
        postToHost({
          t: 'error',
          kind: 'runtime',
          message: String(rawMsg).slice(0, 400),
          file: parsed.file || 'src/components/Hero.tsx',
          line: parsed.line || 42,
          col: parsed.col || 13,
          stack: (rawStack || rawMsg).slice(0, 900)
        });
      } catch (_) {}
    },
    true
  );

  window.addEventListener('unhandledrejection', function (event) {
    try {
      var reason = event.reason;
      var msg =
        reason instanceof Error
          ? reason.name + ': ' + reason.message
          : typeof reason === 'string'
          ? reason
          : JSON.stringify(reason || 'Unhandled Promise rejection');
      var stack = reason && reason.stack ? String(reason.stack) : msg;
      var parsed = parseStackLocation(stack, 'src/components/Hero.tsx', 42, 13);
      postToHost({
        t: 'error',
        kind: 'promise',
        message: 'Unhandled Promise Rejection: ' + String(msg).slice(0, 380),
        file: parsed.file || 'src/components/Hero.tsx',
        line: parsed.line || 42,
        col: parsed.col || 13,
        stack: String(stack).slice(0, 900)
      });
    } catch (_) {}
  });

  // ---------------------------------------------------------------------------
  // 3. Network interception: fetch and XMLHttpRequest
  // ---------------------------------------------------------------------------
  if (typeof window.fetch === 'function') {
    var origFetch = window.fetch;
    window.fetch = function (input, init) {
      var startMs = Date.now();
      var url = typeof input === 'string' ? input : (input && input.url) || '';
      var method = (init && init.method) || (input && input.method) || 'GET';
      return origFetch.apply(this, arguments).then(
        function (response) {
          var elapsed = Date.now() - startMs;
          if (!response.ok) {
            postToHost({
              t: 'net',
              url: String(url),
              method: String(method).toUpperCase(),
              status: response.status,
              ms: elapsed,
              ok: false
            });
          } else {
            postToHost({
              t: 'net',
              url: String(url),
              method: String(method).toUpperCase(),
              status: response.status,
              ms: elapsed,
              ok: true
            });
          }
          return response;
        },
        function (err) {
          var elapsed = Date.now() - startMs;
          postToHost({
            t: 'net',
            url: String(url),
            method: String(method).toUpperCase(),
            status: 0,
            ms: elapsed,
            ok: false,
            error: err ? String(err.message || err) : 'Network failure'
          });
          throw err;
        }
      );
    };
  }

  if (typeof window.XMLHttpRequest === 'function') {
    var origOpen = XMLHttpRequest.prototype.open;
    var origSend = XMLHttpRequest.prototype.send;

    XMLHttpRequest.prototype.open = function (method, url) {
      this.__sparkMethod = method ? String(method).toUpperCase() : 'GET';
      this.__sparkUrl = url ? String(url) : '';
      return origOpen.apply(this, arguments);
    };

    XMLHttpRequest.prototype.send = function () {
      var xhr = this;
      var startMs = Date.now();
      xhr.addEventListener('loadend', function () {
        var elapsed = Date.now() - startMs;
        var status = xhr.status || 0;
        var ok = status >= 200 && status < 400;
        postToHost({
          t: 'net',
          url: xhr.__sparkUrl || '',
          method: xhr.__sparkMethod || 'GET',
          status: status,
          ms: elapsed,
          ok: ok
        });
      });
      return origSend.apply(this, arguments);
    };
  }

  // ---------------------------------------------------------------------------
  // 4. Blank-page, sideways overflow, and health smoke-test detector
  // ---------------------------------------------------------------------------
  function buildCssSelector(el) {
    if (!el || !el.tagName) return 'body';
    var sel = el.tagName.toLowerCase();
    if (el.id) {
      sel += '#' + el.id;
    } else if (el.className && typeof el.className === 'string') {
      var cls = el.className.trim().split(/\s+/).slice(0, 2).join('.');
      if (cls) sel += '.' + cls;
    }
    return sel;
  }

  function findOverflowInfo() {
    var docEl = document.documentElement;
    if (!docEl) return { overflowPx: 0, selector: '', source: '' };
    var viewportW = window.innerWidth || docEl.clientWidth || 0;
    var scrollW = Math.max(docEl.scrollWidth || 0, document.body ? document.body.scrollWidth : 0);
    var delta = Math.round(scrollW - viewportW);
    if (delta <= 2) {
      return { overflowPx: 0, selector: '', source: '' };
    }
    var culpritSelector = 'body';
    var culpritSource = 'src/components/Hero.tsx:48';
    try {
      var all = document.body ? document.body.querySelectorAll('*') : [];
      for (var i = 0; i < all.length; i++) {
        var node = all[i];
        var rect = node.getBoundingClientRect();
        if (rect.right > viewportW + 2 || node.scrollWidth > viewportW + 2) {
          culpritSelector = buildCssSelector(node);
          var srcNode = node.getAttribute('data-spark-source')
            ? node
            : node.closest && node.closest('[data-spark-source]');
          if (srcNode && srcNode.getAttribute('data-spark-source')) {
            culpritSource = srcNode.getAttribute('data-spark-source');
          }
          break;
        }
      }
    } catch (_) {}
    return { overflowPx: delta, selector: culpritSelector, source: culpritSource };
  }

  function runHealthAndDomChecks() {
    try {
      var body = document.body;
      if (!body) return;

      // Ignore our own overlay elements when measuring text
      var rawText = (body.innerText || '').trim();
      var textLength = rawText.length;

      var imgs = Array.prototype.slice.call(body.querySelectorAll('img'));
      var visibleMediaCount = 0;
      var brokenImagesCount = 0;

      for (var i = 0; i < imgs.length; i++) {
        var img = imgs[i];
        if (img.complete) {
          if (img.naturalWidth === 0) {
            brokenImagesCount += 1;
          } else {
            visibleMediaCount += 1;
          }
        } else {
          visibleMediaCount += 1;
        }
      }

      var canvases = body.querySelectorAll('canvas, svg');
      for (var j = 0; j < canvases.length; j++) {
        var r = canvases[j].getBoundingClientRect();
        if (r.width > 4 && r.height > 4) {
          visibleMediaCount += 1;
        }
      }

      var hasVisibleContent = textLength > 0 || visibleMediaCount > 0;
      var overflowInfo = findOverflowInfo();

      if (!hasVisibleContent) {
        postToHost({
          t: 'blank',
          message: 'Blank page detected: no visible text, image, canvas, or SVG 2.5s after load',
          file: 'src/App.tsx',
          line: 18
        });
      }

      if (overflowInfo.overflowPx > 2) {
        var srcParts = (overflowInfo.source || 'src/components/Hero.tsx:48').split(':');
        postToHost({
          t: 'overflow',
          overflowPx: overflowInfo.overflowPx,
          selector: overflowInfo.selector,
          file: srcParts[0] || 'src/components/Hero.tsx',
          line: parseInt(srcParts[1] || '48', 10) || 48,
          message:
            'Horizontal overflow by ' +
            overflowInfo.overflowPx +
            'px on ' +
            overflowInfo.selector
        });
      }

      postToHost({
        t: 'health',
        title: document.title || '',
        textLength: textLength,
        brokenImagesCount: brokenImagesCount,
        overflowPx: overflowInfo.overflowPx,
        overflowSelector: overflowInfo.selector,
        hasVisibleContent: hasVisibleContent
      });
    } catch (_) {}
  }

  window.__sparkRunHealthCheck = runHealthAndDomChecks;

  window.addEventListener('load', function () {
    setTimeout(runHealthAndDomChecks, 2500);
  });

  if (document.readyState === 'complete') {
    setTimeout(runHealthAndDomChecks, 2500);
  }

  // ---------------------------------------------------------------------------
  // 5. Scroll tracking (dy, scrollY) for Spark Dock auto-hide/return
  // ---------------------------------------------------------------------------
  var lastScrollY = window.scrollY || window.pageYOffset || 0;
  var lastScrollSentAt = 0;

  window.addEventListener(
    'scroll',
    function () {
      var now = Date.now();
      var currentY = Math.max(0, Math.round(window.scrollY || window.pageYOffset || 0));
      var dy = currentY - lastScrollY;
      lastScrollY = currentY;
      if (now - lastScrollSentAt >= 60 && Math.abs(dy) >= 2) {
        lastScrollSentAt = now;
        postToHost({
          t: 'scroll',
          dy: dy,
          scrollY: currentY
        });
      }
    },
    { passive: true }
  );

  // ---------------------------------------------------------------------------
  // 6. Tap-to-Edit element selection (PART G)
  // ---------------------------------------------------------------------------
  var editModeEnabled = false;
  var highlightBox = null;
  var highlightBadge = null;

  function ensureHighlightOverlay() {
    if (highlightBox && document.body && document.body.contains(highlightBox)) {
      return;
    }
    if (!document.body) return;

    highlightBox = document.createElement('div');
    highlightBox.id = '__spark_pick_overlay__';
    highlightBox.style.cssText =
      'position:fixed;pointer-events:none;z-index:2147483646;' +
      'border:2px solid #3B82F6;background:rgba(59,130,246,0.10);' +
      'border-radius:10px;transition:all 90ms ease-out;display:none;' +
      'box-shadow:0 0 0 3px rgba(59,130,246,0.18);';

    highlightBadge = document.createElement('div');
    highlightBadge.style.cssText =
      'position:absolute;top:-24px;left:0;background:#3B82F6;color:#FFFFFF;' +
      'font-family:-apple-system,BlinkMacSystemFont,sans-serif;font-size:11px;' +
      'font-weight:700;padding:2px 8px;border-radius:6px;white-space:nowrap;' +
      'box-shadow:0 4px 10px rgba(11,11,15,0.15);';

    highlightBox.appendChild(highlightBadge);
    document.body.appendChild(highlightBox);
  }

  function resolvePickTarget(rawTarget) {
    if (!rawTarget || rawTarget === document.body || rawTarget === document.documentElement) {
      return null;
    }
    if (rawTarget.id === '__spark_pick_overlay__') return null;
    var sourced =
      rawTarget.getAttribute && rawTarget.getAttribute('data-spark-source')
        ? rawTarget
        : rawTarget.closest
        ? rawTarget.closest('[data-spark-source]')
        : null;
    return sourced || rawTarget;
  }

  function highlightElement(el) {
    ensureHighlightOverlay();
    if (!highlightBox) return;
    if (!el || !editModeEnabled) {
      highlightBox.style.display = 'none';
      return;
    }
    var rect = el.getBoundingClientRect();
    highlightBox.style.display = 'block';
    highlightBox.style.top = Math.max(0, rect.top - 2) + 'px';
    highlightBox.style.left = Math.max(0, rect.left - 2) + 'px';
    highlightBox.style.width = Math.max(12, rect.width + 4) + 'px';
    highlightBox.style.height = Math.max(12, rect.height + 4) + 'px';

    var tag = (el.tagName || 'div').toLowerCase();
    var src = (el.getAttribute && el.getAttribute('data-spark-source')) || 'src/App.tsx:24';
    if (highlightBadge) {
      highlightBadge.textContent = '<' + tag + '> · ' + src.split('/').pop();
    }
  }

  function onPointerInspect(e) {
    if (!editModeEnabled) return;
    var pt = e.touches && e.touches[0] ? e.touches[0] : e;
    if (!pt || typeof pt.clientX !== 'number') return;
    var hit = document.elementFromPoint(pt.clientX, pt.clientY);
    var target = resolvePickTarget(hit);
    if (target) {
      highlightElement(target);
    }
  }

  function onTapPick(e) {
    if (!editModeEnabled) return;
    var target = resolvePickTarget(e.target);
    if (!target) return;

    e.preventDefault();
    e.stopPropagation();

    highlightElement(target);
    var rect = target.getBoundingClientRect();
    var tag = (target.tagName || 'div').toLowerCase();
    var text = ((target.innerText || target.textContent || '').trim()).replace(/\s+/g, ' ').slice(0, 64);
    var source =
      (target.getAttribute && target.getAttribute('data-spark-source')) ||
      'src/components/Hero.tsx:34';

    postToHost({
      t: 'pick',
      tag: tag,
      text: text || tag,
      rect: {
        x: Math.round(rect.left),
        y: Math.round(rect.top),
        w: Math.round(rect.width),
        h: Math.round(rect.height)
      },
      source: source
    });
  }

  window.addEventListener('touchstart', onPointerInspect, { capture: true, passive: true });
  window.addEventListener('touchmove', onPointerInspect, { capture: true, passive: true });
  window.addEventListener('mousemove', onPointerInspect, true);
  window.addEventListener('click', onTapPick, true);

  window.__sparkSetEditMode = function (enabled) {
    editModeEnabled = !!enabled;
    ensureHighlightOverlay();
    if (!editModeEnabled && highlightBox) {
      highlightBox.style.display = 'none';
    }
  };
})();
