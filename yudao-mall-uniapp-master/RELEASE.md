# 微信小程序上传

在本目录执行：

```sh
npm run build:mp-weixin:release
```

正式构建使用 `scripts/wechat-release.cjs` 中的公开接口地址，目前为 `https://admin.xaygn.cn/app-api`。生成目录为工作区的 `verification/mp-weixin-cloud`，请在微信开发者工具打开此编译目录。AppID 以 `manifest.json` 为准。

构建完成后自动检查 AppID、当前 HTTPS 接口地址、旧域名或本地地址残留、无引用大图及实际包体大小。登录缓存按服务器、租户和 AppID 隔离，切换服务器后需要重新登录。

上传成功后，在微信公众平台核对当前体验版选中的版本及服务器合法域名。发布正式版本仍需单独提交审核与发布。
