# 第三方声明

CoComic 以 GPL-3.0 发布，其中包含以下第三方代码与依赖，它们继续遵循各自的许可证。

## 源代码

| 目录 / 文件 | 来源 | 许可证 |
| --- | --- | --- |
| `core/` | [Sakura-TWT/JMComicX](https://github.com/Sakura-TWT/JMComicX) 的 `core` 模块（取自其分支 [HapeLee/JMComicX](https://github.com/HapeLee/JMComicX)），保留原包名 `io.kazusa.jmcomic.core` | GPL-3.0 |
| `app/.../comic/ComicImages.kt` 中的分段图片还原解码器 | 根据 JMComicX 阅读器的实现改写 | GPL-3.0 |
| `kit/`、`app/` 的界面框架 | [Nagikun0/ZeroUI](https://github.com/Nagikun0/ZeroUI) | Apache-2.0 |
| `kit/` 与 `app/` 中带 `compose-miuix-ui contributors` 版权头的文件 | Miuix | Apache-2.0 |
| `kit/src/commonMain/kotlin/com/zeroui/kit/glass` 中的液态玻璃控件与手势动画 | AndroidLiquidGlass 示例（[Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)） | Apache-2.0 |
| `kit/`、`app/` 的基础 UI（界面、组件、阅读器、设置等） | [Nagikun0/JMComicCu](https://github.com/Nagikun0/JMComicCu) 的基础 UI，在此基础上适配为 CopyCu / CoComic | GPL-3.0 |
| 界面 / 阅读器 / 设置 / 代理基础 | 由 ComicCu（CopyCu 前身）的 GPL-3.0 代码基础独立演化 | GPL-3.0 |
| `app/src/*Main/kotlin/com/zeyadgasser/pagecurl/` | [Zeyad-37/pagecurl-cmp](https://github.com/Zeyad-37/pagecurl-cmp)（fork 自 [oleksandrbalan/pagecurl](https://github.com/oleksandrbalan/pagecurl)）的 Compose Multiplatform 卷页翻页实现 | Apache-2.0 |

上述 Apache-2.0 代码调整了包名、内部依赖和参数。

## 依赖

| 项目 | 许可证 | 地址 |
| --- | --- | --- |
| Kotlin、Kotlin Multiplatform | Apache-2.0 | https://github.com/JetBrains/kotlin |
| Compose Multiplatform、Compose | Apache-2.0 | https://github.com/JetBrains/compose-multiplatform |
| AndroidX | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| Miuix | Apache-2.0 | https://github.com/compose-miuix-ui/miuix |
| Backdrop | Apache-2.0 | https://github.com/Kyant0/AndroidLiquidGlass |
| Shapes | Apache-2.0 | https://github.com/Kyant0/Shapes |
| MaterialKolor | MIT | https://github.com/jordond/MaterialKolor |
| AboutLibraries | Apache-2.0 | https://github.com/mikepenz/AboutLibraries |
| OkHttp | Apache-2.0 | https://github.com/square/okhttp |
| Ktor | Apache-2.0 | https://github.com/ktorio/ktor |
| Coil | Apache-2.0 | https://github.com/coil-kt/coil |
| kotlinx.serialization、kotlinx.coroutines | Apache-2.0 | https://github.com/Kotlin |

## 参考与致谢项目

以下项目在开发过程中提供了功能、交互或实现参考，或作为基础 UI / 框架被使用：

| 项目 | 用途 | 许可证 |
| --- | --- | --- |
| [Nagikun0/JMComicCu](https://github.com/Nagikun0/JMComicCu) | CoComic 基础 UI 来源（界面、组件、阅读器、设置等） | GPL-3.0 |
| [Sakura-TWT/JMComicX](https://github.com/Sakura-TWT/JMComicX) | `core` 协议与图片还原原项目 | GPL-3.0 |
| [HapeLee/JMComicX](https://github.com/HapeLee/JMComicX) | `core` 模块来源分支 | GPL-3.0 |
| [137458/jmcomic-miuix](https://github.com/137458/jmcomic-miuix) | 功能与交互设计参考 | 参考项目 |
| [Nagikun0/ZeroUI](https://github.com/Nagikun0/ZeroUI) | 界面框架 | Apache-2.0 |
| [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix) | Miuix 设计系统 | Apache-2.0 |
| [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) | Liquid Glass / Backdrop 控件与手势动画 | Apache-2.0 |
| [Kyant0/Shapes](https://github.com/Kyant0/Shapes) | 形状库 | Apache-2.0 |
| [jordond/MaterialKolor](https://github.com/jordond/MaterialKolor) | 动态取色 | MIT |
| [mikepenz/AboutLibraries](https://github.com/mikepenz/AboutLibraries) | 开源许可展示 | Apache-2.0 |
| Jetpack Compose、Compose Multiplatform、AndroidX、Kotlin Multiplatform、Skiko | 跨平台 UI 与基础运行时 | Apache-2.0 |
| OkHttp、Ktor、Coil、kotlinx.serialization、kotlinx.coroutines | 网络、图片加载与异步/序列化 | Apache-2.0 |

许可证全文：

- GPL-3.0：见仓库根目录 [LICENSE](LICENSE)
- Apache-2.0：https://www.apache.org/licenses/LICENSE-2.0
