# LANCE：在真 Forge + Create + CBC + VS 客户端里跑光矛（容器内回归）

`tools/ai/test_light_lance*.py` 只测纯类和桩。这里把**光矛真源码**（`cannon/lance/**`、`cannon/lance/client/**`、`BeamColumnRenderer`、`ImmediateMeshGuard`/`WorldColorBuffer`、`BeamWeather`、`vs2/ShipAnchor*`、`WorldShipRay*`、`AmmoChunkLeases`、CBC 监听 Mixin `MixinMountedBigCannonLance`）加几个替身编成小测试模组，装进真 Forge 1.20.1-47.2.0 + Create 0.5.1.j + **CBC 5.8.2（Modrinth 公开版）** + VS 2.3.0-beta.10 客户端里跑。方法见 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md)，环境搭法同 [AIRC](../../airc/realvs/README.md)。

## 文件（`.txt` 后缀：要 Minecraft 才能编，不进 src、不被别的脚本当源码扫）

| 文件 | 作用 |
|---|---|
| `build.sh.txt` | 收真源码 + `stubs/**` → javac（官方名）→ 打包光矛资源（方块状态/模型/纹理/音效/烟粒子、sounds.json 与 en_us 子集）→ FART 改 SRG。环境变量 `RG`、`REPO` |
| `OpenAll.java.txt` | **只供编译**：把合并的官方名 MC jar 里的类/内部类/字段/构造器改 public（Forge 运行时 AT 会放开 `BlockEntityType.BlockEntitySupplier`、`SimpleParticleType(boolean)` 等，合并 jar 没有）。不上运行时类路径 |
| `run.sh.txt` | 一轮：重拷平地存档、`options.txt`（**renderDistance 5**，让 ~96 格外地形不加载）、自起 `Xvfb :98`、软件 GL 跑客户端、打印判定。`LANCE_VIDEO=1` 录屏到 `$RG/lance.mp4`；`LANCE_END=<秒>` 提前出判定（需 launch.sh 带 `-Dlance.end=${LANCE_END:-32}`） |
| `mods.toml.txt`、`mixins.radaraddon.json.txt` | 测试模组清单（依赖 CBC、VS）与只含光矛 Mixin 的配置 |
| `stubs/RadarAddonMod.java.txt` | 主类替身：只注册 `LanceRegistry`、烟粒子类型、测试电池 |
| `stubs/vs2/*` | `VsPhysics`/`VS2ReflectionHelper` 只含光矛用到的方法，直调 VS 2.3 API（客户端点变换走 `ClientShip.getRenderTransform`） |
| `stubs/destruction/*` | 破坏队列替身：方块伤害直调 CBC `BLOCK_DAMAGE.damageBlock`（计数），自爆用原版爆炸（计数）。**不验证真破坏队列** |
| `stubs/selftest/TestBattery.java.txt` | 50M FE 测试电池（只出不进，不存档；无模型，画面里是紫黑块） |
| `stubs/selftest/LanceGameTest.java.txt` | 服务端驱动（`-Dlance.test=true`，包名 `cannon.lance` 以读真运行态），见下 |
| `stubs/selftest/LanceClientProbe.java.txt` | 客户端探针：每帧比船上光束起点与“本帧渲染出的炮口”、记录渐变色、按驱动要求截图、结束退出 |
| `results/` | 11-17 一轮的日志、客户端判定与 8 张截图拼图 |

## 场景（32 s，1 散热节：黄 4 s / 白 8 s / 过载 12 s 后 / 自爆再 5 s）
- **G1**（x=0）：电池先空 → 开火面红石保持，蓄能反复因无电中止；5 s 充电 → 8.5 s 出束 红→黄→白；18 s 撤红石（白光）→ 冷却；22–23 s 冷却中再给红石（应无效）→ 27.5 s 就绪。打穿 z=-40 的石墙。
- **G2**（x=6）：一直按住 → 18.5 s 过载淡蓝；19 s 撤红石（应停不下）→ 23.5 s 自爆、炮体消失。
- **G3**（x=-8）：朝北，开蓄能时记录“已加载地形长度”（应 < 384，光线止于此）；蓄能 3.5 s 内租约加载区块，出束后达满射程；9 s 把静态靶船 T 传到 z=-170 → 打中 SHIP 并打坏。
- **S**：先把“甲板+炮座+电池”做成 VS 船，**再在船坞里逐块放光矛**（玩家在船上建炮的流程），10–22 s 每 tick 传送：半径 18 圆周、3 格/tick（60 m/s）、偏航随航向。客户端探针比较绘制起点 / 旧“服务器世界点插值”与本帧渲染炮口。
- **V**（诊断）：CBC 铸铁炮管由 VS 从地面复制成船，打印 Connections。

## 跑
```
export RG=<工作目录> REPO=<仓库>
bash tools/ai/lance/realgame/build.sh.txt
LANCE_VIDEO=1 bash tools/ai/lance/realgame/run.sh.txt      # LANCE_TIMEOUT 超时秒，默认 600
```
一轮约 1.5 分钟（进世界 ~25 s）。结果：`$RG/game/lance-test.log`（每秒一行状态 + 轨迹 + PASS/FAIL）、`lance-client.log`、`screenshots/lance-*.png`。

## 边界（这里验不到的）
- CBC 用公开 5.8.2，整合包是 5.8.3edited；破坏队列、补给/封存、整合包其他模组均为替身或不在场。
- 船是 `setStatic` + 每 tick `teleportShip` 的“瞬移运动”，不是 VS 物理飞行；渲染变换插值路径相同，但物理抖动、碰撞未覆盖。
- 软件 GL（llvmpipe），不验光影/Oculus、帧率、声音（音量 0）。
