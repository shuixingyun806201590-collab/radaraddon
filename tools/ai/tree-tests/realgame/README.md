# TC-1 碾树：容器真客户端台架

只要 Forge 47.2.0（不装 VS / Create）：把 `vehicle/tree/` 真源码（含 client）+ 主类替身 `TreeTestMod` + 驱动 `TreeGameTest` 编成测试模组，
在 Xvfb + llvmpipe 的真客户端（集成服务端）里跑。台架目录 `$RG` 的搭法照 [AIRC 从零搭建](../../airc/realvs/README.md)（只做 Forge 部分：
服务端 / 客户端安装、原版库与资源、官方名编译 jar + `cp.txt`、`official2srg.tsrg`、`compile.sh` / `build_mod.sh` / `launch.sh`、超平坦 `world-pristine`）。

```
RG=/path/to/rg bash tools/ai/tree-tests/realgame/build.sh.txt
RG=/path/to/rg TREE_SCENES=SHOW,RELOAD,PERF bash tools/ai/tree-tests/realgame/run.sh.txt
```
一轮约 160 s（4 vCPU）。结果：`$RG/game/tree-test.log`（PASS / FAIL / PERF 行，`TREE_TEST done: N pass, M fail`）、`$RG/game/screenshots/`、
全程录屏 `$RG/tree-run.mp4`（`TIMES` 行是墙钟毫秒，减 `$RG/rec.txt` 的起点就是录像里的秒数）。

场景（详见 `TreeGameTest.java.txt` 头注释）：SHOW 原版树特征种的 6 细 3 粗、两条车道；RELOAD 巨云杉倒到一半存档退出重进；
PERF 400 棵林子 4 车 10 m/s，本做法 / 逐格下落方块实体 / 瞬间拆成掉落物三组对照（服务端 tick 耗时、客户端帧率、倒树渲染耗时）。
"车"是方块展示实体 + 前脸接触，推树走生产 `TreeFellService.fellAt`（与碾压判定同一份识别 / 判定）；不含 VS 坦克与碾压队列（那部分见离线 `test_track_tree.py` P 段）。
