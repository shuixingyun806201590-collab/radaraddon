# TERR-1 区内大陆 + 海带：离线台与容器真游戏

卡：[TERR-1](../../../docs/ai/tasks/2026-11-23-terr1-zone-terrain.md)；方法与坑：[TK-024](../../../工作经验/tech/TK-024-zone-terrain-blend.md)。准备工作（Forge 47.2.0 服务端、官方名 jar、`official2srg.tsrg`、打过 AT 的 `mapped-at.jar`）与 [TERR-0 README](../terr0/README.md) 相同；`$W/dl/sx` 是 `server.jar` 解出的 `META-INF`。

## 离线台 `Terr1Bench.java` + `bench.sh`
- `W=<工作目录> bash bench.sh <标签> <变异> -- <模式> ...`：把仓库 `worldgen/zone/*` 与 `campaign/CampaignSingleZone` 拷出来（可改坏）一起编译再跑。
  - 模式 `full <种子> <输出目录>`：距离表 10 万点、区外原始值 10 万点逐位、无区时包路由 = 原版、全区概览（`-Dterr1.grid=32`）、4 块 512² 细图（2 块跨边线、2 块区内 d < −384），出 `CHECK PASS/FAIL` 行和 PNG。
  - `mut <种子> <目录>`：快速版（1 块跨边线 + 1 块区内），给变异与调参用；`-Dterr1.img=true` 也出图。
  - `spawn <种子>...`：开包时的出生点（`Climate.Sampler.findSpawnPosition`，判据计入原版再找草方块的约 11 区块余量）。
  - `cmp <种子> V|Z <tsv>`：容器导出的列高度与离线同区块逐列比。
- 变异：`nofast`（区外照样做运算）、`deep`（DEEP = −1.2）、`noero`（侵蚀度不改）；`JAVA_OPTS=-Dterr1.mut=center` 用中心距离建表。调常量：`TUNE="LAND_MIN=0.3 ERO_MIN=0.1"`。
- 包路由的离线构造：原版路由里所有指向 `overworld/continents`、`overworld/erosion` 的地方（路由字段与 offset/factor/jaggedness 走 `HolderHolder`；**样条坐标直接持有 flat_cache，不经 `HolderHolder`**）换成 `flat_cache(zone_field(角色, 原版输入))`，与数据包替换注册项等价；数据包解码本身由容器真游戏验证。

## 容器真游戏 `realgame/`（`.txt` 后缀，去掉再用）
- `build.sh`：测试模组 = 真源码（`worldgen/zone/*`、`CampaignSingleZone`、`CampaignZoneSpec`、`CampaignZoneConfig`）+ 数据包 + AT + 主类替身 + 驱动 `Terr1RealTest`。
- `run.sh <case> <gen|verify> <initial-enabled-packs> [fresh|keep] [c2me] [enable-pack]`；服务端总带 `-Dradaraddon.zoneTerrainPack=terr1`（TERR-2 起 `=true` 只给 TERR-2 的包）；`enable-pack` 用 nbtlib 把包从 `DataPacks.Disabled` 挪到 `Enabled`（旧世界后开包）。
- 驱动：沿最靠近原点那条边的中点、垂直边线取原型区块（区外 32、带 40、区内 32）测噪声段三轮并导出高度；以交点为中心 25×25 区块 FULL 逐块生成（哈希、计时、俯视图），再在区内 900 格处生成 17×17。
