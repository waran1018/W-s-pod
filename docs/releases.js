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
  latest: "v1.1.13",
  donation: "https://afdian.com/a/waran258",
  releases: [
    {
      version: "v1.1.13",
      code: 159,
      date: "2026-12-29",
      title: "更新日志",
      summary: "网易云登录 息屏播放 轮盘手感 随机播放 背景毛玻璃与贴纸",
      changes: [
        "修复了部分情况下在网易云音乐登录账号异常的问题。",
        "修复了息屏无法正常播放的问题。",
        "轮盘动效与触感反馈更新，现在可以在设置里面更改音效；后续将支持自定义音效（这段时间太忙了没加上🙏🏼🙏🏼🙏🏼）。",
        "添加歌单内随机播放。",
        "增加了背景毛玻璃效果。",
        "修复了贴纸自动裁剪的问题和错误阴影的问题。",
        "“MENU”快捷跳转已调整至 1.5 秒。"
      ],
      download: {
        label: "Android 版 · Debug APK",
        file: "Wspod-v1.1.13-debug.apk",
        size: "12.3 MB",
        url: "./releases/Wspod-v1.1.13-debug.apk",
        sha256: "066372339C7DB8E379B3AFEC8D614F54B8BD671F96AF644C6C172D56CC76B4C2"
      }
    },
    {
      version: "v1.1.1",
      code: 148,
      date: "2026-12-27",
      title: "更新日志",
      summary: "歌词与小功能更新",
      changes: [
        "优化了部分动画 更加丝滑",
        "增加了性能设置 同时做了性能优化 帧率更高 耗电更少 自动省流",
        "修复了部分设备与账号无法正常播放酷狗vip歌曲的问题",
        "修复了部分账号无法正确识别酷狗和qq歌单的问题",
        "增加了歌词的翻译与罗马音文本及其对应动画",
        "优化了歌词页操作使用逻辑以及判定逻辑",
        "设置页-关于-打赏中添加打赏支持 不影响任何功能使用",
        "现在在任意界面长按“menu”键3.5s可快速跳转设置菜单 后续若体验不好将缩减至2.5s"
      ],
    },
    {
      version: "v1.0.1",
      code: 147,
      date: "2026-12-24",
      title: "功能确定",
      summary: "--",
      changes: [
        "一个轻量化，个性化的在线仿ipod播放器",
        "支持网易云音乐，QQ音乐。酷狗音乐和本地音乐的识别和播放 登录账号后自动读取歌单与VIP状态",
        "高度可自定义 可贴纸 可换背景 可换色：面板 滚轮 选中条和背景整台一起变色 经典白与黑、iPod mini 五色、nano 紫与红，以及初代透明",
        "歌词支持逐字跳动 罗马音与翻译 毛玻璃背景"
      ]
    }
  ]
};
