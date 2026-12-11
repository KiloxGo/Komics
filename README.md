# Komics

Komics 是一个原生 Android 漫画阅读器原型，采用 Kotlin 和 Jetpack Compose。首版有推荐、分类、书库和搜索，带作品详情、三页试读、收藏和本机阅读进度。演示书目和封面随应用打包。

## 漫画来源

在「搜索 → 漫画柜」输入作品名，搜索结果和章节列表由 Compose 显示。当前开发快照在应用内嵌入漫画柜章节网页，原生图片解码和翻页仍待实现。试读书目随应用打包。

在推荐页右上角或「我的 → 漫画来源」管理预设、自定义网址和启用开关。哔咔漫画、禁漫天堂、nhentai 和 E-Hentai 提供各自的网页入口。标记为 18+ 的预设初始关闭。

## 本地构建

使用 JDK 17–21、Android SDK Platform 36 和 Build Tools 36.1.0。设置 `ANDROID_HOME` 或在项目根目录创建 `local.properties` 配置 SDK 路径。

- macOS 或 Linux 使用 `./gradlew :app:assembleDebug :app:lintDebug`
- Windows 使用 `gradlew.bat :app:assembleDebug :app:lintDebug`
- 调试 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`
- 最低系统版本为 Android 11

## 柔光与资源

顶部工具栏、底部导航和阅读控制使用 MiGlassKit 的 `MiGlassMaterial.Soft`，原生能力不可用时使用应用背景色。可在「我的」页面切换柔光玻璃。MiGlassKit 的 MIT 许可证随项目附带，源码版本为 `91474f249fa445c17f40a36e4e24a5d0997d2d3f`。[MiGlassKit](https://github.com/KiloxGo/MiGlassKit)

试读封面及生成提示词见 `ART-DIRECTION.md`。
