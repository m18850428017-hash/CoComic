# 下载

<script setup>
import rel from './.vitepress/release.json'
const GH = 'https://github.com/m18850428017-hash/CoComic/releases'
</script>

::: tip 下载渠道
最新安装包统一发布在 GitHub Releases：iOS 为未签名 IPA（需要自行签名），Android 为 APK（固定签名，可直接覆盖更新）。当前版本 **{{ rel.version }}**。
:::

<DownloadCard inline />

## 安装包

<table class="dl-table">
  <thead>
    <tr><th>平台</th><th>适用</th><th>说明</th><th>下载</th></tr>
  </thead>
  <tbody>
    <tr>
      <td><strong>iOS</strong></td>
      <td>iOS 15.0+</td>
      <td>未签名 IPA，需要自签（TrollStore / 证书签名工具等）</td>
      <td><a :href="GH">GitHub Releases</a></td>
    </tr>
    <tr>
      <td><strong>Android</strong></td>
      <td>Android 8.0+</td>
      <td>APK，固定签名支持覆盖更新</td>
      <td><a :href="GH">GitHub Releases</a></td>
    </tr>
  </tbody>
</table>

## 环境要求

- iOS 15.0 及以上，未签名 IPA 需要自行签名安装
- Android 8.0（API 26）及以上
- 安装时需要允许浏览器或文件管理器安装未知来源应用

## 声明

本项目面向成年用户；未满 18 周岁请勿下载、安装或使用。CoComic 是拷贝漫画第三方客户端，与拷贝漫画及其运营方、权利方没有隶属、合作、授权或官方认可关系，仓库与本站不提供、不存储漫画内容。
