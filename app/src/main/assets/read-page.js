// Read the displayed personal timetable without changing the form or making a request.
// School scripts may replace Array helpers. Use DOM collections and native node types here.
(function (root, identify) {
    'use strict';
    if (location.origin !== 'https://tdjw.ntu.edu.cn' || location.pathname.indexOf('/jwglxt/') !== 0)
        return {state:'auth'};

    var docs = 0, blocked = 0, cells = 0, best = null, footer = '';
    var list = 'table[id^="kblist_table"]';
    var title = '.title,.kcmc,[data-kcmc]';
    var attrs = ['class','id','title','rowspan','colspan','data-xqj','data-jcs','data-zcd','data-kcmc'];

    // Copy only course markup into an inert document. Do not serialize the login
    // form, arbitrary links, scripts, hidden inputs or handlers from the portal.
    var inert = document.implementation.createHTMLDocument('');
    function copy(node) {
        var tag = node.tagName;
        var el = inert.createElement(/^(TABLE|TBODY|THEAD|TR|TD|TH|DIV|SPAN|P|I|U|FONT|B|STRONG|EM|BR|SMALL|LABEL|LI)$/.test(tag) ? tag : 'span');
        for (var a = 0; a < attrs.length; a++) {
            var value = node.getAttribute(attrs[a]);
            if (value && value.length <= 160) el.setAttribute(attrs[a], value);
        }
        for (var child = node.firstChild; child; child = child.nextSibling) {
            if (child.nodeType === 3) el.appendChild(inert.createTextNode(child.nodeValue));
            if (child.nodeType === 1 && !/^(INPUT|FORM|BUTTON|IFRAME|OBJECT|SCRIPT|STYLE|TEXTAREA|SELECT|IMG|SVG|TEMPLATE|NOSCRIPT)$/i.test(child.tagName))
                el.appendChild(copy(child));
        }
        return el;
    }
    function practices(doc) {
        var labels = doc.querySelectorAll('span,th,strong,label,b');
        for (var i = 0; i < labels.length; i++) {
            var node = labels[i], next = node.nextElementSibling;
            if (next && /^其[它他]课程[:：]?$/.test(node.textContent.replace(/\s/g,''))) {
                var value = copy(next).textContent.trim();
                if (value) return value;
            }
        }
        return '';
    }
    function visit(doc, depth, visible) {
        if (!doc || depth > 8 || docs >= 48) return;
        docs++;
        var other = practices(doc);
        if (other && (visible || !footer)) footer = other;
        var grid = doc.querySelectorAll('td[id],td[data-xqj]');
        var tables = doc.querySelectorAll(list);
        var html = '', count = 0, first = null, i;
        for (i = 0; i < grid.length; i++) {
            var cell = grid[i];
            if (cell.closest(list) || (!/^(?:kb[_-]?)?\d+[-_]\d+/i.test(cell.id) && !cell.hasAttribute('data-xqj'))) continue;
            cells++;
            var name = cell.querySelector(title);
            if (!name) continue;
            if (!first) first = name;
            html += copy(cell).outerHTML;
            count++;
        }
        if (html) html = '<table><tr>' + html + '</tr></table>';
        for (i = 0; i < tables.length; i++) {
            var names = tables[i].querySelectorAll(title);
            if (!names.length) continue;
            if (!first) first = names[0];
            count += names.length;
            html += copy(tables[i]).outerHTML;
        }
        // A query form in the parent can coexist with a grid in a srcdoc frame.
        // Never merge two complete timetables from different tabs.
        if (count && (!best || (visible && !best.visible) || (visible === best.visible && count > best.count)))
            best = {html:html, count:count, visible:visible, other:other, first:first};
        var frames = doc.querySelectorAll('iframe,frame');
        for (i = 0; i < frames.length; i++) {
            try {
                var frame = frames[i], inner = frame.contentDocument;
                if (inner) visit(inner, depth + 1, visible && !!frame.getClientRects().length);
                else blocked++;
            } catch (_) { blocked++; }
        }
    }
    visit((root || window).document, 0, true);
    if (identify && best) identify(best.first);
    var html = best ? best.html : '';
    var other = (best && best.other) || footer;
    if (other) {
        var escaped = inert.createElement('span');
        escaped.textContent = other;
        html += '<span>其它课程：</span>' + escaped.outerHTML;
    }
    if (html.length > 1500000) return {state:'large'};
    return {state:html ? 'ready' : 'empty', payload:html, grid:!!best, gridLength:best ? best.html.length : 0,
        docs:docs, blocked:blocked, cells:cells, practice:other};
})
