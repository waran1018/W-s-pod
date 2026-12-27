# W's pod 下载页

这是纯静态下载页：`index.html` + `styles.css` + `app.js` + `releases.js`，不需要安装依赖或构建。整个 `docs/` 目录可直接作为 GitHub Pages 的发布源。

## 第一次上线

1. 把整个项目推到 GitHub，确认 `docs/index.html` 在仓库根目录下的 `docs/` 中。
2. 打开仓库 **Settings → Pages**。
3. **Build and deployment → Source** 选 **Deploy from a branch**，Branch 选 `main`，目录选 `/docs`，保存。
4. 等一两分钟，访问 `https://<你的用户名>.github.io/<仓库名>/`。
5. 打开 `docs/releases.js`，把顶部的 `repo: "waran258/IpodPlayer"` 改成你实际的 `owner/repo`。页头的 GitHub 按钮会跟着更新。

## 发新版本

只需要改 `docs/releases.js`，页面会自动更新首页按钮、版本号、大小、下载文件名、校验值和更新日志标签页。

1. 把新 APK 上传到 `docs/releases/`（文件名示例：`Wspod-v1.1.2-debug.apk`）。
   - 也可以上传到 GitHub Releases，然后把该版本 `download.url` 写成完整的 Release 资源地址；这时可省略本地文件。
   - 如果 `download.url` 留空，页面会按 `https://github.com/<repo>/releases/download/<version>/<file>` 自动拼地址。
2. 在 `docs/releases.js` 的 `releases` 数组**最上面**新增一个版本对象。
3. 把顶部的 `latest` 改成新版本号。下载按钮、首页版本号、大小和校验值都优先读取最新这个对象。
4. 旧版本可以保留对象但删掉 `download` 字段，这样标签页还在，只显示更新日志。

一个最小版本对象：

```js
{
  version: "v1.1.2",
  code: 149,
  date: "2026-12-28",
  title: "一句话概括这一版",
  summary: "一两句说明这一版解决了什么。",
  changes: [
    "每条改动写一项，页面会按顺序显示。",
    "可以继续追加。"
  ],
  download: {
    label: "Android 版 · Debug APK",
    file: "Wspod-v1.1.2-debug.apk",
    size: "12.4 MB",
    url: "./releases/Wspod-v1.1.2-debug.apk",
    sha256: "APK 的 SHA-256，可留空"
  }
}
```

## 更新日志标签页

`releases` 里每个对象自动生成一个版本标签页，最新的排最前，默认选中 `latest`。支持鼠标点击和键盘 `←` `→` `Home` `End`。没有自动轮播、没有跑马灯。

## 其他可改内容

- 捐赠链接：`releases.js` 的 `donation`，默认是 `https://afdian.com/a/waran258`。
- 首页文案、设备规格：直接改 `index.html`。
- 颜色、间距、字体：改 `styles.css` 顶部的 `:root` 变量。
- 当前最新 APK 已放在 `docs/releases/Wspod-v1.1.1-debug.apk`，本地双击 `docs/index.html` 即可预览和点击下载；不需要启动服务器。

## 界面素材

`docs/assets/devices/` 里是从工作区素材截图扣出的透明 WebP 主体，页面直接展示 App 的真实界面，不再使用 CSS 画的假设备：

- `classic-white` / `classic-black` / `mini-silver` / `mini-pink` / `mini-blue` / `mini-green` / `mini-gold` / `nano-purple` / `nano-red` / `classic-clear`：十种配色的「配色」设置页，名称与 App 内主题名一致。
- `now-playing-cover.webp`：经典白的封面播放页，用于首页主视觉和「播放页」区。
- `now-playing-lyrics.webp`：深色歌词页，带罗马音、中文翻译、底部 Dock 与深色滚轮。

这些图的手机状态栏、背景渐变、底部手势条、充电线和截图圆角外的区域都已裁掉；只保留设备本体的圆角、边框与全部界面内容。以后要替换素材，按相同文件名覆盖对应 WebP 即可；`index.html` 中也写了各自的 `width` / `height`（主体统一为 2.04 : 1）。

## 注意

- `docs/releases/` 下的 APK 已在根 `.gitignore` 用 `!docs/releases/*.apk` 放行。当前 Debug APK 约 12.3 MB，低于 GitHub 网页单文件上传限制；加密签名密钥仍然不要提交。
- 上传到 GitHub Releases 时，把 `download.url` 换成 Release 附件地址即可；最稳妥的方式是直接复制浏览器里的附件链接。
- 页面不加载任何第三方字体、脚本、统计或 CDN，GitHub Pages 可离线自足运行。
