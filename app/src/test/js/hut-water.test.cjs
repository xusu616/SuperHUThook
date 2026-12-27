const {test} = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const source = fs.readFileSync(path.join(__dirname, "../../main/assets/hut-water.js"), "utf8");
const origin = "https://v8mobile.hut.edu.cn";
const start = "/boiling/termcodeOpenValve";
const end = "/boiling/endUse";
const success = {success: true, resultData: {result: "000000"}};

function fixture(pageUrl = origin + "/boiling/index") {
    const messages = [];
    let ready;
    const document = {
        readyState: "loading",
        addEventListener(name, callback) {
            assert.equal(name, "DOMContentLoaded");
            ready = callback;
        },
    };
    class Xhr extends EventTarget {
        send() { this.dispatchEvent(new Event("loadend")); }
    }
    const win = {
        HutWaterMonitor: {postMessage: message => messages.push(message)},
        fetch: request => request,
    };
    const sendBefore = Xhr.prototype.send, fetchBefore = win.fetch;
    vm.runInNewContext(source, {
        window: win, document, location: new URL(pageUrl), URL, XMLHttpRequest: Xhr,
    });
    return {
        messages, win, ready,
        events: () => messages.map(m => m.split(" ")[0]),
        untouched: () => sendBefore === Xhr.prototype.send && fetchBefore === win.fetch,
        xhr(url, body, status = 200, responseType = "json") {
            const xhr = Object.assign(new Xhr(), {responseURL: url, response: body, status, responseType});
            xhr.send();
        },
    };
}

test("failed and unrelated operations are silent", () => {
    const page = fixture();
    page.xhr(origin + end, success, 503);
    page.xhr(origin + start, {success: false, resultData: {result: "000000"}});
    page.xhr(origin + end, {resultData: {result: "failed"}});
    page.xhr(origin + start, "<html>login</html>", 200, "text");
    page.xhr(origin + "/drink/endUse", success);
    page.xhr("https://example.invalid" + end, success);
    assert.deepEqual(page.messages, []);
});

test("the current waterpage route reports entry and successful operations", () => {
    const page = fixture(origin + "/waterpage/waterUsingPage");
    page.ready();
    page.xhr(origin + start, JSON.stringify(success), 200, "text");
    page.xhr(origin + end, {data: {resultData: {result: "000000"}}});
    assert.deepEqual(page.events(), ["page", "start", "end"]);
    assert.notEqual(page.messages[1].split(" ")[1], page.messages[2].split(" ")[1]);
});

test("the legacy boiling route continues to work", () => {
    const page = fixture();
    page.ready();
    page.xhr(origin + end, success);
    assert.deepEqual(page.events(), ["page", "end"]);
});

test("campus card and other-origin pages keep their original functions", () => {
    for (const pageUrl of [origin + "/homezzdx/openHomePage", "https://ecardh5.17wanxiao.com/ecardh5/ecard_t/index.html"]) {
        const page = fixture(pageUrl);
        assert.ok(page.untouched());
        assert.deepEqual(page.messages, []);
    }
});

test("fetch preserves the original promise and response body", async () => {
    const page = fixture(origin + "/waterpage/waterPage");
    const body = JSON.stringify(success);
    const response = new Response(body);
    Object.defineProperty(response, "url", {value: origin + start});
    const request = Promise.resolve(response);
    const observed = page.win.fetch(request);
    assert.equal(observed, request);
    assert.equal(await (await observed).text(), body);
    for (let i = 0; !page.messages.length && i < 100; i++) {
        await new Promise(resolve => setTimeout(resolve, 5));
    }
    assert.deepEqual(page.events(), ["start"]);
});
