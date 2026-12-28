function hutAppearance(mode, disableRefresh = false, hasWallpaper = false) {
    if (window !== window.top) return;
    const school = /^https?:$/.test(location.protocol) && /(^|\.)hut\.edu\.cn$/i.test(location.hostname);
    const localUniPage = location.pathname.endsWith("/__uniappview.html") &&
        (location.protocol === "file:" || location.hostname === "localhost" || location.hostname === "127.0.0.1");
    if (!school && !localUniPage) return;
    disableRefresh = localUniPage && disableRefresh;
    hasWallpaper = localUniPage && hasWallpaper;
    const key = Symbol.for("dev.xvsu.hutwatch.appearance");
    if (window[key]?.mode === mode && window[key].disableRefresh === disableRefresh &&
        window[key].hasWallpaper === hasWallpaper &&
        window[key].style.isConnected) return;
    window[key]?.stop();
    if (!mode && !disableRefresh) return;
    if (!document.documentElement) {
        document.addEventListener("DOMContentLoaded", () => hutAppearance(mode, disableRefresh, hasWallpaper), {once: true});
        return;
    }

    const mark = "data-hutwatch-tone";
    const serviceRefresh = ".main-box-service .main-page[data-v-27ce4d95]";
    const style = document.createElement("style");
    if (mode) {
        style.textContent = `[${mark}~="paper"] { background-color: transparent !important }
            [${mark}~="panel"] { background-color: #202124 !important }
            [${mark}~="ink"] { color: white !important }`;
        if (localUniPage) {
            // These page and refresh layers paint independently of their visible geometry.
            style.textContent += `
                .main-box[data-v-df0e8866], .bg[data-v-df0e8866], .status-bar-fixedbg[data-v-df0e8866],
                .main-box-new-bg[data-v-df0e8866], .main-box-wrap[data-v-df0e8866],
                .main-page[data-v-27ce4d95]:has(.main-box[data-v-df0e8866]),
                .data-page[data-v-27ce4d95]:has(.main-box[data-v-df0e8866]) {
                    background-color: transparent !important; background-image: none !important;
                }
                .striped-bg[data-v-df0e8866], .tail-square-bg[data-v-df0e8866] { visibility: hidden !important }
                ${serviceRefresh}, ${serviceRefresh} > .data-page[data-v-27ce4d95],
                ${serviceRefresh} .services-all, .main-box-service .top-box,
                .dayTable:has(.calendar_body) { background-color: transparent !important }`;
            const grid = ".m-content[data-v-7df90d44] :is(.dayTable[data-v-08137ca4], .dayTable[data-v-1c882ed9])";
            const gridLine = mode === 2 ? "rgba(220, 225, 235, .24)" : "rgba(89, 97, 110, .22)";
            // The stock quarter-hour rules are white-on-white. Preserve their space with a transparent stroke.
            style.textContent += `
                ${grid} .cal_tr:not(.hasTime) > .right_content { border-top-color: transparent !important }
                ${grid} .cal_tr.hasTime > .right_content { border-top-color: ${gridLine} !important }
                ${grid}, ${grid} .calendar_column_week {
                    border-color: ${gridLine} !important;
                }
                ${grid} .calendar_column_week:nth-child(2n) {
                    background-color: rgba(127, 132, 142, .06) !important;
                }`;
            if (hasWallpaper) {
                const timetable = ".m-calendar[data-v-7df90d44]:has(.m-content[data-v-7df90d44] .dayTable)";
                // Only the Messages shell and the day/week timetable layers cover the wallpaper.
                style.textContent += `
                    .news-contain[data-v-10806560],
                    .news-contain[data-v-10806560] > .uni-navbar > .uni-navbar__content,
                    .news-contain[data-v-10806560] :is(.news-bg, .news-content)[data-v-10806560],
                    ${timetable}, ${timetable} .m-content[data-v-7df90d44],
                    ${timetable} :is(.main-page, .data-page)[data-v-27ce4d95]:has(.dayTable),
                    .bg[data-v-7df90d44]:has(+ .m-calendar[data-v-7df90d44] .m-content .dayTable) {
                        background-color: transparent !important;
                    }`;
            }
        }
    }
    (document.head || document.documentElement).appendChild(style);
    const pending = new Set();
    const gestureListeners = new AbortController();
    const guarded = new WeakSet();
    let frame = 0;
    let paint = new WeakMap();

    function guardRefresh() {
        if (!disableRefresh) return;
        for (const refresh of document.querySelectorAll(serviceRefresh)) {
            if (!guarded.has(refresh)) {
                guarded.add(refresh);
                for (const type of ["touchstart", "touchmove", "touchend", "touchcancel"]) {
                    refresh.addEventListener(type, event => {
                        if (event.target === refresh) event.stopImmediatePropagation();
                    }, {capture: true, passive: true, signal: gestureListeners.signal});
                }
            }
            // Stop at the component boundary after the list's own handlers have run.
            // Without preventDefault the browser still scrolls and dispatches clicks.
            for (const child of refresh.children) {
                if (guarded.has(child)) continue;
                guarded.add(child);
                for (const type of ["touchstart", "touchmove", "touchend", "touchcancel"]) {
                    child.addEventListener(type, event => {
                        if (child.parentElement?.matches(serviceRefresh)) event.stopPropagation();
                    }, {passive: true, signal: gestureListeners.signal});
                }
            }
        }
    }

    function channels(color) {
        const match = /^rgba?\(\s*(\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)$/.exec(color);
        if (!match) return null;
        const rgb = match.slice(1, 4).map(Number);
        return {low: Math.min(...rgb), high: Math.max(...rgb), alpha: Number(match[4] ?? 1)};
    }

    function fillsPage(el) {
        if (el.matches("html,body,#app,uni-page,uni-page-wrapper,uni-page-body")) return true;
        if (localUniPage && el.matches(".m-calendar") && el.querySelector(".calendar_body")) return true;
        if (el.closest("table,[role=grid],[class*=calendar i],[class*=schedule i],[class*=timetable i]")) return false;
        const rect = el.getBoundingClientRect();
        const width = document.documentElement.clientWidth;
        // The service tab creates new full-width sections while refreshing its scroll view.
        if (localUniPage && el.closest(".main-box-service") && el.matches("uni-view,div") &&
            rect.width >= width * .9) return true;
        return rect.width >= width * .95 &&
            rect.height >= document.documentElement.clientHeight * .65;
    }

    function darkCanvas(el) {
        for (let node = el; node; node = node.parentElement) {
            const entry = paint.get(node);
            if (!entry) continue;
            if (entry.panel) return true;
            if (entry.opaque) return entry.dark;
        }
        return true;
    }

    function update() {
        frame = 0;
        guardRefresh();
        if (!mode) {
            pending.clear();
            return;
        }
        const elements = new Set();
        for (const tree of pending) {
            if (!tree.isConnected) continue;
            elements.add(tree);
            for (const child of tree.querySelectorAll("*")) elements.add(child);
        }
        pending.clear();
        for (const el of elements) el.removeAttribute(mark);
        const changes = [];
        for (const el of elements) {
            if (!(el instanceof HTMLElement) || el.matches("script,style,img,video,canvas,iframe")) continue;
            const css = getComputedStyle(el);
            const bg = channels(css.backgroundColor);
            const ink = mode === 2 && channels(css.color);
            const opaque = bg && bg.alpha >= .88;
            const lightFill = opaque && bg.low >= 230 && bg.high - bg.low <= 20 && css.backgroundImage === "none";
            const paper = lightFill && fillsPage(el);
            const panel = mode === 2 && lightFill && !paper;
            paint.set(el, {paper, panel, opaque: opaque && !paper, dark: opaque && bg.high < 96});
            const drawsText = el.matches("input, textarea, select") ||
                Array.from(el.childNodes).some(node => node.nodeType === 3 && node.textContent.trim());
            changes.push([el, drawsText && ink && ink.alpha > 0 && ink.high < 192 && ink.high - ink.low <= 40]);
        }
        for (const [el, ink] of changes) {
            const entry = paint.get(el);
            const marks = [entry.paper && "paper", entry.panel && "panel", ink && darkCanvas(el) && "ink"].filter(Boolean);
            if (marks.length) el.setAttribute(mark, marks.join(" "));
        }
    }

    pending.add(document.documentElement);
    update();
    const observer = new MutationObserver(records => {
        if (!style.isConnected && document.documentElement) {
            (document.head || document.documentElement).appendChild(style);
            pending.add(document.documentElement);
        }
        for (const record of records) {
            if (record.type === "attributes") {
                pending.add(record.target);
            } else if (record.type === "characterData") {
                if (record.target.parentElement) pending.add(record.target.parentElement);
            } else {
                for (const node of record.addedNodes) {
                    if (node instanceof HTMLElement) pending.add(node);
                    else if (node.nodeType === 3 && record.target instanceof HTMLElement) pending.add(record.target);
                }
            }
        }
        if (pending.size && !frame) frame = requestAnimationFrame(update);
    });
    observer.observe(document, {
        subtree: true, childList: true, characterData: true, attributes: true, attributeFilter: ["class", "style"]
    });
    window[key] = {mode, disableRefresh, hasWallpaper, style, stop() {
        observer.disconnect();
        cancelAnimationFrame(frame);
        gestureListeners.abort();
        style.remove();
        paint = new WeakMap();
        for (const el of document.querySelectorAll("[" + mark + "]")) el.removeAttribute(mark);
        delete window[key];
    }};
}
