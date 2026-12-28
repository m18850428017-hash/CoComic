---
layout: page
title: 下载
description: 下载 CoComic
navbar: false
footer: false
---

<script setup>
import rel from './.vitepress/release.json'
</script>

<style>
.VPLocalNav { display: none !important; }
</style>

<a class="dl-home" href="/">
  <img src="/logo.svg" alt="" />
  <span>CoComic</span>
</a>

<div class="dl-wrap">
  <header class="dl-head">
    <img class="dl-logo" src="/logo.svg" alt="CoComic" />
    <h1 class="dl-title">下载 CoComic</h1>
    <p class="dl-sub">{{ rel.version }}</p>
  </header>
  <DownloadCard />
  <p class="dl-foot"><a href="https://github.com/m18850428017-hash/CoComic">源代码</a><span class="dl-dot">·</span><a href="/download">全部文件</a></p>
</div>
