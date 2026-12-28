# 更新日志

CoComic 由 CopyCu 更名而来。基础 UI 沿用 [Nagikun0/JMComicCu](https://github.com/Nagikun0/JMComicCu)（界面、组件、阅读器与设置等），在其基础上适配为 CopyCu / CoComic；核心协议与图片还原来自 JMComicX，界面框架来自 ZeroUI；早期 JMComicCu 记录保留在 git 历史中。

## v0.4.0（2026-12-28）

iOS `0.4.0 (5)` / Android `0.4.0 (8)`

### 新增

- 阅读设置新增「连续阅读」开关：章末自动衔接下一章
- 阅读设置新增「翻页动画」：原始、平移、覆盖、仿真
- 详细日志导出：包含网络请求、响应、错误、书架检查与阅读解码尺寸

### 修复

- 修复书架顶部「漫画 / 轻小说」切换字符串错位，之前错误显示为日志文案
- 详情页去掉顶部 JM 编号标题
- 详情页作品信息去掉「禁漫号 / JM 号」
- 详情页移除整个评论区块
- iOS 使用全分辨率原图解码器，绕过 Coil 二次缩放；高质量模式按原图尺寸解码
- Android 修复自定义字符串资源导致的崩溃问题
- 书架检查更新改为单次详情请求、串行限速，降低触发风控概率
- 风险提示区分业务错误与真正风控

### 优化

- iOS 恢复 Liquid Glass 玻璃视觉效果：半透明玻璃、渐变高光、描边与阴影
- 移除 iOS 实时背景层反复采样，避免设置页、我的页、阅读设置页点击与滑动闪烁
- iOS 保留 120Hz / ProMotion 配置
- 保留 Miuix 模糊、Liquid Glass、HyperOS 4 等材质选项
- 翻页动画使用 graphicsLayer 低开销实现

## v0.3.0

- 独立 CopyCu 应用基础版本：拷贝漫画（copy5000 / mangacopy）数据源
- 主页 / 分类 / 书架 / 我的四底栏
- 分类页支持漫画 / 轻小说切换与排行榜入口
- 漫画阅读、轻小说阅读、书架、离线下载、账号与设置
- CopyManga 线路池、自动切换、远程 `domains.json` 与手动线路
- 分类筛选、搜索、详情页、章节下载与阅读历史

## v0.2.0

- 基于 JMComicCu 基础 UI（界面与阅读器）和 ComicCu 代码基础重构 CopyCu
- 保留 Miuix 模糊、Liquid Glass、HyperOS 4 材质
- 阅读器设置、代理与图片链路适配 CopyManga
- iOS 未签名 IPA 与 Android APK 自动构建
