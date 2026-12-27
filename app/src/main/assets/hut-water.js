(() => {
    "use strict";
    const origin = "https://v8mobile.hut.edu.cn";
    const bridge = window.HutWaterMonitor;
    if (location.origin !== origin || !bridge ||
        !(location.pathname.startsWith("/boiling/") || location.pathname.startsWith("/waterpage/"))) return;

    const start = "/boiling/termcodeOpenValve";
    const end = "/boiling/endUse";
    const send = XMLHttpRequest.prototype.send;
    const documentId = Date.now().toString(36) + "-" + Math.random().toString(36).slice(2);
    let requestId = 0;
    let lastFilled = null;
    bridge.onmessage = event => {
        let message;
        try { message = JSON.parse(event.data); }
        catch (error) { if (error instanceof SyntaxError) return; throw error; }
        if (message?.type !== "fill_device_code" || message.document !== documentId ||
            location.pathname !== "/waterpage/waterHomePage" || !/^[0-9]{6}$/.test(message.code)) return;
        const inputs = [1, 2, 3, 4, 5, 6].map(i => document.getElementById("code" + i));
        if (!inputs.every(input => input?.tagName === "INPUT" && input.type === "tel" && input.maxLength === 1)) return;
        const current = inputs.map(input => input.value).join("");
        if (current === message.code || (current !== "" && current !== lastFilled)) return;
        inputs.forEach((input, i) => { input.value = message.code[i]; });
        lastFilled = message.code;
        // The verified school handler only opens its confirmation panel on this keyup.
        inputs[5].dispatchEvent(new KeyboardEvent("keyup", {key: message.code[5], bubbles: true}));
        bridge.postMessage("filled " + documentId + "-" + (++requestId));
    };
    const ready = () => bridge.postMessage("page " + documentId);
    if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", ready, {once: true});
    else ready();

    function responsePath(url) {
        if (!url) return "";
        const target = new URL(url, location.href);
        return target.origin === origin ? target.pathname : "";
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
