<p align="center"><img src="docs/images/banner.svg" alt="CoComic" width="720"></p>

<p align="center">
  <a href="https://github.com/m18850428017-hash/CopyCu/releases"><img src="https://img.shields.io/badge/releases-iOS%20%2F%20Android-2F7BFF?style=flat-square" alt="Releases"></a>
  <a href="https://github.com/m18850428017-hash/CopyCu"><img src="https://img.shields.io/badge/platform-iOS%20%7C%20Android-1E64F0?style=flat-square" alt="Platform"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-0B49C9?style=flat-square" alt="License"></a>
</p>

<p align="center">English | [简体中文](README.md)</p>

> This project is intended for adults. If you are under 18, do not download, build, install or use it.

**CoComic** is an unofficial CopyManga (copy5000 / mangacopy) client for **iOS and Android**, built with Kotlin Multiplatform and Compose Multiplatform. Its UI uses the ZeroUI / Miuix design system and supports Liquid Glass, Miuix blur and HyperOS 4 materials with high-refresh-rate, smooth reading.

CoComic is not affiliated with, endorsed by or authorized by CopyManga or its operators or rights holders. The repository does not provide or store any comics; everything shown comes from third-party services that the user chooses to access.

## Download

Get the latest builds from [Releases](https://github.com/m18850428017-hash/CopyCu/releases):

| Platform | Package | Notes |
| --- | --- | --- |
| iOS | unsigned IPA in `copycu-latest` | Current version `0.4.0 (5)`; self-sign before installing |
| Android | APK in `android-latest` | Current version `0.4.0 (8)`; fixed release key for in-place updates, Android 8.0+ |

> The source has been renamed to **CoComic** with a new icon. Upcoming builds will ship with the CoComic name and icon; the 0.4.0 packages currently in Releases still use the old CopyCu branding. Package filenames and Release tags will be renamed in upcoming builds.

## Features

- **Home**: three-column recommendation grid.
- **Discover**: comics / light novels switch, category filters, ranking entry, search and settings.
- **Shelf**: comic shelf / light novel shelf, shelf management and chapter update checks.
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
- **CopyManga hosts**: built-in host pool, automatic switching, remote `domains.json` and manual host.
- **Appearance**: Liquid Glass, Miuix blur, HyperOS 4, custom backgrounds and materials.
- **Other**: 简体中文 / English / Русский, detailed log export, offline downloads and backup.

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

## Credits

- [Sakura-TWT/JMComicX](https://github.com/Sakura-TWT/JMComicX), [HapeLee/JMComicX](https://github.com/HapeLee/JMComicX): `core` protocol and image restoration
- [Nagikun0/ZeroUI](https://github.com/Nagikun0/ZeroUI): UI framework
- [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix): Miuix design system
- [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass), [Kyant0/Shapes](https://github.com/Kyant0/Shapes): liquid glass and shape libraries
- Kotlin Multiplatform, Compose Multiplatform, Ktor, Coil, OkHttp and other open-source projects

Third-party licenses are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

[GPL-3.0](LICENSE)

## Disclaimer

This project is for technical research and learning only and provides no commercial service. Users are responsible for complying with local laws, platform rules and terms of service, and for their account login, content access and caching behavior. All comics, images, text and related content remain the property of their respective owners. The repository does not provide or store any comics; all displayed data comes from third-party services accessed by the user.
