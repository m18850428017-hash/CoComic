<p align="center"><img src="docs/images/banner.svg" alt="CoComic" width="720"></p>

<p align="center">
  <a href="https://github.com/m18850428017-hash/CoComic/releases"><img src="https://img.shields.io/badge/releases-iOS%20%2F%20Android-2F7BFF?style=flat-square" alt="Releases"></a>
  <a href="https://github.com/m18850428017-hash/CoComic"><img src="https://img.shields.io/badge/platform-iOS%20%7C%20Android-1E64F0?style=flat-square" alt="Platform"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-0B49C9?style=flat-square" alt="License"></a>
</p>

<p align="center">[English](README.en.md) | 简体中文</p>

> 本项目面向成年用户；未满 18 周岁请勿下载、编译、安装或使用。

**CoComic** 是一个面向 **iOS 与 Android** 的多源漫画第三方客户端，支持拷贝漫画（copy5000 / mangacopy）、JMComic 与哔咔漫画（PicACG），使用 Kotlin Multiplatform + Compose Multiplatform 构建。界面、组件、阅读器与设置基于 [Nagikun0/JMComicCu](https://github.com/Nagikun0/JMComicCu) 的基础 UI 演化，并采用 ZeroUI 的 Miuix 视觉体系，支持 **Liquid Glass / Miuix 模糊 / HyperOS 4** 等高级材质，保留高刷新率与流畅阅读体验。

CoComic 与拷贝漫画及其运营方、权利方没有隶属、合作、授权或官方认可关系。仓库不提供、不存储任何漫画内容，应用显示的数据来自用户主动访问的第三方服务。

本项目个人能力有限，只测试过 iOS 26.6.1，其他系统适用程度未知。

## 下载

请前往 [Releases](https://github.com/m18850428017-hash/CoComic/releases) 下载最新版本：

| 平台 | 安装包 | 说明 |
| --- | --- | --- |
| iOS | Releases 中的未签名 IPA | 当前版本 `1.2.0 (13)`，需要自行签名后安装（TrollStore / 证书签名工具等） |
| Android | Releases 中的 APK | 当前版本 `1.2.0 (15)`，固定签名支持覆盖更新，要求 Android 8.0+ |

> 当前版本为 **CoComic 1.2.0**（iOS `1.2.0 (13)` / Android `1.2.0 (15)`），支持拷贝漫画、JMComic、哔咔漫画、包子漫画、绅士漫画、嬉皮漫画、肉漫屋与本地漫画。

## 功能

- **多源图源**：默认图源为拷贝漫画，可在首页 / 分类顶部快速切换拷贝漫画、JMComic 与哔咔漫画，并记住上次选择；设置 → 图源管理支持默认图源、连接测试、线路与账号管理。
- **主页**：三列漫画推荐网格，快速进入作品详情。
- **分类**：漫画 / 轻小说切换，支持分类筛选与排行榜入口，搜索与设置快捷入口。
- **书架**：多源聚合书架（拷贝漫画、JMComic、哔咔漫画）+ 轻小说书架 / 本地漫画；按来源检查更新、打开详情与阅读；支持导入本地漫画（图片、文件夹、ZIP、CBZ、EPUB、PDF）与本地阅读进度。
- **我的**：账号、收藏夹、阅读历史、阅读时长、离线下载与本地设置；账号与收藏跟随当前图源，各图源登录态独立保存。
- **详情**：封面、作者、标签、简介、章节目录、收藏 / 喜欢 / 下载 / 加入书架，并显示来源角标。
- **阅读器**：
  - 上下滚动、左右翻页、横屏双页、左右方向可选
  - 图片质量 高 / 中 / 低，高质量按原图尺寸解码
  - 连续阅读开关：章末直接续接下一章，支持跨章节预加载
  - 翻页动画：原始 / 平移 / 覆盖 / 仿真
  - 预加载、自动滚动 / 自动翻页、缩放、背景、状态栏、宽页限制
  - iOS 120Hz / ProMotion 配置
- **轻小说**：分类浏览、列表与轻小说阅读器，支持本地轻小说书架。
- **线路维护**：拷贝漫画与 JMComic 各自维护线路 / 域名与图片线路，按图源隔离 Cookie、账号与缓存。
- **外观**：Liquid Glass、Miuix 模糊、HyperOS 4 多材质，自定义背景与页面材质。
- **其他**：设置 → 关于中的源仓库 / 源代码指向当前项目；简体中文 / English 界面、详细日志导出、离线下载与数据备份。

## 项目结构

```text
:platform   平台能力 expect/actual（iOS / Android）
:core       协议、网络、线路、会话与图片还原（纯 Kotlin）
:kit        ZeroUI 界面框架：主题、组件、导航、动效与玻璃材质
:app        业务页面与状态：comic 数据层、feature/* 功能页
:androidApp Android 应用壳与资源
iosApp      iOS 应用壳与资源（XcodeGen 工程定义）
```

| 模块 | 内容 |
| --- | --- |
| `:platform` | SharedPreferences、文件选择、剪贴板、编码、图片平台实现 |
| `:core` | API 路由、Token、响应解密、动态域名、Cookie 会话、图片分段还原 |
| `:kit` | ZeroUI 设计系统、导航、组件、液态玻璃 / 模糊材质 |
| `:app` | 多源图源注册与数据仓库（CopyManga / JMComic）、图片请求与原图解码、页面与状态 |
| `androidApp` | Android 入口、图标、资源与发布签名配置 |
| `iosApp` | iOS 入口、AppIcon、Info.plist 配置与构建脚本 |

## 环境与构建

- **通用**：JDK 21、Kotlin 2.4.x、Gradle 9.9.x
- **Android**：Android SDK 37（compileSdk 37.2）、minSdk 26、targetSdk 36
- **iOS**：iOS 15.0+、macOS + Xcode、XcodeGen

```bash
# Android debug
./gradlew :androidApp:assembleDebug

# Android release（需要签名配置）
./gradlew :androidApp:assembleRelease

# iOS：GitHub Actions 自动构建未签名 IPA
# 见 .github/workflows/ios.yml
```

CI：

- `.github/workflows/ios.yml`：iOS 编译检查与未签名 IPA 构建（macOS 构建需提交信息带 `[mac]`）
- `.github/workflows/android.yml`：Android 固定签名 APK 构建
- `.github/workflows/sync.yml`：通过 `_port_bundle.zip` 同步源码

更新记录见 [CHANGELOG.md](CHANGELOG.md)。

## 致谢与参考项目

CoComic 是在以下开源项目与基础 UI 上完成的，特别感谢：

- [Nagikun0/JMComicCu](https://github.com/Nagikun0/JMComicCu)：**基础 UI 来源**。CoComic 的界面框架、页面组件、阅读器与设置等基础 UI 沿用自 JMComicCu，并在其基础上适配为 CopyCu / CoComic。
- [Sakura-TWT/JMComicX](https://github.com/Sakura-TWT/JMComicX)：`core` 模块、协议与图片分段还原实现的原项目。
- [HapeLee/JMComicX](https://github.com/HapeLee/JMComicX)：JMComicX 的分支，`core` 模块取自此处。
- [137458/jmcomic-miuix](https://github.com/137458/jmcomic-miuix)：功能与交互设计的参考项目。
- [Nagikun0/ZeroUI](https://github.com/Nagikun0/ZeroUI)：界面框架。
- [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)：Miuix 设计系统。
- [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)：Liquid Glass 控件、Backdrop 与手势动画。
- [Kyant0/Shapes](https://github.com/Kyant0/Shapes)：形状库。
- [Zeyad-37/pagecurl-cmp](https://github.com/Zeyad-37/pagecurl-cmp) / [oleksandrbalan/pagecurl](https://github.com/oleksandrbalan/pagecurl)：仿真翻页卷页实现（Apache-2.0）。
- [jordond/MaterialKolor](https://github.com/jordond/MaterialKolor)：动态取色。
- [mikepenz/AboutLibraries](https://github.com/mikepenz/AboutLibraries)：开源许可证展示。
- Jetpack Compose、Compose Multiplatform、AndroidX、Kotlin Multiplatform、Skiko。
- OkHttp、Ktor、Coil、kotlinx.serialization、kotlinx.coroutines。

第三方代码与依赖的许可证见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 许可证

[GPL-3.0](LICENSE)

## 免责声明

本项目仅用于技术研究与学习交流，不提供商业化服务。用户应自行确认所在地法律法规、平台规则和账号服务条款，并对账号登录、内容访问与缓存行为承担责任。漫画、图片、文本及相关内容的版权归原作者与权利方所有。仓库不提供、不存储任何漫画内容，应用显示的数据来自用户主动访问的第三方服务。
