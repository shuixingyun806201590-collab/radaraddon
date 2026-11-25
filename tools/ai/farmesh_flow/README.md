# FAR-MESH 服务端出片台架（feat/farmesh-srv-throughput）

## 1 FlowSim：移动中的排队与到片（离线，无游戏）
客户端的环与提问顺序直接用真类（DhGroundRings、DhGroundCover），网络按真实包限（每 2 tick 最多 48 问、每 tick 发 32 片），服务端二选一：
`server=old` 复刻本分支之前的 DhGroundServer（限额在提问时扣、later 先进先出 3 s 过期、线程池先进先出），`server=new` 直接跑真 DhGroundQueue。

```
D=src/main/java/com/yourname/radaraddon/dhground; O=/tmp/flow; mkdir -p $O/src $O/out
cp $D/DhGround{Rings,Cover,Tile,Budget,Asker,Queue,TruthCache,Colours,MeshMath}.java tools/ai/farmesh_flow/FlowSim.java $O/src/
printf 'package com.yourname.radaraddon.dhground;\npublic final class DhGroundWorld { public static final int TILES_KEPT = 8192; }\n' > $O/src/DhGroundWorld.java
javac -proc:none -nowarn -d $O/out $O/src/*.java
java -cp $O/out com.yourname.radaraddon.dhground.FlowSim server=new speed=120 height=4 rate=60 threads=2 cost=40 live=3000 path=straight climb=level seconds=150 warm=50
```
参数：speed（m/s）、height（相机离海面）、rate（限额/s）、threads、cost（每片 ms，墙钟）、live（片到达→上屏 ms）、path=straight|zigzag|circle、climb=level|dive（60 s 周期 h→400→h）、dump=<文件>（按线程取片顺序写 "tier x z"）。
输出：near（1 km 内粗于应有的档数，暖机后均值/p95/最大）、holes、stale/min（过期丢弃）、lateDropped/min、worked/s、wasted（做了但从未上屏的比例）、withdrawn（撤销；括号里是撤销时客户端其实还要的）。

## 2 FmSrvBench：真生成器（容器专用服）
需要 TK-017 配方搭好的 `/root/mcdev`（compile_dhground.sh、mkmod.sh、runserver.sh；种子 12345）。
`bash tools/ai/farmesh_flow/srvbench.sh <仓库> <FlowSim dump 的片序文件> [输出目录]`，可加 `FMB_PROPS="-Dfmb.n=3000 -Dfmb.coastTiles=40"`。
- COAST：在 0,0 附近找 40 片岸边 t0 片，逐列比生成器自身高度（getBaseHeight OCEAN_FLOOR_WG − 1）与网格高度（DhGroundColours.height），三种取高法（rough / coast ±24 / final）的岸线水平位移中位与 p95、陆画成海比例、岸上高度误差、每片 CPU。
- COST：按 FlowSim 的片序逐片做，三种取高法的每片线程 CPU（均值/中位/p95、分档）。
- BIOME：同片序，群系缓存 2^18/2^20/2^22 的命中率，未命中分"同一列别的高度"与"新列"。
- E2E（FmE2e，`E2E_ONLY=1 FMB_PROPS="-Dfmb.e2e=60,120,200"`，也能对本分支之前的树编译）：假玩家在海面上方 4 格按各速度各飞 90 s，提问方式与网格客户端相同（真 DhGroundRings / DhGroundCover，每 2 tick 48 个，欠 256 个封顶，4 s 重问），走真 DhGroundServer.asked；服务端自己的片表里做好了就算到（当 tick 就发出）。输出后 60 s 的 near（不含上屏延迟）和 status 行。`SERVER_PREFIX="taskset -c 0"` 把服务端限在一个核上，用来造饱和。
- gridstudy.py: FM2-1b grid study (cell 2/4/8/16/32, adaptive from 8) on the full-chunk ground dumped by FmFm22 with `-Dfmb.dump=<dir> -Dfmb.dumpOnly=true`; results in the FARMESH-SRV card §3f.
