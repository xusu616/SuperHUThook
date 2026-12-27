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

function fixture({pageUrl = origin + "/boiling/index", amount = "主钱包余额:￥0.00", enabled = true,
    queryStatus = 200, queryPath = "/homezzdx/openHomePage"} = {}) {
    const messages = [], queries = [];
    const document = {
        createElement(tag) {
            assert.equal(tag, "template");
            return {content: {querySelector: () => amount === null ? null : {textContent: amount}}};
        },
    };
    class Xhr extends EventTarget {
        open(method, url) { this.url = url; }
        send() {
            if (this.url) {
                queries.push({url: this.url, timeout: this.timeout});
                Object.assign(this, {status: queryStatus, responseURL: origin + queryPath, responseText: "fixture"});
            }
            this.dispatchEvent(new Event("loadend"));
        }
    }
    const win = {
        HutWaterMonitor: {postMessage: message => {
            messages.push(message);
            if (enabled && /^(start|end) /.test(message)) {
                win.HutWaterMonitor.onmessage({data: "query " + message.split(" ")[1]});
            }
        }},
        fetch: request => request,
    };
    const sendBefore = Xhr.prototype.send, fetchBefore = win.fetch;
    vm.runInNewContext(source, {
        window: win, document, location: new URL(pageUrl), URL, XMLHttpRequest: Xhr,
    });
    return {
        messages, queries,
        // A document-scoped request id keeps overlapping query responses separate.
        events: () => messages.map(m => m.split(" ")[0]),
        amounts: () => messages.filter(m => m.startsWith("balance ")).map(m => m.split(" ")[2]),
        untouched: () => sendBefore === Xhr.prototype.send && fetchBefore === win.fetch,
        win,
        xhr(url, body, status = 200, responseType = "json") {
            const xhr = Object.assign(new Xhr(), {responseURL: url, response: body, status, responseType});
            xhr.send();
        },
    };
}

test("failed and unrelated operations are silent and make no balance query", () => {
    const page = fixture();
    page.xhr(origin + end, success, 503);
    page.xhr(origin + start, {success: false, resultData: {result: "000000"}});
    page.xhr(origin + end, {resultData: {result: "failed"}});
    page.xhr(origin + start, "<html>login</html>", 200, "text");
    page.xhr(origin + "/drink/endUse", success);
    page.xhr("https://example.invalid" + end, success);
    assert.deepEqual(page.messages, []);
    assert.deepEqual(page.queries, []);
});

test("each successful operation queries the school using a distinct request id", () => {
    const page = fixture({pageUrl: origin + "/boiling/index?X-Id-Token=fixture-token"});
    page.xhr(origin + start, JSON.stringify(success), 200, "text");
    page.xhr(origin + end, {data: {resultData: {result: "000000"}}});
    assert.deepEqual(page.events(), ["start", "balance", "end", "balance"]);
    assert.deepEqual(page.amounts(), ["0.00", "0.00"]);
    assert.notEqual(page.messages[0].split(" ")[1], page.messages[2].split(" ")[1]);
    assert.equal(page.messages[0].split(" ")[1], page.messages[1].split(" ")[1]);
    assert.equal(page.queries.length, 2);
    for (const query of page.queries) {
        const url = new URL(query.url);
        assert.equal(url.origin, origin);
        assert.equal(url.pathname, "/homezzdx/openHomePage");
        assert.equal(url.searchParams.get("X-Id-Token"), "fixture-token");
        assert.equal(query.timeout, 5000);
    }
});

test("unavailable or expired sessions keep the device alert and mark balance unavailable", () => {
    for (const options of [{amount: null}, {queryStatus: 0}, {queryStatus: 503}, {queryPath: "/login"}]) {
        const page = fixture(options);
        page.xhr(origin + end, success);
        assert.deepEqual(page.events(), ["end", "balance"]);
        assert.deepEqual(page.amounts(), ["unavailable"]);
    }
});

test("campus card and other-origin pages keep their original browser functions", () => {
    for (const pageUrl of [origin + "/homezzdx/openHomePage", "https://ecardh5.17wanxiao.com/ecardh5/ecard_t/index.html"]) {
        const page = fixture({pageUrl});
        assert.ok(page.untouched());
        assert.deepEqual(page.messages, []);
    }
});

test("a disabled alert does not query the balance endpoint", () => {
    const page = fixture({enabled: false});
    page.xhr(origin + start, success);
    assert.deepEqual(page.events(), ["start"]);
    assert.deepEqual(page.queries, []);
});

test("fetch preserves the original promise and response body", async () => {
    const page = fixture({amount: "主钱包余额:￥12.30"});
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
    assert.deepEqual(page.events(), ["start", "balance"]);
    assert.deepEqual(page.amounts(), ["12.30"]);
});
