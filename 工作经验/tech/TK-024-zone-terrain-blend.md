# TK-024 同一世界只在区内换一套地形（密度函数混合）

- 状态：现行做法（卡第 9 段）离线 + 容器真游戏已验：种子定 590 km² 12 边形，边界压大陆度成深海带，在海里切换放大化样条，区内抬成超级大陆；DH/整合包待验｜首次：2026-11-23
- 关键词：zone_blend in_zone 地形路由 noise_router 密度函数 DensityFunction mapAll visitNoise 放大化 amplified 过渡带 浮壳 断崖 C2ME 数据包 AddPackFindersEvent level.dat DataPacks
- 牵涉模块：`worldgen/zone/*`、`src/main/resources/radaraddon_packs/zone_terrain`、`META-INF/accesstransformer.cfg`（新）、`build.gradle` 一行
- 任务卡：[TERR-0](../../docs/ai/tasks/2026-11-23-terr0-zone-terrain-sample.md)；工具：`tools/ai/terr0/`

## 不变量
- t=0 只算外侧并原样返回；`outer` 与 `inner` 相同时 `mapAll` 直接退化为 `outer`。区外与原版逐位相同（离线 238 万列、真游戏 1.6 万列 0 差异）。
- 自写 `DensityFunction.Visitor` 必须转发 `visitNoise`；否则 RandomState 不给噪声接线，整片地形变成 0（症状：无区文件时也与原版 99.8% 不同）。
- 噪声区块会为路由里**每个**缓存/插值标记整区块预填，不管上层用不用：混合函数要在标记下面加门控（远离区的一侧返回 0），否则每块地都付两套地形的钱。门控余量 ≥ 插值单元（4）+ 四分之一分辨率缓存，取 16。
- 区的位置只从静态 `volatile` 不可变对象读，开服前（`ServerAboutToStartEvent`）读入；不在构造时抓。
- `SurfaceRules$Context` / `$Condition` / `blockX`、`blockZ` 是包私有：要 AT（ForgeGradle 需 `accessTransformer = file(...)`，运行时 FML 自动读 jar 内 `META-INF/accesstransformer.cfg`）。
- 内置可选包用 `PackSource.FEATURE`：建世界界面可勾、默认不启用；存档里记在 `DataPacks.Disabled`。

## 数字（种子 12345，三角形直角边 600、带 128）
- 群系：区外=原版、区内=放大化，0 差异；没有"山顶海洋群系"。
- 耗时（噪声段，真游戏）：区外 x1.09、带 x1.45、区内 x1.22；整块生成 x0.90 / x1.43 / x1.46。开 C2ME：噪声段 x1.13 / x2.19 / x1.46，整块 x1.15 / x1.57 / x1.54；无报错、无退回警告。
- 过渡带（山地）：逐对"混合多出的台阶 >8"——整条路由混合 3625 对（1.1%），最大 145；只混三条样条（offset/factor/jaggedness）带 128：1861 对、最大 79；带 256：1125 对、最大 53，陡坡（>8）占比 0.585%（原版 0.45%、放大化 2.8%），耗时 x0.96–1.08。

- 不要两套已算好的密度/高度直接插值（浮壳）：只包大陆度这一个输入，边界压成深海（-0.7，别低于 -1.05 进蘑菇岛），样条在深海中段切换。带内海平面以上 0%、陡坡占比低于区内。
- 替换某个函数要按**值**匹配：样条坐标通过裸 Holder 引用 `overworld/continents`，不是 HolderHolder；只换 HolderHolder 时群系变了地形没变（离线台踩过）。数据包按 id 覆盖则没有这个问题。
- 区位置必须开服前可知：出生点那时未定，按种子算并写进存档钉死，最近边离原点 5 km。

## 无效试法
- 把带宽从 128 加到 256 救整条路由混合：>8 的对数几乎不变（2812）。浮壳是每列按 t 混合两条密度剖面产生的两层地面，和带宽无关。
- 逐列 `getBaseHeight` 取 1600² 高度：太慢（>8 分钟一个变体）；按区块 `fill_from_noise` 约 70 秒。
- 测试驱动里 `/datapack enable` 或 `setDataConfiguration` 后直接停服：没写进 `level.dat`。

## TERR-1（11-23）：只包输入量 continents / erosion / offset
- 做法：`zone_field` 外包原版定义，cache 标记保持最外层；按到边的有符号距离（开服预算 8 格分块表，只给离边 512 以内的块存网格，4.3 MB）逐点改写。区外原样返回 → 逐位等于原版。
- 坑：
  - 离线"按值替换引用"会漏掉 offset：它里面已经引用了替换过的大陆度，样条数组也按引用比较。要模拟数据包，就把注册表的 `Holder.Reference` 重新绑定。
  - 地形在噪声格角取大陆度（4 格），群系在四分点取值（≤3 格），影响会漏出边外几格。大陆度要在 d ≥ 240 就逐位还原，留 16 格余量；原来到 256 时种子 42 有 1 格高度、1 个群系不同。
  - 距离表在多边形中轴的拐点处插值误差最大：16 格网格 3.1 格，8 格 2.1 格。
  - 平缓侵蚀档在原版样条里的地面是 y65–67，河谷约 y51。只调大陆度和侵蚀度时区内只有 80–87% 在海平面以上，要给 offset 加一个小抬升（0.04）。
  - 河流群系由 weirdness 决定：整块变内陆后河占 10–12%，常量调不下来。
- 坑（TERR-2 卡第 2 段转记，城市会话 11-24）：
  - 河道只改 offset 挖不干净，要在 final_density 切；
  - 离河距离用 16 格网格会漏掉窄河；
  - 浮空岩石来自 base_3d_noise 和地表洞口；
  - "地面下有空气"的判据会把洞穴算进去，要看邻格看得见的才算。
- 整合包 lithostitched 1.4.12：`breaks_seed_parity` 只有沉船模板，模组本身不改密度函数（TERR-1 卡 6.3）。要防的是别的模组带 `wrap_density_function` / `wrap_noise_router` 修改器。
