# Komics

原生 Android 漫画阅读器，使用 Kotlin 和 Jetpack Compose 编写。

## 功能

- 推荐、分类、书库、搜索四个主页面，支持以图搜图
- 作品详情卡片、收藏和浏览记录；登录账户后收藏可与网站同步
- 阅读器支持翻页（纸张卷曲动画）和垂直滚动两种模式、从左到右或从右到左、缩略图跳页和图片大小调整
- 关键词屏蔽、图片画质和线路选择等按来源的设置
- 柔光玻璃界面，支持 120 Hz 高刷新率

## 安装

在 [Releases](https://github.com/KiloxGo/Komics/releases) 下载最新的 APK。需要 Android 11 或更高版本。

## 构建

需要 JDK 17–21、Android SDK Platform 36 和 Build Tools 36.1.0。在 `local.properties` 中设置 `sdk.dir`，或设置 `ANDROID_HOME`。

```sh
./gradlew :app:assembleDebug     # 调试版
./gradlew :app:assembleRelease   # 发布版
```

Windows 下使用 `gradlew.bat`。

## 致谢

柔光玻璃效果来自 [MiGlassKit](https://github.com/KiloxGo/MiGlassKit)（MIT 许可证），源码随项目附带在 `third_party/`。
