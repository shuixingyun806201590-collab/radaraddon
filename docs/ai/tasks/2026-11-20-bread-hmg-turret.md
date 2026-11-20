# BREAD-HMG 面包重机枪并入本模组，放在激活的炮塔上也能用

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 只写了架构，没有写实现。第 0 段的拍板题用户没改时按默认值做。

- 状态：草稿（用户 11-20 经整合会话派单；整合会话说明本卡不开审查，直接转 Grok）
- 来源：用户 11-20："把面包军火库的重机枪移植进来，放在已激活的炮塔结构上也能正常使用、随炮塔旋转、能射击"；总卡 [BREAD-FULL](2026-11-18-bread-full-port.md)（本卡从 B1 / B2 / B3 / B4 里单独抽出重机枪这一组）
- 执行：Grok（本机，有 Gradle 和整合包）；允许替代：无
- 准入：能本机 `compileJava` 与 `reobfJar --offline`、能进游戏截图、能推送 GitHub
- 审查：整合会话指定；写卡人（炮塔会话）不是执行者，可以审代码
- 基线：`integrate-20261014@5f3fd7ea0`｜分支名：`feat/bread-hmg`
- 部署：本卡不部署；合线后由 Grok 按现有授权构建部署
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)（留位方块四步、占位格、`TurretFrames`）
- 不许碰：主通道协议与包编号；已有 Registry ID；`turret/TurretRingBlockEntity`、`TurretAssembler`、`TurretHits`（本卡只新增一个 `turret/TurretSignals`）；`crew/*`；`origin/vendor/mianbao-2.7.0` 分支；takeaseat / PlayerAnimationAPI / Hxg 的任何代码
- 要动的共享文件（开工前向整合会话登记）：`bread/init/MianbaosModernwarfareMod*.java` 七个注册类、`bread/init/BreadLegacyBlockEntityIds.java`、`bread/MianbaosModernwarfareMod.java`（协议版本）、`data/radaraddon/tags/blocks/turret_live.json`（末尾追加）、两个语言文件（追加）

## 0 用户拍板题（≤ 4；不答按默认做）
| # | 问题 | 默认 |
|---|---|---|
| Q1 | 炮塔上怎么扣扳机？原版重机枪是**红石触发的固定方向方块**，没有按键、不能手持瞄准。炮塔转动部分里的红石线不工作。 | 炮塔里**紧挨重机枪的拉杆**当扳机（拉下连射、拉回停）；船体 / 地面上原位红石照旧。不新增按键。 |
| Q2 | 车组 NPC 能不能当机枪手？ | 本卡不做。方块实体留一个 `setTrigger(boolean, long untilTick)` 入口，以后 CREW 另卡接。 |
| Q3 | 射向 | 照原版：沿方块朝向平射，不能俯仰。放在炮塔上就随炮塔转。要手动瞄准另开卡。 |
| Q4 | 枪口闪光（原版在枪口前一格临时放一个发光方块 `lightblock`） | 地面上照原版放；**在激活的炮塔上或 VS 船上不放方块**，只保留粒子和声音（往炮塔腾空的格子里放方块，收起时会被写回覆盖，TK-022）。 |

## 1 目标与玩家可见结果
创造栏里有面包的三种重机枪和六种枪架。地面上：枪架上放重机枪，界面里装机枪弹，给红石信号就连射，和面包 2.7.0 一样。炮塔上：把重机枪胶进炮塔、旁边贴一个拉杆，激活炮塔后拉下拉杆，重机枪朝炮塔当前指向连射；炮塔转它跟着转，弹从枪口位置出、沿枪口方向飞。旧存档里的面包重机枪不丢、不崩档。

## 2 已证事实
**面包 jar**（`origin/vendor/mianbao-2.7.0` 的 `mianbao-s-modernwarfare-2.7.0-forge-1.20.1.jar`，SHA256 以该分支 `SHA256.txt` 为准，`1642fbd6…`；下面由 `jar tf` + `javap -p -c` 核出，未跑反编译器）：
- 方块 9 个（`docs/ai/evidence/bread-full/inventory.csv:275-283`）：`heavymachinegun`、`heavymachinegun_2`、`heavymachinegun_3`（各带方块实体，类 `block/Heavymachinegun{,2,3}Block` + `block/entity/Heavymachinegun{,2,3}BlockEntity`）；枪架 `heavymachinegunstandhigh / standlow`、`heavymachinegun_2standhigh / standlow`、`heavymachinegun_3standhigh / standlow`（纯方块，只有 `FACING` 和形状）。物品 9 个同名方块物品。
- 重机枪方块：只有 `FACING`；`canConnectRedstone`、`neighborChanged`、定时 `tick`、`use`（开界面）、比较器输出；开火调 `procedures/Heavy_machine_gun_fireProcedure`。
- 方块实体：带物品栏（容器），界面 `world/inventory/HeavymachinegunguiMenu` + `client/gui/HeavymachinegunguiScreen`，按钮包 `network/HeavymachinegunguiButtonMessage`（服务端调 `procedures/Lightblocklogic1Procedure`）；`procedures/MachinegunlogicProcedure` 判弹药（物品标签 `mianbaos_modernwarfare:machinegun_ammo`）。
- `Heavy_machine_gun_fireProcedure` 做的事：按方块 `facing` 取方向 → 从物品栏取一发（标签 `machinegun_ammo`）→ 生成弹实体 `entity/GunTurrettansheEntity`（箭类，`shoot(dir, 8.0F, 0.01)`，伤害参数 3.0F，位置 = 方块中心沿朝向 +1.6、另有 0.4 / 0.6 / 0.15 的偏移常数）→ 声音 `heavy_machine_gun_fire_close`、`heavy_machine_gun_fire_far`（32 格）、`new_machinegun_fire`（6 格）→ 用 `/particle` 命令出 `heavymachinegunfireparticle_1 / _2` → 枪口前一格是空气时放 `lightblock`（方块实体持久数据里有布尔 `FIRING FLASH`）。
- 引用到的其他注册项：物品 `machinegun_normal_ammunition`、`machinegun_normal_ammunitioncreate`；实体 `gun_turrettanshe`（`inventory.csv:1379`，未移植）；方块 `lightblock`（`:338`，未移植）；菜单 `heavymachinegungui`（`:1780`）；声音 `heavy_machine_gun_fire_close / _far`（未移植）、`new_machinegun_fire`（已移植）；粒子两个（未移植）；物品标签 `machinegun_ammo`（2 个值）。
- **原版没有按键、没有座位、不能手持瞄准**；同样用到这组类的还有 `GrenadecannonBlock`、`Rotary_cannon_fireProcedure`、`AutocannonbreechworkProcedure`、`GunTurret_targetProcedure` 等——**不在本卡**。

**本仓库**（R = `src/main/java/com/yourname/radaraddon`）：
- 面包代码在 `R/bread/**`，注册类在 `R/bread/init/MianbaosModernwarfareMod*.java`；通道 `radaraddon:bread_mw`，协议版本常量 `"1"`，消息用 `addNetworkMessage` 顺序编号（`R/bread/MianbaosModernwarfareMod.java:63-77`）。
- 旧档：方块 / 物品 / 实体 / 声音 / 粒子由 `R/bread/MianbaoMissingMappings.java` 按**同 path** 重映射到 `radaraddon:`；方块实体不走 MissingMappings，靠 `R/bread/BreadLegacyAliases.java` 给 `R/bread/init/BreadLegacyBlockEntityIds.PATHS` 里的每个 path 加注册表别名；菜单、粒子类型不存档。
- 留位方块四步（TK-022）：进 `turret_live` 标签；带模型的方块加 `TurretRegistry.CARRIED` 状态且 carried 时画空模型；`dynamicShape()` + `TurretFrames.live(level, pos)` 时形状为空；位置 / 方向出口过 `TurretFrames.point / direction`。照抄的样板：`R/block/MagazineBlock.java`（carried + 形状）、`R/rcws/RcwsMountPose.java:124-140`（先 `TurretFrames`，再船坞 → 世界）。
- 激活的炮塔：留位方块留在搭建位，周围的普通方块（含拉杆）被搬进部件实体，所以真方块的邻格是空气，**原位 `hasNeighborSignal` 读不到炮塔里的拉杆**。部件里的方块状态可读：`ring.part().getContraption().getBlocks().get(local)`，`local = 世界位 − TurretAssembler.pivot(ring.getBlockPos())`；拉杆在部件里能被点（P1，Create 自带的构件交互会翻转它的 `POWERED`）。按钮在构件里不会自己弹回，不算。
- `TurretFrames.ringAt(level, pos)` 返回载着该留位方块的激活座圈，否则 null。

## 3 设计（定死）
**反编译**：Vineflower 1.10.1（与 B1 卡同一版本、同一 SHA1），输出放仓库外，只把下列类改写后搬进来；不搬 `net.mcreator` 包名、不搬无关过程类。

**新增 / 修改的类**（都是顶层类；包 `com.yourname.radaraddon.bread.*`，沿用面包现有分包）
| 类 | 来源 | 要点 |
|---|---|---|
| `bread/block/Heavymachinegun{,2,3}Block` | 反编译同名类 | 加 `TurretRegistry.CARRIED`（默认 false）；属性加 `.dynamicShape()`；`getShape / getCollisionShape` 在 `TurretFrames.live` 时返回空；`neighborChanged / tick` 里判信号改调 `TurretSignals.powered(level, pos)`；开火改调 `BreadHmgFire.fire(...)` |
| `bread/block/Heavymachinegun{,2,3}Stand{high,low}Block`（6 个） | 反编译同名类 | 原样（纯方块，随炮塔部件走，不是留位方块） |
| `bread/block/entity/Heavymachinegun{,2,3}BlockEntity` | 反编译同名类 | 原样 + `setTrigger(boolean on, long untilTick)` / `triggered(long now)`（Q2 留的入口，本卡没人调；不存档） |
| `bread/block/LightblockBlock` | 反编译 | 原样（Q4：只在地面用） |
| `bread/entity/GunTurrettansheEntity` + 渲染器登记 | 反编译 | 原样；**不 pin、不 discard 改坐标** |
| `bread/item/MachinegunNormalAmmunitionItem`、`MachinegunNormalAmmunitioncreateItem` | 反编译 | 原样 |
| `bread/world/inventory/HeavymachinegunguiMenu`、`bread/client/gui/HeavymachinegunguiScreen`、`bread/network/HeavymachinegunguiButtonMessage`、`bread/procedures/Lightblocklogic1Procedure`、`MachinegunlogicProcedure` | 反编译 | 原样；菜单 `stillValid` 的距离按 `BreadHmgAim.muzzle` 那一套换算后的位置算（否则炮塔转远了界面会关） |
| `bread/client/particle/Heavymachinegunfireparticle{1,2}Particle` | 反编译 | 原样 |
| **`bread/block/BreadHmgFire`**（新，替代 `Heavy_machine_gun_fireProcedure`） | 照过程类改写 | 见下 |
| **`bread/block/BreadHmgAim`**（新，纯数学 + 一个取位姿的静态方法） | 新写 | 见下 |
| **`turret/TurretSignals`**（新） | 新写 | 见下 |

**`TurretSignals.powered(Level level, BlockPos pos)`**（服务端）
1. `level.hasNeighborSignal(pos)` 为真 → true（地面、船体上的原位红石，行为不变）。
2. 否则 `ring = TurretFrames.ringAt(level, pos)`；为 null → false。
3. 否则取 `part = ring.part()`（null → false），对 6 个方向的 `local = pos.relative(d) − TurretAssembler.pivot(ring.getBlockPos())`，读部件里那格的状态：是 `LeverBlock` 且 `POWERED` 为真 → true。只认拉杆，只认直接相邻。
- 只读，不改部件，不改座圈类。重机枪方块在自己的 `tick` 里每刻问一次（被炮塔载着时收不到邻格更新，所以必须轮询；方块已有定时 tick，没有就 `scheduleTick(pos, block, 1)` 自续，只在 `TurretFrames.live` 时续）。

**`BreadHmgAim`**
- `static Vec3[] pose(Level level, BlockPos pos, Direction facing)` → `{枪口世界坐标, 世界方向(单位向量)}`：
  1. 搭建系枪口 `m = 方块中心 + facing × 1.6 + 原过程类里的高度偏移`（数值照反编译结果，写成常量）；方向 `d = facing 的法向`。
  2. `m = TurretFrames.point(level, pos, m, 1.0F)`、`d = TurretFrames.direction(level, pos, d, 1.0F)`（不在炮塔上原样返回）。
  3. 在 VS 船上：照 `RcwsMountPose.worldPoint / worldLook` 把船坞坐标和方向换到世界（`VS2ReflectionHelper.shipyardPosToWorld / transformDirectionToWorld`）；不在船上原样。
- `static boolean carriedOrShip(Level, BlockPos)`：`TurretFrames.live(...)` 或该位置在 VS 船上 → Q4 用。
- 第 1 步的偏移和旋转写成纯函数 `static double[] muzzleBuilt(int fx, int fy, int fz)`，可离线测。

**`BreadHmgFire.fire(ServerLevel level, BlockPos pos, BlockState state, BlockEntity be)`**（服务端线程）
- 顺序与原过程类一致：判弹药 → 取 `BreadHmgAim.pose` → 扣一发 → 生成 `GunTurrettansheEntity`（位置 = 枪口世界坐标，`shoot(dir.x, dir.y, dir.z, 8.0F, 0.01F)`，伤害等参数照反编译）→ 三个声音在**枪口世界坐标**播放 → 粒子**不用 `/particle` 命令**，改 `level.sendParticles(...)` 在枪口世界坐标（同样的粒子、数量）→ `carriedOrShip` 为假时照原版放 `lightblock`，为真时跳过。
- 船在动时弹的初速加上船在枪口处的速度：`VsPhysics.pointVelocity(ship, 枪口世界坐标)` 每刻位移加到弹的 `deltaMovement`（不在船上不加）。
- 不吞异常；失败记 WARN 一次并返回 false。

**注册（只追加）**
- `bread/init/MianbaosModernwarfareModBlocks / Items / BlockEntities / Entities / EntityRenderers / Menus / Screens / Sounds / ParticleTypes / Particles`：各自在**末尾**追加上述 ID，path 与面包完全相同（`heavymachinegun`、`heavymachinegun_2`、…、`lightblock`、`gun_turrettanshe`、`machinegun_normal_ammunition`、`machinegun_normal_ammunitioncreate`、`heavymachinegungui`、两个声音、两个粒子）。不改已有行的顺序。
- `bread/init/BreadLegacyBlockEntityIds.PATHS` 追加 `heavymachinegun`、`heavymachinegun_2`、`heavymachinegun_3`（旧档方块实体，含物品栏）。
- `MianbaoMissingMappings`：**不用改**（同 path 自动映射方块 / 物品 / 实体 / 声音 / 粒子）；验收里核对。
- 创造栏：按 CTAB-1 现有规则自动归类（判定顺序不改）；进游戏看它们落在哪个小类，落得不对就在卡上报，不自己加规则。

**资源**：用 `tools/ai/bread_assets.py` 从 jar 抽 9 个方块 + `lightblock` 的方块状态 / 模型 / 贴图 / 战利品表、两个弹药物品、弹实体贴图、两个声音、两个粒子、菜单贴图、语言键（中英），改命名空间；来源记进 `docs/ai/evidence/bread-full/assets-manifest.csv`。三种重机枪的方块状态文件每个朝向加 `carried=false`，再加 `carried=true` → 新空模型 `block/heavymachinegun_carried.json`（只有 `particle`）。物品标签 `data/radaraddon/tags/items/machinegun_ammo.json`（2 个值，改命名空间）。`data/radaraddon/tags/blocks/turret_live.json` 末尾追加三种重机枪。

**网络**：`HeavymachinegunguiButtonMessage` 在 `bread/MianbaosModernwarfareMod` 里用 `addNetworkMessage` **追加在最后**；`bread_mw` 协议版本 `"1"` → `"2"`。主通道不碰。无新按键（原版没有；Q1 默认也不加），所以与 MANPADS / HUD 的按键无冲突；若用户把 Q1 改成"要按键"，停下来回卡，不自己选键位。

**存档**：方块实体 NBT 键照原版不改；`setTrigger` 不存档；无 SavedData。

**明确不做**：手持瞄准 / 俯仰；按键；车组机枪手；榴弹机炮、转管炮、面包自动炮塔（`gun_turret` 实体）；`takeaseat` 座位；弹道改写；`GunTurrettansheEntity` 命中炮塔方块的装甲结算（它是箭类，按原版）。

## 4 验收（不许删改；要改先在卡上申请）
**离线**（新增 `tools/ai/bread/test_bread_hmg.sh`，纯 JDK，带 `--mutate`）
1. `BreadHmgAim.muzzleBuilt`：四个水平朝向，枪口在方块中心沿朝向 1.6、高度等于反编译常量；变异（朝向符号反、漏高度偏移）被抓。
2. `python3 tools/ai/workspace.py check` 通过；`python -I tools/ai/bread_inventory.py` 重跑后，本卡涉及的 csv 行（9 方块、11 物品、3 方块实体、1 实体、1 菜单、2 声音、2 粒子、1 标签）全部 `ported`。

**本机编译**：`compileJava` 通过；`reobfJar --offline`（含 sealCores）通过。贴命令和结尾输出。

**Grok 实机，逐项截图 + 一句日志**（存 `docs/ai/tasks/evidence/bread-hmg/`）
3. 地面：枪架 + 重机枪（三种各一），界面装弹，给红石 → 连射，弹飞出、有声音和粒子、枪口闪光方块出现后消失；断红石停火；弹药打空自动停。
4. 界面：打开、放入非机枪弹被拒、按钮有反应（`bread_mw` 协议 2，客户端服务端都是新版时能进服）。
5. 炮塔（地面座圈）：重机枪 + 紧挨着的拉杆胶进炮塔 → 激活 → 原位不再画重机枪（只有炮塔上那一份）→ 拉下拉杆连射 → `/radar_turret` 转到 90°，弹朝新方向飞、枪口位置跟着转（截图里弹迹起点在炮塔上的枪口）→ 拉回拉杆停火。
6. 炮塔在 VS 船上：船倾斜 / 行驶时同 5；弹从枪口出，不从船坞坐标出（日志打出枪口世界坐标，y 在世界高度范围内）；**枪口前没有多出发光方块**；收起后炮塔方块与激活前逐格相同。
7. 激活期间右键炮塔上的重机枪能打开界面并装弹；炮塔转到背面后界面不自动关。
8. 收起再激活、存档重进：弹药数不变，不刷不丢。
9. 旧档：用面包 2.7.0 建的存档（放过重机枪、里面有弹）换成本模组打开 → 方块在、朝向对、弹药在；日志里没有这几个 ID 的 missing 警告。没有旧档就按总卡的办法造一个并写明。
10. 重机枪占位格被炮打掉 → 真方块同时消失、里面的弹药掉出来（不殉爆也行，照实写现象）。
11. 不退化：炮塔容器全套（`tools/ai/turret/realgame`，基线 162 过 0 败）由炮塔会话在合线前代跑一次；Grok 只需保证没改 `turret/` 里除 `TurretSignals` 以外的文件。

## 5 自检（交付前逐条勾）
- [ ] 已推送，提交号：
- [ ] `compileJava` / `reobfJar --offline` 通过（贴输出）
- [ ] 离线测试通过数；变异全杀
- [ ] 实机 3–10 每条有截图和日志；没做到的照实写"没做 / 失败"
- [ ] 无吞异常；无新增静态状态（有则停服清）
- [ ] `bread_mw` 协议 1 → 2，消息只追加在末尾；主通道包数未变（`workspace.py context` 的 `main_protocol` 前后一致）
- [ ] 注册只追加；`BreadLegacyBlockEntityIds` +3；`turret_live` +3；语言文件只追加
- [ ] 与整合线冲突文件（`git merge-tree --write-tree origin/integrate-20261014 HEAD`）
- [ ] 反编译器版本、jar SHA256、每个搬入类的来源类名写进第 6 段

## 6 结果（执行者填）

## 7 风险与未知
- 第 2 段的面包事实来自 `javap`，**没有读反编译源码**：偏移常数的具体含义、`tick` 的周期、红石判断的写法、`Lightblocklogic1Procedure` 到底做什么，都要执行者反编译后核对；与本卡不符时照反编译结果做，并在第 6 段写明差异。
- `TurretSignals` 读部件里的拉杆状态：拉杆在构件里被点后 `POWERED` 会不会同步到服务端的 `getBlocks()`，按 P1 的验收（"拉杆照常用"）应当会，没有专门验过服务端读值。验收 5 就是验证；不行就停下来回卡（备选：重机枪的界面里加一个"连射"开关，走已有的按钮包）。
- 被炮塔载着的方块收不到邻格更新，只能轮询；每把枪每刻读 6 个格，量很小。
- `GunTurrettansheEntity` 是箭类：打在炮塔占位格上按原版箭处理，不走 `TurretHits` 的装甲结算。
- 界面距离检查改用换算后的位置，改错会出现"打不开 / 立即关"；验收 7 覆盖。
- 三种型号的差别（射速、伤害、模型）没有逐个核对，执行者反编译三个类对比后写进第 6 段；若 `_2` / `_3` 的开火走的是别的过程类，照它们各自的过程类改写，仍汇到 `BreadHmgFire`（加参数），不另起一套。
- 手动瞄准、车组机枪手是用户大概率会接着要的东西（Q2、Q3），本卡的 `BreadHmgAim.pose` 和 `setTrigger` 是为它们留的口子。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
