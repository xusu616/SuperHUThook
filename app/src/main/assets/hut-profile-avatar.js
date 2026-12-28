function profileAvatarPicker(api, portraitBase, normalize) {
    return function (index) {
        var page = this;
        if (index !== 0 && index !== 1) return;
        if (page.hutwatchAvatarPending) return;
        page.hutwatchAvatarPending = true;
        page.cancel();
        var failure = "无法读取所选头像";

        function succeeded(result) {
            return result && result.statusCode >= 200 && result.statusCode < 300 &&
                (!result.data || result.data.success !== false);
        }

        function showPortrait(image) {
            if (!page.testToken) throw new Error();
            page.imgSrc = normalize(portraitBase + "/api/v1/personal/me/portrait") +
                "?idToken=" + encodeURIComponent(page.testToken) + "&imageUrl=" + encodeURIComponent(image);
            uni.$emit("avatar:changed", image);
        }

        return uni.chooseImage({
            count: 1, sizeType: ["original", "compressed"], sourceType: [index === 0 ? "camera" : "album"]
        }).then(function (choice) {
            if (choice && choice[0]) {
                if (/cancel/i.test(choice[0].errMsg || "")) return;
                throw new Error();
            }
            var files = choice && choice[1] && choice[1].tempFilePaths;
            if (!files || !files[0]) throw new Error();
            failure = "头像上传失败，请稍后重试";
            return api.uploadPic(files[0], "file").then(function (response) {
                if (!succeeded(response)) throw new Error();
                var payload = typeof response.data === "string" ? JSON.parse(response.data) : response.data;
                var image = payload && payload.data && payload.data.imageUrl;
                if (typeof image !== "string" || !image.trim()) throw new Error();
                failure = "学校服务未能保存头像，请稍后重试";
                return api.savePic({imageUrl: image}).then(function (saved) {
                    if (!succeeded(saved)) throw new Error();
                    failure = "头像已保存，重新打开个人信息可刷新";
                    if (page.testToken) showPortrait(image);
                    else return page.getToken().then(function () { showPortrait(image); });
                });
            });
        }).catch(function (error) {
            if (failure !== "无法读取所选头像" || !/cancel/i.test(error && error.errMsg || "")) {
                uni.showToast({title: failure, icon: "none"});
            }
        }).then(function () {
            page.hutwatchAvatarPending = false;
        });
    };
}
