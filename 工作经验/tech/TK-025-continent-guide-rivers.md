# TK-025 区内大陆引导图：只推原版输入量，河自己切、自己铺水

- 状态：离线（种子 12345、42）+ 容器真游戏（Forge 47.2.0，含 C2ME）已验；整包编译与实机待验｜首次：2026-11-24
- 关键词：continent_field 引导图 guide 河道 final_density 水位 跌水 瀑布 补洞 浮空 岩檐 feature 群系修改器 缓坡
- 牵涉模块：`worldgen/continent/*`、`radaraddon_packs/continent_terrain`、`worldgen/zone/ZoneTerrainEvents`（1 处）
- 任务卡：[TERR-2](../../docs/ai/tasks/2026-11-24-terr2-continent-guide.md) §6；工具：`tools/ai/terr2/`；前置：[TK-024](TK-024-zone-terrain-blend.md)
- 做法：开服算引导图（纯类，逐位确定，存 `data/radaraddon_continent.bin`）；`continent_field` 包 6 个输入 + 路由的温度/湿度/final_density。海带用 TERR-1 规则，引导值在 d = -64..-256 渐入，区外逐位原版（离线 25–32 万列 0 差）。
- 河水位要量真地形：先装"无河引导图"，在每个河格中心取一次地面高度（~1300 点，4 核 4 s 内含建图），再定水位、再装最终引导图。游戏里在 `ServerAboutToStartEvent` 时关卡还没建：自己用 LEVEL_STEM 的生成器 + `RandomState.create` 取样。
- 坑：
  - feature 写完方块后 `WORLD_SURFACE` 高度图是旧的，检查水面要逐格往下扫（还要跳过树冠）。
  - `ChunkAccess.getHeight` 已经是"顶上那块"，再减 1 就全错一格（真游戏对离线 1.8 万列全差）。
  - 判岸/判河道要用整数方块坐标，生成器就在整数坐标上算；用 x+0.5 会把河道边缘的列当成岸。
  - 补洞 12 格不够：有 6 格厚岩檐压 13 格空气；1 格薄片压 18 格空气只能去掉盖层，而且要"侧面露天"才去、去完补回到最低邻柱，否则平地上挖坑。
  - 原型把不同河段首尾接着补点，会造出假连接；补点、平滑都要按河段分开。
  - 加 feature 到 `fluid_springs`/`raw_generation` 的末尾：别的 feature 的索引（随机种子）不变，区外装饰不受影响。
  - 沿海平原地面 y65–67，河水位只能 y63–64：要"有高度的河"就给 offset 加离岸 0→3 km 升到 +10 的缓坡（种子 42：17.6% → 68.9%）。
- 无效试法：缓坡从 0.8 km 开始、7 km 才升满（+10 → 18.1%，+16 → 21.1%）：主干河离岸太近，几乎没抬。
- 耗时（容器 4 核，噪声段，交替 9 轮中位数）：区外 x1.03、区内 x0.99–1.06、河附近 x1.08；单轮波动 0.84–1.6，判门槛要多轮取中位数。
