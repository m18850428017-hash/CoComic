<p align="center"><img src="docs/images/banner.svg" alt="CoComic" width="720"></p>

<p align="center">
  <a href="https://github.com/m18850428017-hash/CoComic/releases"><img src="https://img.shields.io/badge/releases-iOS%20%2F%20Android-2F7BFF?style=flat-square" alt="Releases"></a>
  <a href="https://github.com/m18850428017-hash/CoComic"><img src="https://img.shields.io/badge/platform-iOS%20%7C%20Android-1E64F0?style=flat-square" alt="Platform"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-0B49C9?style=flat-square" alt="License"></a>
</p>

<p align="center">English | [简体中文](README.md)</p>

> This project is intended for adults. If you are under 18, do not download, build, install or use it.

**CoComic** is an unofficial multi-source comic client for **iOS and Android**, supporting CopyManga (copy5000 / mangacopy), JMComic and PicACG, built with Kotlin Multiplatform and Compose Multiplatform. Its interface, components, reader and settings are based on the base UI of [Nagikun0/JMComicCu](https://github.com/Nagikun0/JMComicCu) and use the ZeroUI / Miuix design system, supporting Liquid Glass, Miuix blur and HyperOS 4 materials with high-refresh-rate, smooth reading.

CoComic is not affiliated with, endorsed by or authorized by CopyManga or its operators or rights holders. The repository does not provide or store any comics; everything shown comes from third-party services that the user chooses to access.

This project is maintained by an individual with limited capacity. It has only been tested on iOS 26.6.1, and compatibility with other systems is unknown.

## Download

Get the latest builds from [Releases](https://github.com/m18850428017-hash/CoComic/releases):

| Platform | Package | Notes |
| --- | --- | --- |
| iOS | unsigned IPA in Releases | Current version `1.2.0 (13)`; self-sign before installing |
| Android | APK in Releases | Current version `1.2.0 (15)`; fixed release key for in-place updates, Android 8.0+ |

> Current version is **CoComic 1.2.0** (iOS `1.2.0 (13)` / Android `1.2.0 (15)`), supporting CopyManga, JMComic, PicACG, Baozimh, Wnacg, Hipmh, Rouman and local comics.

## Features

- **Sources**: CopyManga, JMComic, PicACG (login required), Baozimh, Wnacg, Hipmh, Rouman, plus local comics; per-source isolation.
- **Search**: current-source search and aggregate search across all built-in network sources (Simplified/Traditional titles matched as the same), with source badges.
- **Related comic**: link the same title in another source from the detail page; jump to the linked source, optionally replace the shelf entry and sync reading progress, fallback when the current source fails.
- **Home**: three-column recommendation grid.
- **Discover**: comics / light novels switch, category filters, ranking entry, search and settings.
- **Shelf**: comic shelf / light novel shelf / local comics; import local comics (images, folders, ZIP, CBZ, EPUB, PDF), manage them with long-press delete and read locally with saved progress.
- **Mine**: account, favorites, reading history, reading time, downloads and local settings.
- **Detail**: cover, authors, tags, description, chapters, favorite / like / download / shelf actions.
- **Reader**:
  - vertical scroll, horizontal paging, landscape spreads and LTR/RTL modes
  - image quality High / Medium / Low; High decodes at original resolution
  - continuous reading: continue into the next chapter without a page reset, with cross-chapter preloading
  - page turn animations: Original / Slide / Cover / Simulation
  - preloading, auto scroll / turn, zoom, background, status bar and wide-page limit
  - 120Hz / ProMotion configuration on iOS
- **Light novels**: browse, read and keep a local novel shelf.
- **Source isolation**: CopyManga and JMComic keep independent hosts / domains, lines, cookies, accounts, caches and favorites.
- **Appearance**: Liquid Glass, Miuix blur, HyperOS 4, custom backgrounds and materials.
- **Other**: 简体中文 / English, detailed log export, offline downloads and backup.

## Project layout

```text
:platform   platform capabilities (iOS / Android)
:core       protocol, networking, hosts, session and image restoration
:kit        ZeroUI design system, components, navigation, motion and glass effects
:app        business screens and state: comic layer, feature/*
:androidApp Android application shell and resources
iosApp      iOS application shell and resources (XcodeGen project definition)
```

## Build

- **Common**: JDK 21, Kotlin 2.4.x, Gradle 9.9.x
- **Android**: Android SDK 37 (compileSdk 37.2), minSdk 26, targetSdk 36
- **iOS**: iOS 15.0+, macOS + Xcode, XcodeGen

```bash
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:assembleRelease
# iOS unsigned IPA: see .github/workflows/ios.yml
```

CI workflows: `.github/workflows/ios.yml` (iOS compile check + unsigned IPA on macOS when the commit message contains `[mac]`), `.github/workflows/android.yml` (Android release APK), `.github/workflows/sync.yml` (bundle sync).

See [CHANGELOG.md](CHANGELOG.md) for release history.

## Credits and references

CoComic builds on the following open-source projects and base UI work. Special thanks to:

- [Nagikun0/JMComicCu](https://github.com/Nagikun0/JMComicCu): **source of the base UI**. CoComic's interface framework, page components, reader and settings are based on JMComicCu's UI and adapted into CopyCu / CoComic.
- [Sakura-TWT/JMComicX](https://github.com/Sakura-TWT/JMComicX): original project for the `core` module, protocol and segmented image restoration.
- [HapeLee/JMComicX](https://github.com/HapeLee/JMComicX): JMComicX fork from which the `core` module is taken.
- [137458/jmcomic-miuix](https://github.com/137458/jmcomic-miuix): reference for features and interactions.
- [Nagikun0/ZeroUI](https://github.com/Nagikun0/ZeroUI): UI framework.
- [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix): Miuix design system.
- [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass): liquid glass controls, Backdrop and gesture animations.
- [Kyant0/Shapes](https://github.com/Kyant0/Shapes): shape library.
- [Zeyad-37/pagecurl-cmp](https://github.com/Zeyad-37/pagecurl-cmp) / [oleksandrbalan/pagecurl](https://github.com/oleksandrbalan/pagecurl): page-curl simulation (Apache-2.0).
- [jordond/MaterialKolor](https://github.com/jordond/MaterialKolor): dynamic color.
- [mikepenz/AboutLibraries](https://github.com/mikepenz/AboutLibraries): open-source license UI.
- Jetpack Compose, Compose Multiplatform, AndroidX, Kotlin Multiplatform, Skiko.
- OkHttp, Ktor, Coil, kotlinx.serialization, kotlinx.coroutines.

Third-party licenses are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

[GPL-3.0](LICENSE)

## Disclaimer

This project is for technical research and learning only and provides no commercial service. Users are responsible for complying with local laws, platform rules and terms of service, and for their account login, content access and caching behavior. All comics, images, text and related content remain the property of their respective owners. The repository does not provide or store any comics; all displayed data comes from third-party services accessed by the user.
