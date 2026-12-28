const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const source = fs.readFileSync(path.join(__dirname, "../../main/assets/hut-profile-avatar.js"), "utf8");
const imageUrl = "https://images.example.test/portrait?file=1&version=2#position";
const success = { statusCode: 200, data: JSON.stringify({ data: { imageUrl } }) };

function fixture({ choice = [null, { tempFilePaths: ["/test/photo.png"] }], upload = success, saved } = {}) {
    const events = [];
    const page = {
        imgSrc: "old",
        testToken: "session",
        cancel() { events.push("close"); }
    };
    const uni = {
        async chooseImage(options) { events.push(options.sourceType[0]); return choice; },
        $emit(name, image) { events.push([name, image]); },
        showToast(options) { events.push(options.title); }
    };
    const api = {
        async uploadPic(file, part) { events.push(["upload", file, part]); return upload; },
        async savePic({ imageUrl }) { events.push(["save", imageUrl]); return saved || { statusCode: 204 }; }
    };
    const makePicker = vm.runInNewContext("(" + source + ")", { uni });
    const pick = makePicker(api, "https://configured.example.test", value => value);
    return { page, events, pick: index => pick.call(page, index) };
}

test("successful uploads save through the school API before displaying the encoded portrait URL", async () => {
    const profile = fixture();
    await profile.pick(1);
    assert.deepEqual(profile.events, [
        "close", "album", ["upload", "/test/photo.png", "file"], ["save", imageUrl], ["avatar:changed", imageUrl]
    ]);
    const portrait = new URL(profile.page.imgSrc);
    assert.equal(portrait.origin, "https://configured.example.test");
    assert.equal(portrait.searchParams.get("imageUrl"), imageUrl);
    assert.equal(portrait.searchParams.size, 2);
    assert.equal(profile.page.hutwatchAvatarPending, false);
});

test("an upload error stops before saving and keeps the displayed avatar", async () => {
    const profile = fixture({ upload: { ...success, statusCode: 500 } });
    await profile.pick(1);
    assert.deepEqual(profile.events, ["close", "album", ["upload", "/test/photo.png", "file"], "头像上传失败，请稍后重试"]);
    assert.equal(profile.page.imgSrc, "old");
});

test("a save error keeps the current avatar, even when the upload succeeded", async () => {
    const profile = fixture({ saved: { statusCode: 403 } });
    await profile.pick(1);
    assert.deepEqual(profile.events.slice(-2), [["save", imageUrl], "学校服务未能保存头像，请稍后重试"]);
    assert.equal(profile.page.imgSrc, "old");
});

test("cancelling the picker starts no upload and releases the pending flag", async () => {
    const profile = fixture({ choice: [{ errMsg: "chooseImage:fail cancel" }] });
    await profile.pick(0);
    assert.deepEqual(profile.events, ["close", "camera"]);
    assert.equal(profile.page.hutwatchAvatarPending, false);
});
