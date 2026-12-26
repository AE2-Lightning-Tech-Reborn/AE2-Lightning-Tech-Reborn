<p align="center"><a href="https://media.forgecdn.net/attachments/1655/778/title_image_a-png.png"><img src="docs/images/lightning-tech.png" width="435" alt="Lightning Tech 官方标题图"></a></p>
<h1 align="center">AE2 闪电科技</h1>
<p align="center"><strong>把雷暴存进 ME 网络，天晴了也能开工。</strong><br>为 Applied Energistics 2 添加闪电产线、无线网络和大型自动合成。</p>

<p align="center">
  <span><a href="https://modrinth.com/mod/ae2-lightning-tech"><img src="https://img.shields.io/modrinth/dt/ArHeh5Fz?style=for-the-badge&amp;logo=modrinth&amp;logoColor=white&amp;label=Modrinth&amp;color=166534" height="24" alt="在 Modrinth 下载"></a>&nbsp;<a href="https://www.curseforge.com/minecraft/mc-mods/ae2-lightning-tech"><img src="https://img.shields.io/curseforge/dt/1527395?style=for-the-badge&amp;logo=curseforge&amp;logoColor=white&amp;label=CurseForge&amp;color=b9471c" height="24" alt="在 CurseForge 下载"></a></span>
  <span><a href="https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/LICENSE"><img src="https://img.shields.io/badge/Source-LGPL--3.0-007ec6?style=for-the-badge&amp;logo=github&amp;logoColor=white" height="24" alt="源码许可证：LGPL-3.0"></a>&nbsp;<a href="https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/LICENSE_ASSETS.md"><img src="https://img.shields.io/badge/Assets-CC%20BY--NC--SA%203.0-687079?style=for-the-badge&amp;logo=creativecommons&amp;logoColor=white" height="24" alt="美术素材许可证：CC BY-NC-SA 3.0"></a></span>
</p>
<p align="center"><a href="README.md">English</a> · <strong>简体中文</strong> · <a href="docs/README_zh_CN.md">文档</a> · <a href="docs/API_zh_CN.md">附属开发 API</a></p>

本分支使用 **Minecraft 26.1.2**、**NeoForge 26.1.2.126** 和 **Java 25**，依赖 AE2 **26.1.14-beta** 与 Thunderbolt Core **2.1.0-alpha.2+26.1.2**。

> 猪咪、设备、建材、研究笔记、仪式与首登礼物已拆到独立模组 [猪咪工艺](https://github.com/AE2-Lightning-Tech-Reborn/Pigmee-Craft)，旧存档首次加载前请先阅读[迁移指南](docs/migration/pigmee-craft.zh-CN.md)。雷暴发生器、可观测黑洞、多维展开三个进度及 Applied Create 玩偶雷击彩蛋由闪电科技提供，无需安装猪咪工艺。

<h2 align="center">版本下载</h2>

<table align="center">
  <thead>
    <tr><th align="center">Minecraft</th><th align="center">加载器</th><th align="center">Modrinth 发布版本</th></tr>
  </thead>
  <tbody>
    <tr>
      <td align="center">1.21.1</td><td align="center">NeoForge</td>
      <td align="center"><a href="https://modrinth.com/mod/ae2-lightning-tech/versions?g=1.21.1"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fapi.modrinth.com%2Fv2%2Fproject%2FArHeh5Fz%2Fversion%3Fgame_versions%3D%255B%25221.21.1%2522%255D%26loaders%3D%255B%2522neoforge%2522%255D&amp;query=%24%5B0%5D.version_number&amp;label=release&amp;color=007ec6" alt="1.21.1 NeoForge：在 Modrinth 查看发布版本"></a></td>
    </tr>
    <tr>
      <td align="center">1.20.1</td><td align="center">Forge</td>
      <td align="center"><a href="https://modrinth.com/mod/ae2-lightning-tech/versions?g=1.20.1"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fapi.modrinth.com%2Fv2%2Fproject%2FArHeh5Fz%2Fversion%3Fgame_versions%3D%255B%25221.20.1%2522%255D%26loaders%3D%255B%2522forge%2522%255D&amp;query=%24%5B0%5D.version_number&amp;label=release&amp;color=007ec6" alt="1.20.1 Forge：在 Modrinth 查看发布版本"></a></td>
    </tr>
    <tr>
      <td align="center">26.1.2</td><td align="center">NeoForge</td>
      <td align="center"><a href="https://modrinth.com/mod/ae2-lightning-tech/versions?g=26.1.2"><img src="https://img.shields.io/badge/dynamic/json?url=https%3A%2F%2Fapi.modrinth.com%2Fv2%2Fproject%2FArHeh5Fz%2Fversion%3Fgame_versions%3D%255B%252226.1.2%2522%255D%26loaders%3D%255B%2522neoforge%2522%255D&amp;query=%24%5B0%5D.version_number&amp;label=release&amp;color=007ec6" alt="26.1.2 NeoForge：在 Modrinth 查看发布版本"></a></td>
    </tr>
  </tbody>
</table>

## AE2 闪电科技提供了什么

* **闪电能源体系**：将落雷转化为可存入 ME 网络的**高压闪电**与**极高压闪电**，由**闪电存储元件**分别计数并按配方取用，与驱动机器的 FE 双轨并行。
* **雷电加工产线**：从早期的露天雷击转化与**闪电收集器**，逐步推进到室内的**闪电装配室**、**闪电模拟室**、**特斯拉线圈**、**过载处理工厂**与多方块**大型过载处理工厂**。
* **过载网络扩展**：提供高频道**过载控制器**、无频道限制线缆以及支持同维度／跨维度的**无线过载控制器**，承接大型自动化互联。
* **天枢算力与装配**：以**天枢超算**提供共享合成存储与自动补货调度，以**天枢物质扭曲矩阵**将样板仓与大规模并行装配整合进同一座多方块结构。
* **末地苍穹产线与装备**：包含末地高空的**苍穹粉**采集、自然生成**苍穹星舰**内的**苍穹转换核心**精炼，以及可按部位装配功能模块的**苍穹织雷护甲**。

[附属模组开发 API](docs/API_zh_CN.md) · [移植说明](docs/port-26.1.2.md)

---

**开发团队：** MOAKIEE、CystrySU、gjmhmm8、\_leng、TedXenon、MHanHanBing。感谢 Applied Energistics 2 团队。
