/*
 * W's pod 下载页数据 —— 以后发新版只改这个文件。
 *
 * 1. 把新 APK 上传到 docs/releases/（或上传到 GitHub Releases，并把 download.url 写成完整地址）。
 * 2. 在 releases 数组最上面新增一个版本对象；下载按钮、版本号、更新日志标签页会自动生成。
 * 3. 把 latest 改成新版本号。
 * 4. repo 改成你的 GitHub 仓库（owner/repo），页头的 GitHub 链接使用它。
 *
 * download 可以省略（历史版本只展示日志）；有 download 时页面会显示下载按钮。
 * sha256 可留空。changes 每一项是一条更新内容，会按顺序显示。
 */
window.WSPOD_SITE = {
  name: "W's pod",
  repo: "waran1018/W-s-pod",
  latest: "v1.1.1",
  donation: "https://afdian.com/a/waran258",
  releases: [
    {
      version: "v1.1.1",
      code: 148,
      date: "2026-12-27",
      title: "关于页 · 打赏渠道",
      summary: "设置里的“关于”页现在可以直接看到作者的赞赏码和爱发电主页。",
      changes: [
        "设置 → 关于新增“打赏渠道”，位置放在版本号下面。",
        "内嵌微信赞赏码与爱发电赞赏码，点击图片可放大，方便扫码。",
        "新增可点击链接 https://afdian.com/a/waran258，直接打开爱发电主页。",
        "版本号更新为 v1.1.1（148）。"
      ],
      download: {
        label: "Android 版 · Debug APK",
        file: "Wspod-v1.1.1-debug.apk",
        size: "12.3 MB",
        url: "./releases/Wspod-v1.1.1-debug.apk",
        sha256: "1FFDD38CF1FD49E9464F9CD13453920E89DDEA214EF8362FC1DE70B9CA5CFFEB"
      }
    },
    {
      version: "v1.0.1",
      code: 147,
      date: "2026-12-24",
      title: "功能确定",
      summary: "没有逐字时间戳的歌不再假装逐字；快歌更跟手，Dock 不再跟着页面跳。",
      changes: [
        "一个轻量化，个性化的在线仿ipod播放器",
        "支持网易云音乐，QQ音乐。酷狗音乐和本地音乐的识别和播放 登录账号后自动读取歌单与VIP状态",
        "高度可自定义 可贴纸 可换背景 可换色：面板 滚轮 选中条和背景整台一起变色 经典白与黑、iPod mini 五色、nano 紫与红，以及初代透明",
        "歌词支持逐字跳动 罗马音与翻译 毛玻璃背景"
      ]
    },
  ]
};
