// This runs only in the signed-in academic origin. A new attempt is scoped
// to its own document, requested term and button press.
(function (year, semester, manual, attempt, afterSubmit, readPage) {
    'use strict';
    const origin = 'https://tdjw.ntu.edu.cn';
    const academic = w => w.location.origin === origin && w.location.pathname.indexOf('/jwglxt/') === 0;
    if (!academic(window)) return {state:'auth'};

    function control(d, name) {
        const byId = d.getElementById(name);
        return (byId && /^(INPUT|SELECT)$/.test(byId.tagName)) ? byId :
            d.querySelector('select[name="' + name + '"],input[name="' + name + '"]');
    }
    let target;
    function visit(w, depth, visible) {
        if (!w || depth > 8) return;
        const d = w.document;
        const personal = /^\/jwglxt\/kbcx\/xskbcx/i.test(w.location.pathname)
            || /xskbcx_cxXskbcxIndex/i.test(d.querySelector('form#ajaxForm')?.getAttribute('action') || '');
        const y = control(d,'xnm'), s = control(d,'xqm');
        const search = d.querySelector('#search_go,#btn_query,#btnSearch,#searchGo,[name="search_go"]');
        if (personal || w.location.pathname.indexOf('/jwglxt/kbcx/') === 0 || (y && s && search)) {
            const score = (visible ? 16 : 0) + (y && s ? 8 : 0) + (search ? 4 : 0) + (personal ? 2 : 0);
            if (!target || score > target.score) target = {page:w, doc:d, y, s, search, personal, score};
        }
        for (const frame of d.querySelectorAll('iframe,frame')) {
            try {
                if (frame.contentDocument) visit(frame.contentWindow, depth + 1, visible && !!frame.getClientRects().length);
            } catch (_) { /* cross-origin */ }
        }
    }
    visit(window, 0, true);
    if (!target) return {state:'manual'};
    const {page, doc, y, s, personal} = target;
    if (!doc.body || doc.readyState === 'loading') return {state:'loading'};

    const first = semester === '3';
    const termNumber = first ? '1' : '2';
    const compact = v => String(v).replace(/[\s\u200b-\u200f\ufeff]/g,'');
    const yearMatches = v => new RegExp('^' + year + '(?:[-~～—－–至/]' + (+year+1) + ')?(?:学年(?:度)?)?$')
        .test(compact(v));
    function termMatches(value) {
        const v = compact(value);
        return v === semester || v === termNumber || v === '0' + termNumber ||
            (first ? /^(?:第?[一1]学期|秋季?(?:学期)?)$/ : /^(?:第?[二2]学期|春季?(?:学期)?)$/).test(v);
    }
    function option(el, isYear) {
        if (!el || !el.options) return null;
        const match = isYear ? yearMatches : termMatches;
        // Some portal builds redefine Array.find. Prefer the actual Zhengfang
        // values (xnm=YYYY, xqm=3/12), even when labels are decorated.
        let byValue, byText;
        for (let i = 0; i < el.options.length; i++) {
            const o = el.options[i];
            if (o.disabled || !o.value) continue;
            if (compact(o.value) === (isYear ? year : semester)) return o;
            if (!byValue && match(o.value)) byValue = o;
            if (!byText && match(o.textContent)) byText = o;
        }
        return byValue || byText;
    }
    function matches(el, isYear) {
        if (!el) return true;
        const opt = option(el, isYear);
        return opt ? opt.value === el.value : (isYear ? yearMatches(el.value) : termMatches(el.value));
    }
    function choose(el, isYear) {
        if (!el) return;
        const opt = option(el, isYear);
        if (el.options && !opt) return;
        el.value = opt ? opt.value : (isYear ? year : semester);
        if (opt) opt.selected = true;
        // Even a preselected year can have an uninitialized dependent semester.
        for (const type of ['input','change']) {
            const event = doc.createEvent('Event');
            event.initEvent(type, true, false);
            el.dispatchEvent(event);
        }
        // The native select may be hidden behind one of Zhengfang's decorators.
        const jq = page.jQuery;
        if (typeof jq === 'function') {
            try {
                const field = jq(el);
                field.trigger('chosen:updated').trigger('liszt:updated');
                if (field.data('select2')) field.trigger('change.select2');
                if (field.data('selectpicker')) field.selectpicker('refresh');
            } catch (_) { /* native select remains usable */ }
        }
    }
    function busy() {
        if (page.jQuery && page.jQuery.active > 0) return true;
        for (const el of doc.querySelectorAll('.blockUI.blockOverlay,.loading-mask')) {
            if (el.getClientRects().length) return true;
        }
        return false;
    }
    const match = () => matches(y,true) && matches(s,false);
    const key = [year,semester,manual,attempt].join(':');
    let job = page.__ntuScheduleQuery;
    if (!job || job.key !== key) {
        job?.controller?.abort();
        job = page.__ntuScheduleQuery = {key, phase:manual || afterSubmit ? 'query' : 'year', started:Date.now()};
    }
    const elapsed = Date.now() - job.started;
    if (manual && !match()) return {state:'mismatch'};
    if (!manual && (job.phase === 'year' || job.phase === 'term')) {
        const isYear = job.phase === 'year';
        const el = isYear ? y : s;
        if (elapsed < 1800 && (busy() || (!el && (elapsed < 850 || !personal)) || (el && el.options && !option(el,isYear)))) {
            return {state:'loading'};
        }
        choose(el, isYear);
        job.phase = isYear ? 'term' : 'query';
        return {state:'selecting'};
    }

    const keys = ['kcmc','xm','cdmc','xqj','xqjmc','jcs','jc','zcd'];
    function course(row) {
        const out = {};
        for (const k of keys) if (row && row[k] != null) out[k] = String(row[k]);
        return out;
    }
    function monday(obj, depth = 0) {
        if (!obj || typeof obj !== 'object' || depth > 4) return '';
        if (String(obj.zs || obj.zsmc) === '1') {
            const m = String(obj.zrq || obj.zcrq || obj.rq || '').match(/(\d{4})[-/.年](\d{1,2})[-/.月](\d{1,2})/);
            if (m) return [m[1],m[2].padStart(2,'0'),m[3].padStart(2,'0')].join('-');
        }
        for (const name of Object.keys(obj).slice(0,60)) {
            const value = monday(obj[name], depth+1);
            if (value) return value;
        }
        return '';
    }
    function readPersonal() {
        job.controller = new page.AbortController();
        job.pending = true;
        const timeout = setTimeout(() => job.controller.abort(), 9000);
        const opt = option(s, false);
        const code = opt && /^(0?[12]|3|12)$/.test(opt.value) ? opt.value : semester;
        const menu = new URL(page.location.href).searchParams.get('gnmkdm');
        const terms = 'xnm=' + year + '&xqm=' + code;
        async function post(path, extra = '') {
            const response = await page.fetch('/jwglxt/kbcx/' + path, {
                method:'POST', mode:'same-origin', credentials:'same-origin', redirect:'error',
                headers:{'Content-Type':'application/x-www-form-urlencoded;charset=UTF-8',
                    'X-Requested-With':'XMLHttpRequest','Accept':'application/json, text/javascript, */*; q=0.01'},
                body:terms + extra, signal:job.controller.signal
            });
            if (!response.ok) throw new Error('No timetable');
            return response.json();
        }
        const dates = post('xskbcxZccx_cxZcByXnxq.html?gnmkdm=N2154')
            .then(data => monday(data)).catch(() => '');
        const validTerm = r => !r || ((!r.xnm || yearMatches(r.xnm)) && (!r.xqm || termMatches(r.xqm)));
        async function request() {
            const menus = ['N2151'];
            if (menu && /^N\d{3,10}$/.test(menu) && menu !== 'N2151') menus.push(menu);
            if (menu !== 'N253508') menus.push('N253508');
            for (const id of menus) {
                let data;
                try {
                    data = await post('xskbcx_cxXsgrkb.html?gnmkdm=' + id, '&kzlx=ck&xsdm=&kclbdm=');
                } catch (_) { continue; }
                if (!data) continue;
                for (const src of [data, data.datas, data.data, data.data?.datas]) {
                    if (!src) continue;
                    const list = Array.isArray(src.kbList) && src.kbList.length ? src.kbList : src.rows;
                    if (!Array.isArray(list) || !list.some(r => r?.kcmc && r.zcd)) continue;
                    const practices = Array.isArray(src.sjkList) ? src.sjkList : [];
                    if (![data,src].every(validTerm) || !list.every(validTerm) || !practices.every(validTerm)) {
                        job.wrongTerm = true;
                        continue;
                    }
                    const output = {kbList:list.map(course), sjkList:practices.map(course)};
                    if (typeof src.sjkList === 'string') output.practiceText = src.sjkList;
                    // A slow academic-calendar request must not hide a successful timetable.
                    output.monday = await Promise.race([dates, new Promise(resolve => setTimeout(() => resolve(''),650))]);
                    job.result = output;
                    return;
                }
            }
        }
        request().catch(() => {}).finally(() => {
            clearTimeout(timeout);
            job.controller.abort();
            job.pending = false;
        });
    }

    const markup = snapshot => snapshot.grid ? snapshot.payload.slice(0, snapshot.gridLength) : '';
    function refreshed() {
        let first;
        const snapshot = readPage(page, node => { first = node; });
        // A refresh can recreate every course node with exactly the same text.
        const fresh = snapshot.grid && (markup(snapshot) !== job.before || first !== job.first);
        return {snapshot, fresh};
    }
    if (job.phase === 'query') {
        if (!manual && !afterSubmit && !match() && elapsed < 3000) {
            // Retrying an already selected year can reset its dependent menu indefinitely.
            if (!matches(y,true)) choose(y, true);
            else if (!matches(s,false)) choose(s, false);
            return {state:'selecting'};
        }
        if (!manual && !afterSubmit && match() && y && s) {
            let search = target.search;
            if (!search) {
                for (const el of doc.querySelectorAll('button,input[type="button"],a.btn')) {
                    if (/^(查询|确定)$/.test(compact(el.textContent || el.value || ''))) { search = el; break; }
                }
            }
            if (search && (search.disabled || busy()) && elapsed < 4000) return {state:'loading'};
            if (search && !search.disabled) {
                job.before = markup(readPage(page, node => { job.first = node; }));
                job.clicked = true;
                search.click();
            }
        }
        job.phase = 'waiting';
        // The menus may only expose a subset of terms. Ask for the chosen term
        // directly and verify the response instead of inferring availability.
        if (personal && academic(page) && typeof page.fetch === 'function' && page.AbortController) readPersonal();
        if (job.pending || job.clicked) return {state:'querying'};
    }
    if (job.result) {
        const result = job.result;
        if (!result.sjkList.length && !result.practiceText && match()) {
            const {snapshot, fresh} = refreshed();
            if (manual || afterSubmit || (job.clicked && fresh))
                result.practiceText = snapshot.practice;
        }
        const payload = JSON.stringify(result);
        return payload.length <= 1500000 ? {state:'ready',payload} : {state:'large'};
    }
    if (job.pending) return {state:'querying'};
    if (job.wrongTerm || !match()) return {state:'mismatch'};
    if (busy()) return {state:'loading'};
    if (manual || afterSubmit) return readPage(page);
    if (!job.clicked) return {state:'manual'};
    // Compare the actual timetable, including child documents. A spinner or a
    // changed footer alone must never authorize importing the previous grid.
    const {snapshot:current, fresh} = refreshed();
    if (current.state === 'large') return current;
    if (!fresh) return {state:'querying'};
    if (job.latest !== current.payload) {
        job.latest = current.payload;
        job.changed = Date.now();
    }
    return Date.now() - job.changed >= 450 ? current : {state:'querying'};
})
