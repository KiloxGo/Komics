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

<table>
  <tr>
    <td width="50%" valign="top">
      <h4>📚 发现与管理</h4>
      推荐、分类、书库、搜索四个主页面<br/>
      支持以图搜图<br/>
      作品详情卡片、收藏和浏览记录<br/>
      登录账户后收藏可与网站同步
    </td>
    <td width="50%" valign="top">
      <h4>📖 阅读</h4>
      翻页模式，带纸张卷曲动画<br/>
      垂直滚动模式<br/>
      从左到右或从右到左<br/>
      缩略图跳页和图片大小调整
    </td>
  </tr>
</table>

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
