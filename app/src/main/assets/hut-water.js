(() => {
    "use strict";
    const origin = "https://v8mobile.hut.edu.cn";
    const bridge = window.HutWaterMonitor;
    if (location.origin !== origin || !location.pathname.startsWith("/boiling/") || !bridge) return;

    const start = "/boiling/termcodeOpenValve";
    const end = "/boiling/endUse";
    const send = XMLHttpRequest.prototype.send;
    const open = XMLHttpRequest.prototype.open;
    const documentId = Date.now().toString(36) + "-" + Math.random().toString(36).slice(2);
    let requestId = 0;
    bridge.onmessage = event => {
        if (typeof event.data === "string" && event.data.startsWith("query ")) {
            queryBalance(event.data.slice(6));
        }
    };

    function responsePath(url) {
        if (!url) return "";
        const target = new URL(url, location.href);
        return target.origin === origin ? target.pathname : "";
    }

    function readBalance(html) {
        const template = document.createElement("template");
        template.innerHTML = html;
        const text = template.content.querySelector('span[name="showbalanceid"]')?.textContent;
        const amount = text?.trim().match(/^(?:主钱包余额\s*[:：]\s*)?[￥¥]?\s*(-?\d{1,9}(?:\.\d{1,2})?)\s*元?$/);
        return amount?.[1];
    }

    function queryBalance(id) {
        const url = new URL("/homezzdx/openHomePage", origin);
        const token = new URL(location.href).searchParams.get("X-Id-Token");
        if (token) url.searchParams.set("X-Id-Token", token);
        const xhr = new XMLHttpRequest();
        open.call(xhr, "GET", url.href);
        xhr.timeout = 5000;
        xhr.addEventListener("loadend", () => {
            const valid = xhr.status >= 200 && xhr.status < 300 &&
                responsePath(xhr.responseURL) === "/homezzdx/openHomePage";
            const amount = valid ? readBalance(xhr.responseText) : undefined;
            bridge.postMessage("balance " + id + " " + (amount ?? "unavailable"));
        }, {once: true});
        // Use the SDK's current same-origin cookies and the unwrapped send method.
        send.call(xhr);
    }

    function observe(path, body) {
        if (path !== start && path !== end) return;
        if (typeof body === "string") {
            try { body = JSON.parse(body); }
            catch (error) { if (error instanceof SyntaxError) return; throw error; }
        }
        const result = body?.resultData ? body : body?.data;
        if (body?.success === false || result?.success === false || result?.resultData?.result !== "000000") return;
        if (path === start && result.success !== true) return;
        const id = documentId + "-" + (++requestId);
        bridge.postMessage((path === start ? "start " : "end ") + id);
    }

    function onXhrFinished() {
        if (this.status < 200 || this.status >= 300) return;
        const path = responsePath(this.responseURL);
        if (path !== start && path !== end) return;
        if (this.responseType === "" || this.responseType === "text" || this.responseType === "json") {
            observe(path, this.response);
        }
    }

    XMLHttpRequest.prototype.send = function (...args) {
        this.addEventListener("loadend", onXhrFinished, {once: true});
        return send.apply(this, args);
    };

    if (window.fetch) {
        const fetch = window.fetch;
        window.fetch = function (...args) {
            const pending = fetch.apply(this, args);
            pending.then(response => {
                if (!response.ok) return;
                const path = responsePath(response.url);
                if (path !== start && path !== end) return;
                return response.clone().text().then(body => observe(path, body));
            }).catch(() => { /* Failed requests provide no confirmed device result. */ });
            return pending;
        };
    }
})();
