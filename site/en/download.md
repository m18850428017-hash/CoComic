# Download

<script setup>
import rel from '../.vitepress/release.json'
const GH = 'https://github.com/m18850428017-hash/CoComic/releases'
</script>

::: tip Download channel
All latest packages are published on GitHub Releases: an unsigned IPA for iOS (self-sign required) and an APK for Android (fixed release key, supports in-place updates). Current version **{{ rel.version }}**.
:::

<DownloadCard inline />

## Packages

<table class="dl-table">
  <thead>
    <tr><th>Platform</th><th>Requires</th><th>Notes</th><th>Download</th></tr>
  </thead>
  <tbody>
    <tr>
      <td><strong>iOS</strong></td>
      <td>iOS 15.0+</td>
      <td>Unsigned IPA; self-sign before installing</td>
      <td><a :href="GH">GitHub Releases</a></td>
    </tr>
    <tr>
      <td><strong>Android</strong></td>
      <td>Android 8.0+</td>
      <td>APK with a fixed release key for in-place updates</td>
      <td><a :href="GH">GitHub Releases</a></td>
    </tr>
  </tbody>
</table>

## Requirements

- iOS 15.0 or later; the unsigned IPA must be signed before installation
- Android 8.0 (API 26) or later
- Allow your browser or file manager to install unknown apps

## Notice

For adults only; do not download, install or use if you are under 18. CoComic is an unofficial CopyManga client and is not affiliated with, partnered with, authorized or endorsed by CopyManga or its operators and rights holders. Neither the repository nor this site provides or stores comic content.
