<div align="center">

<img src="docs/logo.svg" width="96" alt="Komics" />

# Komics

**一个简洁、流畅的原生 Android 漫画阅读器**

[![Release](https://img.shields.io/github/v/release/KiloxGo/Komics?style=flat-square&color=8AB4F8)](https://github.com/KiloxGo/Komics/releases)
![Android](https://img.shields.io/badge/Android-11%2B-34A853?style=flat-square&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-1.9-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)

[**下载最新版本 →**](https://github.com/KiloxGo/Komics/releases/latest)

</div>

---

## ✨ 功能

**发现与管理**

- **四个主页面**：推荐、分类、书库和搜索，切换即时、滑动流畅
- **以图搜图**：选一张图片，找到它出自哪部作品
- **收藏同步**：登录账户后，收藏会同步到网站，书库里也能直接查看
- **详情卡片**：左右滑动浏览作品，一键收藏或继续阅读

**阅读**

- **纸张翻页**：页面像纸一样卷起翻过
- **垂直滚动**：长条漫画一路向下读，右侧缩略图随时跳页
- **阅读方向**：支持从左到右和从右到左
- **随心调整**：图片大小、点按翻页方向和章节切换都在手边

## 📦 安装

前往 [Releases](https://github.com/KiloxGo/Komics/releases) 下载最新的 APK，直接安装即可。

> 需要 Android 11 或更高版本。

## 🛠️ 构建

**环境要求**

| 工具 | 版本 |
| --- | --- |
| JDK | 17–21 |
| Android SDK Platform | 36 |
| Build Tools | 36.1.0 |

在 `local.properties` 中设置 `sdk.dir`，或设置环境变量 `ANDROID_HOME`，然后：

```sh
./gradlew :app:assembleDebug     # 调试版
./gradlew :app:assembleRelease   # 发布版
```

Windows 下使用 `gradlew.bat`。生成的 APK 位于 `app/build/outputs/apk/`。

## 🙏 致谢

- [MiGlassKit](https://github.com/KiloxGo/MiGlassKit)：柔光玻璃效果（MIT 许可证），源码随项目附带在 `third_party/`
- [OkHttp](https://square.github.io/okhttp/)、[jsoup](https://jsoup.org/)、[Jetpack Compose](https://developer.android.com/compose)
