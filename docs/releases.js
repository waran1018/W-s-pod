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
  repo: "waran258/IpodPlayer",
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
      version: "v1.0.6",
      code: 147,
      date: "2026-12-27",
      title: "歌词回退 · 快歌同步 · Dock 固定",
      summary: "没有逐字时间戳的歌不再假装逐字；快歌更跟手，Dock 不再跟着页面跳。",
      changes: [
        "没有真实逐字时间戳的歌词（如网易云《Not Like Us》）自动按整行高亮，不做字数平均切分。",
        "逐字歌词的位置更新跟随显示帧；逐行模式恢复 16ms 刷新；快歌滚动锚点改用更快的过渡。",
        "Dock 固定在独立的 42dp 槽位，并隔离页面切换引起的重组。"
      ]
    },
    {
      version: "v1.0.5",
      code: 146,
      date: "2026-12-27",
      title: "酷狗 VIP 整曲播放",
      summary: "修复 VIP 歌曲只能试听 1 分钟的问题，标准、高品、无损都走可解码的整曲地址。",
      changes: [
        "酷狗登录会保存 vip_token、vip_type、t1，旧登录态可用现有 token 自动续期。",
        "VIP 取链改用同一概念版渠道的 Android 签名接口，拒绝 60 秒试听片段和加密容器。",
        "修正酷狗 cookie 设备标识被覆盖的问题。"
      ]
    },
    {
      version: "v1.0.3",
      code: 144,
      date: "2026-12-26",
      title: "性能 · 省流 · 省电",
      summary: "移动数据自动省流，后台自动收起重效果，换上静态预模糊和低性能模式。",
      changes: [
        "新增“设置 → 移动数据”：自动省流默认开启，可修改移动数据下的目标音质。",
        "封面增加磁盘缓存、内存降采样与并发去重；歌词增加内存缓存，减少重复流量。",
        "全屏实时模糊改为每首歌只算一次的静态预模糊，底部进度条独立重组。",
        "应用退到后台后暂停进度轮询、模糊、倒影和装饰动画，播放服务保持运行。",
        "新增“设置 → 性能”：低性能模式、帧率上限、后台省电；歌词页切歌保持在歌词页。"
      ]
    },
    {
      version: "v1.0.2",
      code: 143,
      date: "2026-12-26",
      title: "歌词翻译 · 罗马音 · 长按 MENU",
      summary: "三平台歌词增加翻译和罗马音，小字跟随歌词显示；同时修复指示线。",
      changes: [
        "新增“设置 → 播放页 → 歌词翻译”：翻译、罗马音开关，字号默认 11sp 可在 8–20sp 调整。",
        "QQ、网易云、酷狗歌词支持翻译与罗马音；歌词拉取、拖动浏览时有收回/放出动画。",
        "歌词选择指示线对齐真实锚点；任意页面长按轮盘 MENU 3.5 秒进入设置。"
      ]
    }
  ]
};
