(function (q) {
    'use strict';
    if (location.origin !== 'https://tdjw.ntu.edu.cn' || location.pathname !== q.path)
        return {error:'已离开教务查询页，请重新连接。'};
    const byId = id => document.getElementById(id);
    const grid = byId('tabGrid'), search = byId('search_go');
    const wait = hint => ({hint:hint || '正在等待教务系统返回结果'});
    const rooms = !!q.week;
    const visible = el => el && el.getClientRects().length && getComputedStyle(el).visibility !== 'hidden';
    // Expired sessions can return an HTML login form or a timeout dialog at the
    // original query URL. A stale grid underneath it is never a complete result.
    if (document.readyState === 'complete') {
        const password = document.querySelector('form input[type="password"]');
        const notices = document.querySelectorAll('[role="alert"],[role="dialog"],.modal,.bootbox,.layui-layer');
        const expired = /(?:登录|登陆|会话|身份认证)(?:状态|信息|时间)?\s*(?:已|已经)?(?:过期|超时|失效)|请(?:先|重新)(?:登录|登陆)/;
        if (visible(password) || ((!grid || !search) && expired.test(document.body?.innerText || '')))
            return {loginRequired:true};
        for (let i=0; i<notices.length; i++)
            if (visible(notices[i]) && expired.test(notices[i].innerText || '')) return {loginRequired:true};
    }
    if (!grid || !search || document.readyState !== 'complete') {
        const reason = (document.body?.innerText || '').match(/[^。\n]{0,24}(?:无权访问|没有权限|未开放|无访问权限)[^。\n]{0,24}/);
        return reason ? {error:reason[0]} : wait('正在加载查询表单');
    }
    // Each connection owns a new document. Ignore initial, possibly wrong-term grid rows.
    const state = window.__ntuCampusQuery || (window.__ntuCampusQuery = {
        phase:0, page:1, rows:[], changed:false, since:Date.now()
    });
    const busy = () => visible(byId('load_tabGrid')) || grid.getAttribute('aria-busy') === 'true';
    const elapsed = () => Date.now() - state.since;
    // The portal loads legacy helpers that replace Array.from and other array
    // methods. Walk native option lists / node lists by index in this document.
    const text = el => String(el && el.textContent || '').replace(/^[\s\u200b]+|[\s\u200b]+$/g,'');
    function choose(id, label, value) {
        const s = byId(id);
        if (!s || !s.options) return false;
        let option;
        for (let i=0; i<s.options.length; i++) {
            const o = s.options[i];
            if (o && !o.disabled && (text(o) === label || (value !== undefined && o.value === value))) {
                option = o;
                break;
            }
        }
        if (!option) return false;
        if (!option.selected || (s.multiple && s.selectedOptions.length !== 1)) {
            s.selectedIndex = option.index;
            const event = document.createEvent('Event');
            event.initEvent('change', true, false);
            s.dispatchEvent(event);
            try {
                if (typeof window.jQuery === 'function') window.jQuery(s).trigger('chosen:updated');
            } catch (_) { /* verify the native control below */ }
        }
        return true;
    }
    function slots(id, from, to) {
        const group = byId(id);
        if (!group) return false;
        const cells = group.querySelectorAll('th.selectTH');
        const wanted = cell => +text(cell) >= from && +text(cell) <= to;
        let count = 0;
        for (let i=0; i<cells.length; i++) if (wanted(cells[i])) count++;
        if (count !== to-from+1) return false;
        // Drive the same jQuery UI selectable as a tap, including its stop callbacks.
        for (let i=0; i<cells.length; i++) {
            const cell = cells[i];
            if (cell.classList.contains('ui-selected') === wanted(cell)) continue;
            const rect = cell.getBoundingClientRect();
            const opts = {bubbles:true,cancelable:true,ctrlKey:true,view:window,
                clientX:rect.left+rect.width/2,clientY:rect.top+rect.height/2,button:0};
            for (const type of ['mousedown','mouseup','click']) {
                const event = new MouseEvent(type,opts);
                if (!event.which) Object.defineProperty(event,'which',{value:1});
                cell.dispatchEvent(event);
            }
        }
        // Some mobile layouts expand a tap to an entire session. Keep the
        // selectable's final selection exactly equal to the native range.
        for (let i=0; i<cells.length; i++) cells[i].classList.toggle('ui-selected',wanted(cells[i]));
        return true;
    }
    function selected(id, first, last) {
        const group = byId(id);
        if (!group) return false;
        const cells = group.querySelectorAll('th.selectTH.ui-selected');
        if (cells.length !== last-first+1) return false;
        for (let i=0; i<cells.length; i++) if (+text(cells[i]) !== first+i) return false;
        return true;
    }
    function watch(button, change) {
        state.changed = false;
        state.since = Date.now();
        if (state.observer) state.observer.disconnect();
        const observer = new MutationObserver(() => {
            state.changed = true;
            observer.disconnect();
        });
        state.observer = observer;
        observer.observe(grid,{childList:true,subtree:true,characterData:true});
        if (change) {
            const event = document.createEvent('Event');
            event.initEvent('change',true,false);
            button.dispatchEvent(event);
        } else button.click();
    }
    function progress() {
        return '正在读取第 '+state.page+' 页'+(state.total?'，共 '+state.total+' 页':'');
    }
    if (busy()) return wait(state.phase === 4 ? progress() : null);
    const number = q.semester === 3 ? '1' : '2';
    if (state.phase === 0) {
        const year = q.year + '-' + (q.year+1);
        const ok = rooms ? choose('dm_cx',year+'-'+number,q.year+'-'+q.semester) :
            choose('cx_xnm',year,String(q.year));
        if (!ok) return {error:'教务系统未提供所选学年，请更换学期。'};
        state.phase = 1;
        state.since = Date.now();
        return wait('正在核对学期');
    }
    if (state.phase === 1) {
        if (elapsed() < 450) return wait();
        const ok = rooms ? choose('xqh_id',q.campus) : choose('cx_xqm',number,String(q.semester));
        if (!ok) return {error:'未找到所选学期或校区。'};
        state.phase = 2;
        state.since = Date.now();
        return wait('正在设置查询条件');
    }
    if (state.phase === 2) {
        if (elapsed() < 500) return wait();
        if (rooms) {
            if (!choose('cdlb_id',q.category)) return {error:'当前校区未提供所选场地类别。'};
            if (byId('cdmc')) byId('cdmc').value = '';
            if (!slots('selectTR_ZC',q.week,q.week)) return {error:'无法选中该教学周，请核对学校开放的周次。'};
            if (!slots('selectTR_XQJ',q.day,q.day) || !slots('selectTR_JC',q.first,q.last))
                return {error:'无法选中指定星期或节次，请重试。'};
        }
        state.phase = 3;
        state.since = Date.now();
        return wait();
    }
    if (state.phase === 3) {
        if (elapsed() < 400) return wait();
        const label = id => text(byId(id)?.selectedOptions[0]);
        const year = q.year+'-'+(q.year+1);
        if (rooms ? label('dm_cx') !== year+'-'+number || label('xqh_id') !== q.campus ||
            label('cdlb_id') !== q.category || byId('cdmc')?.value :
            label('cx_xnm') !== year || label('cx_xqm') !== number)
            return {error:'教务页面的查询条件发生变化，请重新查询。'};
        if (rooms) {
            if (!selected('selectTR_ZC',q.week,q.week) || !selected('selectTR_XQJ',q.day,q.day) ||
                !selected('selectTR_JC',q.first,q.last))
                return {error:'教务页面的时间选择发生变化，请重新查询。'};
        }
        state.phase = 4;
        watch(search);
        return wait();
    }
    const hint = progress();
    if (state.resizing && !state.changed && elapsed() > 2500) {
        // Some versions of the pager only apply a page size on the next search.
        state.resizing = false;
        watch(search);
        return wait(hint);
    }
    if (elapsed() > 18000) return {error:'未收到新的教务记录，请核对查询条件或稍后再试。'};
    if (!state.changed || elapsed() < 240) return wait(hint);
    state.resizing = false;
    const rows = grid.querySelectorAll('tr.jqgrow');
    const pager = byId('sp_1_pager');
    const total = pager ? Number(text(pager)) : NaN;
    const current = document.querySelector('.ui-pg-input');
    if (!rows.length) {
        if (state.page===1 && /没有符合条件记录|暂无数据|没有符合条件的记录|未查询到/.test(grid.textContent))
            return {rows:[]};
        return wait(hint);
    }
    if (!Number.isInteger(total) || total < state.page || !current || +current.value !== state.page)
        return wait(hint);
    // Change the grid's own page size only after it has the selected query.
    // Reread page one before appending anything, so page boundaries never mix.
    if (rooms && state.page === 1 && total > 1 && !state.sizeChecked) {
        state.sizeChecked = true;
        const size = document.querySelector('select.ui-pg-selbox');
        if (size && !size.disabled && Number(size.value) < 100) {
            for (let i=0; i<size.options.length; i++) {
                const option = size.options[i];
                if (!option.disabled && option.value === '100') {
                    size.selectedIndex = i;
                    state.resizing = true;
                    watch(size,true);
                    return wait('正在加载教室列表');
                }
            }
        }
    }
    if (state.total && state.total !== total) return {error:'教务数据已变化，请重新查询。'};
    state.total = total;
    const fields = rooms ? ['cdbh','cdmc','xqmc','cdlbmc','zws','jxlmc','bz'] :
        ['xnmc','xqmmc','kcmc','kssj','cdmc','cdxqmc','zwh','ksbz','bzxx'];
    for (let i=0; i<rows.length; i++) {
        const row = rows[i];
        const record = {};
        for (let f=0; f<fields.length; f++) {
            const field = fields[f];
            const cell = row.querySelector('[aria-describedby="tabGrid_'+field+'"]');
            record[field] = text(cell).slice(0,300);
        }
        if (rooms ? !record.cdmc || (record.xqmc && record.xqmc !== q.campus) :
            !record.kcmc || !record.xnmc.startsWith(String(q.year)) || record.xqmmc !== number)
            return {error:'返回的记录与所选条件不符，请重新查询。'};
        state.rows[state.rows.length] = record;
    }
    if (state.page === total) return {rows:state.rows};
    const next = byId('next_pager');
    if (total > 100 || !next || next.classList.contains('ui-state-disabled'))
        return {error:'无法完整读取分页，请缩小查询范围后重试。'};
    state.page++;
    watch(next);
    return wait(progress());
})
