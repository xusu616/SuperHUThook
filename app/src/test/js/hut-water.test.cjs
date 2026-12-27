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
    const keys = [];
    const inputs = Array.from({length: 6}, () => ({tagName: "INPUT", type: "tel", maxLength: 1, value: "",
        dispatchEvent(event) { keys.push(event.type); }}));
    const document = {
        readyState: "loading",
        addEventListener(name, callback) {
            assert.equal(name, "DOMContentLoaded");
            ready = callback;
        },
        getElementById(id) { return inputs[Number(id.slice(4)) - 1]; },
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
        KeyboardEvent: class { constructor(type) { this.type = type; } },
    });
    return {
        messages, win, ready, inputs, keys,
        fill(code, documentId = messages[0]?.split(" ")[1]) {
            win.HutWaterMonitor.onmessage({data: JSON.stringify({type: "fill_device_code", document: documentId, code})});
        },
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

test("saved code fills six fields and only opens the existing confirmation flow", () => {
    const page = fixture(origin + "/waterpage/waterHomePage");
    page.ready();
    page.fill("001234");
    assert.equal(page.inputs.map(i => i.value).join(""), "001234");
    assert.deepEqual(page.keys, ["keyup"]);
    assert.deepEqual(page.events(), ["page", "filled"]);
    page.fill("001234");
    assert.deepEqual(page.keys, ["keyup"]);
    page.fill("005678");
    assert.equal(page.inputs.map(i => i.value).join(""), "005678");
});

test("automatic fill preserves manual input and rejects stale or invalid messages", () => {
    const page = fixture(origin + "/waterpage/waterHomePage");
    page.ready();
    page.fill("001234", "another-document");
    page.fill("12345");
    page.fill("１２３４５６");
    assert.deepEqual(page.keys, []);
    page.inputs[0].value = "9";
    page.fill("001234");
    assert.equal(page.inputs[0].value, "9");
    assert.equal(page.inputs[1].value, "");
    assert.deepEqual(page.keys, []);
});

test("automatic fill does not alter other water pages", () => {
    const page = fixture(origin + "/waterpage/waterUsingPage");
    page.ready();
    page.fill("001234");
    assert.deepEqual(page.keys, []);
    assert.equal(page.inputs.map(i => i.value).join(""), "");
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
