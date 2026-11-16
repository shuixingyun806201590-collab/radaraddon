# LIMB：在真 Forge + Create + VS 客户端里跑机械肢（容器内回归）

`tools/ai/test_limb.py` 只测纯核心和源码接线。这里把**机械肢与吊机部件的真源码**（`limb/*`、`CranePartEntity`、`CranePartContraption`、`CranePartLighter`、伺服 / 跟随、`CranePartRenderer`、`FlwLightVolumeMove`）加上几个替身编成一个小测试模组，装进真 Forge 1.20.1-47.2.0 + Create 0.5.1.j + Valkyrien Skies 2.3.0-beta.10 的客户端（集成服务端）里跑。做法照 AIRC 的 [`tools/ai/airc/realvs/README.md`](../../airc/realvs/README.md)，不同处写在下面。

## 文件

文件带 `.txt` 后缀（要 Minecraft 才能编，不能被仓库别的脚本当源码扫到）。`build.sh.txt` 自己把它们放进包目录：

| 文件 | 作用 |
|---|---|
| `RadarAddonMod.java.txt` | 主类替身：照真主类注册 `crane_part` 实体，注册 `LimbRegistry` |
| `RadarAddonContraptionTypes.java.txt` | 只注册 `crane_part` 结构类型 |
| `CraneBaseBlockEntity.java.txt` | 吊机底座替身：测试世界里没有吊机，`bind` 永远 false |
| `CraneRigProbeLog.java.txt` | 探针日志替身（关） |
| `VS2ReflectionHelper.java.txt` | 只有 `isLiveMinecraftLevel`（照抄真类） |
| `CraneRigRenderer.java.txt` | 真类对“没有吊机底座列着的部件”就是什么都不画；替身同 |
| `LimbClientSetup.java.txt` | 照真 `ClientSetup` 给 `crane_part` 注册 `CranePartRenderer` |
| `LimbGameTest.java.txt` | 驱动（`-Dlimb.test=1`），见下 |
| `build.sh.txt` / `run.sh.txt` / `mods.toml.txt` | 编译打包改名 / 跑一轮出结论 / 模组清单 |

`CraneRigSpike` 由 `build.sh` 从真源码抽出 `Params` 类和 `warnOnce` 生成。

## 一次性准备（工作目录 `$RG`）

1. 照 AIRC README “从零搭建”第 1–3、8 步：Forge 安装器装 `$RG/server`、`$RG/client`；客户端里补 `versions/1.20.1/1.20.1.json`（piston-meta 取）后跑 `fetch.py`；`launch.py` 打印启动命令，存成 `$RG/launch.sh`，把 `-Dairc.client=1` 换成 `-Dlimb.test=1`、`--gameDir` 指 `$RG/game`、`--quickPlaySingleplayer` 改 `limb`。服务端 `server.properties` 设 `level-type=minecraft\:flat` 跑一次生成 `world` 后正常 `stop`。
2. 编译类路径 `$RG/cp.txt`：**不用自己做官方名 jar**——ForgeGradle 缓存里已有官方名的 Forge / Create / Flywheel / Registrate / VS（与全源 javac 用的同一份类路径）。
3. 官方名 → SRG：`python mkmap.py client/libraries/net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-mappings.txt client/libraries/de/oceanlabs/mcp/mcp_config/1.20.1-20230612.114412/mcp_config-1.20.1-20230612.114412-mappings-merged.txt $RG/official2srg.tsrg`（`mkmap.py` 在 AIRC 目录）。
4. `$RG/game/mods/`：Modrinth 下的 `create-1.20.1-0.5.1.j.jar`、`valkyrienskies-120-2.3.0-beta.10.jar`、`kotlinforforge-4.11.0-all.jar`。

## 跑

```
RG=... CP=$RG/cp.txt bash tools/ai/limb/realgame/build.sh.txt
RG=... bash tools/ai/limb/realgame/run.sh.txt
```

一轮约 3 分钟（进世界 60–90 秒，场景约 55 秒）。工具调用超时给 ≥ 9 分钟。结果：`$RG/game/limb-test.log`、`$RG/game/screenshots/`。

## 驱动做什么、判据

超平坦世界里按描述（基座、朝向、铰链尺寸、段长）搭肢体，通过底座方块实体自己的接口（指令和红石用的同一套）驱动：

- A：四个朝向各一根 1x1 手指（LIMB-1 回归）：组装、蜷 60、右偏 20、各关节不同角度、弯着放回。
- B / C / D：2x2（朝东）、3x3（朝北）、5x5（朝东）各三节：抬 45、下弯 60、左右偏 20、各关节不同角度、弯着放回（5x5 改为弯着拆底座）。
- E：用物品把铰链放到石块侧面（朝向 / 首层 / 每格编号），生存拆（掉 1 个）、创造拆（不掉），3x3 里爆炸（整块没、最多 1 个）。
- F：一条真 VS 船上的 2x2 肢体：组装、弯曲、放回。

每一步：伺服到位；每个动块用 Create 自己的变换（`toGlobalVector`）求出的位置，与独立写的正运动学逐块比较（静止点 x → W_j + R_j (x − P_j)，P_j = 铰链立方体中心，旋转矩阵按“+俯仰抬起、+偏航向右”，容差 0.02 格）；客户端部件与服务端逐个比位置和转角；放回后每格方块与搭建时相同、无残留部件。

通过：`LIMB_TEST done: N pass, 0 fail` 且 `GL errors: 0`（11-16：220 项）；再看截图（着色、形状、轮毂）。一轮约 4 分钟。
