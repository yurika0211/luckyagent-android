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
html[data-lucky-diff-original] pre[data-lucky-diff-code] > [data-lucky-diff-row],
html[data-lucky-diff-original] pre[data-lucky-diff-code] > code > [data-lucky-diff-row] {
    min-width: var(--lucky-diff-row-width) !important;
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
        var rowMarker = 'data-lucky-diff-row';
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

        function horizontalPadding(style) {
            return parseFloat(style.paddingLeft) + parseFloat(style.paddingRight);
        }

        function horizontalBorders(style) {
            return parseFloat(style.borderLeftWidth) + parseFloat(style.borderRightWidth);
        }

        function fitRowBackgrounds(pre) {
            // Re-measure the authored layout so a shorter diff can shrink after an update.
            pre.querySelectorAll('[' + rowMarker + ']').forEach(function (row) {
                row.removeAttribute(rowMarker);
            });
            var container = pre.firstElementChild;
            if (!container || pre.childElementCount !== 1 || container.localName !== 'code') container = pre;
            var rows = Array.from(container.children);
            if (!rows.length) return;
            var scrollWidth = pre.scrollWidth;
            if (scrollWidth <= pre.clientWidth) return;
            var contentWidth = scrollWidth - horizontalPadding(getComputedStyle(pre));
            if (container !== pre) {
                var wrapperStyle = getComputedStyle(container);
                contentWidth -= horizontalPadding(wrapperStyle) + horizontalBorders(wrapperStyle);
            }

            var widths = rows.map(function (row) {
                var style = getComputedStyle(row);
                if (!/^(block|flow-root|flex|grid|list-item|table)$/.test(style.display)) return 0;
                var insets = style.boxSizing === 'border-box' ? 0 : horizontalPadding(style) + horizontalBorders(style);
                return contentWidth - insets;
            });
            rows.forEach(function (row, index) {
                if (widths[index] <= 0) return;
                row.style.setProperty('--lucky-diff-row-width', widths[index] + 'px');
                row.setAttribute(rowMarker, '');
            });
        }

        // Keep Chromium's horizontal scroll chain on the actual code viewport at its edges.
        function refreshScrollers() {
            var next = new Set();
            if (original) {
                document.querySelectorAll('pre[' + codeMarker + ']').forEach(function (pre) {
                    fitRowBackgrounds(pre);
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
                function setOriginal(value) {
                    original = value;
                    if (original) document.documentElement.setAttribute(originalMarker, '');
                    else document.documentElement.removeAttribute(originalMarker);
                    button.textContent = original ? '自动换行' : '原始行';
                    refreshScrollers();
                }
                window.__luckyRestoreOriginal = function () { setOriginal(true); };
                button.addEventListener('click', function () { setOriginal(!original); });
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
            if (document.fonts) {
                document.fonts.addEventListener('loadingdone', function () {
                    if (original) refreshScrollers();
                });
            }
            new MutationObserver(function (changes) {
                if (changes.some(changesPre)) refresh();
            }).observe(document.body, {childList: true, subtree: true, characterData: true});
        });
    })();
""".trimIndent()
