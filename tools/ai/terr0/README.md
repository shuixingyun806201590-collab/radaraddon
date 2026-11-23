# TERR-0 区内换地形：离线台与容器真游戏

卡：[TERR-0](../../../docs/ai/tasks/2026-11-23-terr0-zone-terrain-sample.md)；方法与坑：[TK-024](../../../工作经验/tech/TK-024-zone-terrain-blend.md)。

## 文件
- `ZoneTerrainPackGen.java`：从原版 1.20.1 注册表编码主世界 / 放大化地形设置，生成 `src/main/resources/radaraddon_packs/zone_terrain`（覆盖 `overworld/continents`（海带 + 抬陆）与 `offset/factor/jaggedness`（海里换放大化）四个 density_function）和只给测试用的标记包（`in_zone` 顶层红混凝土）。不拷任何第三方数据。
- `ZoneTerrainBench.java`：原版生成器离线跑一块地（默认 1600×1600，按区块 `fill_from_noise` 取 `OCEAN_FLOOR_WG`），四种变体：V 原版、Z0 小样无区文件、Z 小样有区、A 放大化；输出高度/群系/差异图和 `CHECK`/`TIMING` 行。
  - `java ZoneTerrainBench <种子> <输出目录> [边长] [ax az bx bz cx cz]`；`-Dterr0.band=256` 改带宽；`-Dterr0.mode=terr1` 跑现行做法（种子定区 + 4 个函数），`-Dterr0.at=5300` 窗口中心离原点距离；`-Dterr0.mode=spline` 是 TERR-0 时的对照；`-Dterr0.timingOnly=true` 只比耗时。
- `realgame/`（`.txt` 后缀，去掉再用）：专用服测试模组 = 仓库 `worldgen/zone` 真源码 + 数据包 + AT + 主类替身 + 驱动 `Terr0RealTest`。
  - `build.sh`：官方名编译 → ForgeAutoRenamingTool 改 SRG；`run.sh <case> <gen|verify> <initial-enabled-packs> <区块框> [fresh|keep] [zone|nozone] [c2me] [marker]`。
  - 驱动：一次性原型区块测噪声段耗时并导出高度（与离线逐格比），整片 FULL 生成计时、哈希、俯视渲染、红混凝土计数。

## 准备（一次，约 5 分钟）
1. Forge 1.20.1-47.2.0 安装器 `--installServer`；piston-meta 取 1.20.1 的 `server.jar` 与 `server.txt`。
2. 解出 `META-INF/versions/1.20.1/server-1.20.1.jar`，`ForgeAutoRenamingTool --map server.txt --reverse` 得官方名 jar；`airc/realvs/mkmap.py` 用 `server.txt` + 安装器 `mappings-merged.txt` 生成 `official2srg.tsrg`；`pc7/realgame/ApplyAt` 把本模组 AT 打到官方名 jar 上（否则 `SurfaceRules$Context/Condition` 编不过）。
3. 类路径 = 该 jar + 服务端 jar 内 `META-INF/libraries/*`（离线台）/ 安装器 `libraries/*`（测试模组）。

## 运行开关
- 内置包只在 `-Dradaraddon.zoneTerrainPack=true` 时出现；`run.sh` 默认带上，`PACKSW=-Dx=1` 验证不带时看不到。

## 坑
- 已有世界要打开小样：`/datapack enable` 在专用服上异步重载，驱动里直接停服没写回 `level.dat`（两种写法都没生效，未深究）；测试改用 nbtlib 把 `radaraddon_zone_terrain` 从 `DataPacks.Disabled` 移到 `Enabled`。玩家实机走"建世界时勾选"。
- 专用服生成会长时间占主线程：`server.properties` 设 `max-tick-time=-1`。
- 离线不建结构：`fill_from_noise` 前先塞一个空 Beardifier 的噪声区块，否则 StructureManager 空指针。

> TERR-1 起，`worldgen/zone` 已换成 `zone_field` + 距离表，本目录工具只能在 `feat/terr0-zone-terrain@4d8761a8` 上编译运行；TERR-1 用 `tools/ai/terr1/`。
