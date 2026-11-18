# PL-023 炮塔座圈：在真 Forge + Create + CBC + VS 客户端里跑（容器内回归）

方法见 [TK-017](../../../../工作经验/tech/TK-017-real-game-test-in-container.md)，壳子照 [LIMB](../../limb/realgame/README.md)。这里把**座圈真源码**（`turret/*`、`mixin/cbc/MixinAbstractCannonProjectileTurretBlocks`）和它复用的吊机部件真源码（`CranePartEntity`、`CranePartContraption`、`CraneSearchContraption`、伺服 / 跟随 / 数学、`CranePartRenderer`）加几个替身编成测试模组，装进真 Forge 1.20.1-47.2.0 + Create 0.5.1.j + Create Big Cannons 5.8.2 + Valkyrien Skies 2.3.0-beta.10 的客户端里跑。容器里没有 TAOV，也不是用户包里的 CBC 5.8.3edited。

## 文件（带 `.txt` 后缀，`build.sh.txt` 自己放进包目录）

| 文件 | 作用 |
|---|---|
| `RadarAddonMod.java.txt` | 主类替身：注册 `crane_part` 实体（照真主类）和 `TurretRegistry` |
| `VsPhysics.java.txt` | 座圈用到的 4 个方法（`shipAt`、`pointToLocal`、`pointToWorld`、`directionToWorld`），直接调 VS API |
| `TurretClientSetup.java.txt` | 给 `crane_part` 注册 `CranePartRenderer` |
| `mixins.turrettest.json.txt` | 只含本卡的 CBC 混入 |
| `TurretGameTest.java.txt` | 驱动（`-Dturret.test=true`），见下 |
| LIMB 目录的替身 | `RadarAddonContraptionTypes`、`CraneBaseBlockEntity`、`CraneRigProbeLog`、`VS2ReflectionHelper`、`CraneRigRenderer` 原样复用 |

## 一次性准备（工作目录 `$RG`；本会话从空容器搭起，约 15 分钟）

1. Forge 安装器装 `$RG/client`、`$RG/server`；piston-meta 取 `1.20.1.json` 放 `client/versions/1.20.1/`；`fetch.py`、`launch.py`（AIRC 目录）拷进 `client/` 跑。`launch.py` 的输出改三处存成 `$RG/launch.sh`：`-Dairc.client=1` → `-Dturret.test=true`、`--gameDir $RG/game`、`--quickPlaySingleplayer turret`。
2. 编译用 jar：PC-7 目录的 `mkjar.sh`（合并 srg 客户端 → `mkmap.py` → `ForgeAutoRenamingTool --reverse` 得 `mc-forge-official.jar`、`libs.txt`、`official2srg.tsrg`），再用 `ApplyAt.java` 套 Forge 的 AT 得 `mc-forge-official-at.jar`。
3. 模组：Modrinth 下 Create 0.5.1.j、CBC 5.8.2、VS 2.3.0-beta.10、Kotlin for Forge 4.11.0 放 `$RG/game/mods/`。**编译用的模组 jar 也要换回官方名**（否则继承来的 MC 成员对不上）：对 Create、它 `META-INF/jarjar` 里的 Flywheel / Registrate、CBC、它 `META-INF/jars` 里的 RPL、VS 各跑一次 `ForgeAutoRenamingTool --input x.jar --output $RG/off/<名>.jar --names official2srg.tsrg --reverse --lib joined-srg.jar`；VS 的 `META-INF/jars/*.jar` 解到 `$RG/modsrc/vs/`，KFF 的 `META-INF/jarjar/*.jar` 解到 `$RG/modsrc/kffx/`。
4. 世界：服务端 `level-type=minecraft\:flat` 跑一次后 `stop`，得 `$RG/server/world`。
5. Java 21 可用（Forge 47.2.0 服务端、客户端都起得来）。Maven Central 上 `org.jetbrains:annotations` 本环境取不到（404），`build.sh` 自己编一个 `@Nullable` 只进编译类路径。

## 跑

```
RG=... bash tools/ai/turret/realgame/build.sh.txt
RG=... bash tools/ai/turret/realgame/run.sh.txt        # 约 4–5 分钟；工具超时给 ≥ 10 分钟
```

结果：`$RG/game/turret-test.log`（`PASS / FAIL` 逐条，末行 `TURRET_TEST done: N pass, 0 fail`）、`$RG/game/screenshots/turret-*.png`。

## 场景与判据（判据先于运行写在 [PL-023](../../../../docs/ai/plans/PL-023-turret-loader-20261118.md) §6）

- **S 船上**：11×11 铁甲板 + 座圈 + 胶粘 5×3×5 木板炮塔（一块铁、两个对穿的孔、顶上一根拉杆、一扇木活板门）+ 甲板上 4 块对照方块，做成 VS 船，抬高 6 格、偏航 30°、俯仰 8°、设静止。
  - 激活：部件方块数 = 搭建数；船坞里炮塔格全空；座圈、甲板、对照块不动；胶实体离开世界。
  - 转到 37°：服务端到位；Create 自己的变换把"枢轴南 2 格"的点放到 (−sin37·2, 0, cos37·2)；客户端部件姿态 = 服务端；AI 写者在手动占用时被拒。
  - 交互：镜头摆到拉杆 / 活板门上方，按**真使用键**（`KeyMapping.click`，走 Create 自己的构件交互与数据包）；服务端与客户端的构件里那格状态都翻转。
  - 受击：先打甲板上的对照块（CBC 原生链路），再用同一种弹、同速、正对外表面打炮塔上同材质的块——木板快弹、铁块快弹、木板慢弹三组，"没了 / 还在"必须一致；目标相邻块都在；被挡下的弹被移除；客户端一致。弹是 CBC 自己类型的炮弹实体，在飞行中生成（不经炮管）。
  - 穿孔：沿两孔连线打一发，炮塔不掉块，孔外 6 格处临时放的世界方块被打掉。
  - 机炮：穿甲机炮弹每 5 刻一发各打一块木板直到打掉，炮塔与甲板所需发数相同（CBC 的累积伤害每 20 刻回落 3，座圈照做）。
  - 收起：回正后落回；每格 = 搭建时状态，被打掉的为空，拉杆 / 活板门保持被点后的状态；胶回来 1 个；没有残留部件实体。再激活、转到 −90°、再收起，仍一致。
- **L 留位方块（P1b，混在 S 里）**：炮塔顶上两块替身留位方块（`TestLiveBlock`，带方块实体，形状写法同 `MgRcwsBlock`）：激活后仍在船坞、有占位格；`TurretFrames` 与 Create 变换一致；原位无碰撞；客户端知道转角；真使用键点占位格 = 真方块收到点击；占位格被打掉 → 真方块消失；收起后同一个方块实体、碰撞恢复。真武器站编不进测试模组（依赖大半个模组），它的接线只能在本机验。
- **T / P 炮耳轴（P2）**：真 CBC 铸铁炮（炮尾朝北、药室、两节炮管，`BigCannonBlock.onPlace` 连接，`cannonBehavior().loadBlock` 装火药包和实心弹）。T：地面单独耳轴——装炮、仰 30°、超限夹住、开火（出膛速度在 `fireShot` 同一刻读）、拆回。P：船上炮塔里的耳轴——随炮塔激活装炮、`carried` 标记、转 37° 后炮膛方向与轴位置、仰 20°、客户端姿态、开火方向、收起时放平拆回、再激活。
- **G 地面（审查返修后）**：地上座圈 + 枢轴木板 + 上一层一排 7 格（6 木板 + 1 个装 5 铁锭的箱子），转 45°。四组"炮塔块 vs 世界块"同弹对照，比"碎 / 不碎"与弹的剩余质量（正入射快弹、1.10 × 阈值、0.90 × 阈值、斜 40°；对照期间关 CBC 跳弹）；箱子被打掉 → 5 铁锭掉出；45° 时调 `disassemble()` → 立即按搭建朝向落回，`assemble()` → 再激活；带着发引信的 CBC 榴弹打世界方块与炮塔方块各起爆 1 次；`TurretHits.kindOf` 三类。
- **C 殉爆（PL-023 §10）**：三座地面炮塔（枢轴木板 + 木板 + 箱子）。C1 箱里 6 弹 6 药：打掉座圈 → 破坏服务（替身，只记录）收到威力 8.5 的一次爆炸，炮塔成残骸升空、落地停住，别处座圈拿不到，原位补座圈后真按住使用键 + 扳手接回。C2 无弹药：打掉座圈 → 不炸、原地卡死，新座圈右键接管。C3 箱里 64 弹 64 药：打穿箱子 → 威力 24（封顶），炮塔崩飞、座圈还在，40 次点击接回。
- **X 拒绝**：座圈上没有方块；炮塔里又有一个座圈——都不激活，世界不变。

没覆盖（仍是运行待验）：区块未加载 / 超 Create 上限的拒绝、存档重进、多人、船在运动中、TAOV、用户包的 CBC 5.8.3edited、光影。
