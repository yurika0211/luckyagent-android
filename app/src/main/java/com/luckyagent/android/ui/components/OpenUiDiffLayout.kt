package com.luckyagent.android.ui.components

internal const val OPEN_UI_DIFF_CSS = """
html:not([data-lucky-diff-original]) pre[data-lucky-diff-code],
html:not([data-lucky-diff-original]) pre[data-lucky-diff-code] * {
    white-space: pre-wrap !important; overflow-wrap: break-word !important; overflow-wrap: anywhere !important;
}
html:not([data-lucky-diff-original]) pre[data-lucky-diff-code] { min-width: 0 !important; max-width: 100% !important; }
html[data-lucky-diff-original] pre[data-lucky-diff-code],
html[data-lucky-diff-original] pre[data-lucky-diff-code] * {
    white-space: pre !important; overflow-wrap: normal !important;
}
[data-lucky-diff-scroller] { overscroll-behavior-x: contain; }
button[data-lucky-diff-toggle] {
    display: block; margin: 4px 8px; padding: 7px 10px;
    border: 1px solid var(--lucky-border, currentColor); border-radius: 8px;
    background: var(--lucky-surface-alt, transparent); color: var(--lucky-text, currentColor);
}
"""

// Code wrapping is a display mode. The diff's DOM text and its copy handlers stay in place.
internal val OPEN_UI_DIFF_SCRIPT = """
    (function () {
        var codeMarker = 'data-lucky-diff-code';
        var originalMarker = 'data-lucky-diff-original';
        var scrollerMarker = 'data-lucky-diff-scroller';
        var scrollers = new Set();
        var button;
        var original = false;

        function isDiff(pre) {
            if (pre.closest('[data-lucky-diff]') ||
                pre.matches('pre.diff, pre.language-diff, pre[data-language="diff"]') ||
                pre.querySelector('code.language-diff, code.lang-diff, code[data-language="diff"]')) return true;

            var text = pre.textContent;
            return /^diff --(?:git|cc|combined) /m.test(text) ||
                (/^--- [^\r\n]+\r?\n\+\+\+ [^\r\n]+/m.test(text) && /^@@+ /m.test(text));
        }

        // Keep Chromium's horizontal scroll chain on the actual code viewport at its edges.
        function refreshScrollers() {
            var next = new Set();
            if (original) {
                document.querySelectorAll('pre[' + codeMarker + ']').forEach(function (pre) {
                    for (var node = pre; node && node !== document.body; node = node.parentElement) {
                        if (node.scrollWidth <= node.clientWidth) continue;
                        var overflow = getComputedStyle(node).overflowX;
                        if (overflow === 'auto' || overflow === 'scroll') {
                            next.add(node);
                            break;
                        }
                    }
                });
            }
            scrollers.forEach(function (node) {
                if (!next.has(node)) node.removeAttribute(scrollerMarker);
            });
            next.forEach(function (node) {
                if (!scrollers.has(node)) node.setAttribute(scrollerMarker, '');
            });
            scrollers = next;
        }

        function refresh() {
            var hasDiff = false;
            document.querySelectorAll('pre').forEach(function (pre) {
                if (isDiff(pre)) {
                    pre.setAttribute(codeMarker, '');
                    hasDiff = true;
                } else {
                    pre.removeAttribute(codeMarker);
                }
            });
            if (hasDiff && (!button || !button.isConnected)) {
                button = document.createElement('button');
                button.type = 'button';
                button.setAttribute('data-lucky-diff-toggle', '');
                button.textContent = original ? '自动换行' : '原始行';
                button.addEventListener('click', function () {
                    original = !original;
                    if (original) document.documentElement.setAttribute(originalMarker, '');
                    else document.documentElement.removeAttribute(originalMarker);
                    button.textContent = original ? '自动换行' : '原始行';
                    refreshScrollers();
                });
                document.body.insertBefore(button, document.body.firstChild);
            } else if (button && !hasDiff) {
                button.remove();
                button = null;
            }
            if (original || scrollers.size) refreshScrollers();
        }

        function containsPre(node) {
            return node.nodeType === 1 && (node.matches('pre') || node.querySelector('pre'));
        }
        function changesPre(change) {
            var target = change.target.nodeType === 1 ? change.target : change.target.parentElement;
            return (target && target.closest('pre')) ||
                Array.prototype.some.call(change.addedNodes, containsPre) ||
                Array.prototype.some.call(change.removedNodes, containsPre);
        }

        document.addEventListener('DOMContentLoaded', function () {
            refresh();
            window.addEventListener('resize', function () {
                if (original) refreshScrollers();
            });
            new MutationObserver(function (changes) {
                if (changes.some(changesPre)) refresh();
            }).observe(document.body, {childList: true, subtree: true, characterData: true});
        });
    })();
""".trimIndent()
