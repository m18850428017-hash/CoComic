---
layout: page
title: Download
description: Download CoComic
navbar: false
footer: false
---

<script setup>
import rel from '../.vitepress/release.json'
</script>

<style>
.VPLocalNav { display: none !important; }
</style>

<a class="dl-home" href="/en/">
  <img src="/logo.svg" alt="" />
  <span>CoComic</span>
</a>

<div class="dl-wrap">
  <header class="dl-head">
    <img class="dl-logo" src="/logo.svg" alt="CoComic" />
    <h1 class="dl-title">Download CoComic</h1>
    <p class="dl-sub">{{ rel.version }}</p>
  </header>
  <DownloadCard />
  <p class="dl-foot"><a href="https://github.com/m18850428017-hash/CoComic">Source code</a><span class="dl-dot">·</span><a href="/en/download">All files</a></p>
</div>
