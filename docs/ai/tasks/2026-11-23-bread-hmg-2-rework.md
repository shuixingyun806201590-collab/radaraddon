# BREAD-HMG-2 重机枪返修：子弹能打坏东西、长得像子弹、开火和命中有观感

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。
> 第 0 段拍板题用户没改时按默认做。只返修 [BREAD-HMG](2026-11-20-bread-hmg-turret.md) 已合入的实现，不重写上机 / 座位 / 换弹逻辑。

- 状态：草稿（Q1、Q5 用户 11-23 已答；Q2–Q4 按默认）
- 来源：用户 11-23："Grok 写的重机枪一堆 bug，效果也不行"，新开卡重做；证据是用户 11-20 实机日志 / 截图（整合会话提取）
- 执行：Opus 会话（云端）；允许替代：无
- 准入：能推送 GitHub；能跑离线测试和炮塔容器台（`tools/ai/turret/realgame`）。**进不了整合包**，实机项留给部署后本机验
- 审查：炮塔会话（写卡人，不是执行者），只审高风险：第 3.1、3.2 段和旧 ID 映射
- 基线：`integrate-20261014@d2c6f5649`｜分支名：`fix/bread-hmg-2`
- 部署：本卡不部署；合线后由 Grok 构建部署，并做第 4 段"本机实机"
- 相关技术卡：[TK-022](../../../工作经验/tech/TK-022-turret-ring.md)
- 不许碰：主通道协议与包编号；`BreadMissileVsSafety`、`MunitionAirburst`、`RwrScan`、`MissileGuidanceSystem` 等按名字认弹药的共享类（一行都不改）；`turret/*`、`crew/*`；`destruction/*`、`sfx/hit/*`、`rcws/*` 只调用不修改；已有 Registry ID 只追加（下面写明的一处改名除外）
- 要动的共享文件（开工前向整合会话登记）：`bread/init/MianbaosModernwarfareMod{Entities,EntityRenderers,Models,Sounds,ParticleTypes,Particles}.java`、`bread/MianbaoMissingMappings.java`、`assets/radaraddon/sounds.json`、两个语言文件、`data/radaraddon/tags/entity_types/no_effect_by_aps.json`

## 0 拍板题（不答按默认做）
| # | 问题 | 默认 |
|---|---|---|
| Q1 | 观感做到哪一档 | **用户 11-23 已定：B 档。** A＝只还原面包原样（原子弹模型、原枪口粒子、原命中音和小爆烟）。B＝A + 子弹全亮当曳光 + 命中走现有命中音效 / 弹痕火花（SFX-HIT / VFX-HIT，按材质）+ 近失呼啸 + 抛壳粒子 + 操作者轻微震屏。C＝B + 连射枪管冒烟 + 枪口客户端动态光。C 的两项没有现成做法，另卡。 |
| Q2 | 能打坏哪些方块（**随 11-23 改题作废**：改发 CBC 弹后破坏力由 CBC 决定） | 和遥控武器站机枪一样：硬度 ≤ 2.0（木板、玻璃、羊毛一类）一发拆掉；更硬的只出命中效果。注意这个门槛下石砖（1.5）、圆石（2.0）也会被拆，和遥控武器站现状一样；想让石头类不被机枪拆，改这一题。三种枪同一门槛。 |
| Q3 | 子弹的注册名 | 改名 `bread_hmg_bullet`（旧名带 `tanshe`，全模组十几处按名字把它认成导弹）；旧档里的两个旧名映射过来。不改名就得改那十几个共享类，不选。 |
| Q4 | 震屏 | 只给坐在枪上的人：每发强度 0.12、2 刻；红石模式不震。 |
| Q5 | 用户整合包里还装着原版面包 jar | **用户 11-23：已经拿掉了。** 验收前仍确认 mods 里没有原版 jar。两个都在时同一把枪注册两份，看到的可能是原版那份，结论不可信。 |

> **用户 11-23 看演示后改题（执行者记录）**：①子弹改为直接发射 **CBC 机炮弹实体**（选 B：`createbigcannons:ap_autocannon`，无则 `machine_gun_bullet`），飞行 / 伤害 / 穿透 / 拆块 / 曳光全按 CBC，写法照 GP-1 `rcws/GunPodCbc`：发射前沿射线查本船船体，挡着就不发、不扣弹；子弹记射手与本船号。3.1 的自有子弹 `BreadHmgBulletEntity` 不再发射，只留注册与旧档映射。验收 5、7 原文针对自有子弹（容器仍照跑、仍过），对 CBC 弹的对应项见第 6 段"B 档改题后"。②弹壳改为立体（黄铜小盒、翻滚、落地弹跳、躺约 3–4 秒）。

## 1 目标与玩家可见结果
重机枪打 VS 船和地面的木板 / 玻璃能打穿，不打本船和自己所在的炮塔；飞的是面包的子弹模型，不是箭；开火只有面包的枪口火光，命中有声音、火花、弹痕；坐在枪上连射有抛壳和轻微震屏。

## 2 已证事实
- **被当成导弹**：`BreadMissileVsSafety.java:321`、`:1364` 和 `combat/MunitionAirburst.java:267` 都是"类名或注册名含 `tanshe` 就算弹药"。`GunTurrettansheEntity` / `gun_turrettanshe` 两头都中，于是日志出现 `ignore_hit:launch_guard(age=2)`、`own_hull`、`bomb_gate:shot_down_airburst`。同样按名字判的还有 `RwrScan`、`MissileGuidanceSystem`、`ChaseableMunitions`、`EcsThreatClassifier` 等。
- **不伤方块**：它是 `AbstractArrow`，命中方块只是插上去。现成的小口径拆方块在 `rcws/RcwsGuns.java:99` `chipSoft`：硬度 0..2.0 → `WeaponDestructionService.damageCell(level, pos, 10, true)`。派单里说的 "BAL-2 / DestructionBreaker" 实际入口就是这一个调用。
- **画成箭**：`bread/client/renderer/GunTurrettansheRenderer.java` 用 `ArrowRenderer` 和原版箭贴图。
- **开火混了原版粒子**：`bread/block/BreadHmgFire.java:63-64` 的 `POOF`、`FLAME`。面包原开火过程里没有原版粒子。
- **面包原子弹**（`origin/vendor/mianbao-2.7.0` 的 jar，SHA256 `1642fbd6…`，`javap` 读出）：
  - 模型 `Model子弹实体`，32×32：骨 `texOffs(8,0)` 盒 `(-1,-1,-13, 2,2,2)`，偏移 `(0,23,-8)`；子骨 `cube_r1` `texOffs(0,0)` 盒 `(-1,-20,-1, 2,20,2)`，旋转 `(-1.5708, 0, 3.1416)`。贴图 `textures/entities/zi_dan_shi_ti_.png`。
  - 渲染：`entityCutout`；朝向取速度（`atan2(x,z)`、`atan2(y,水平)`），没速度用实体角；绕模型中心转 `YP(180+yaw)`、`XP(pitch)`，再 `scale(-1,-1,1)`、`translate(0,-1.501,0)`；光照两路都不低于 15。
  - 命中方块：播 `machine_gun_explode`（文件 `ji_qiang_ming_zhong_.ogg`）、一个原版 `EXPLOSION` 烟、按概率打碎玻璃 / 木 / 植物、自毁。命中生物：同样的声音和烟，自毁。飞行中：`bullet_flyby` 声；另有强制加载区块，不搬。
  - 三型枪尾有 `castingparticle`（抛壳），上一卡没搬。
- 现成可复用：命中音效 / 视觉 `sfx/hit/HitSfxService.report(...)`，用法照 `campaign/soldier/SoldierFire.java:189-197`（命中）和 `:210-212`（近失呼啸）；震屏 `network/ScreenShakePacket(强度, 刻数)` 是主通道**已有**的包，用法照 `cannon/CannonRecoilSystem.java:148`。
- 上一卡自己写明没验的：俯仰符号（"没进游戏对过"）、换弹没声音、座位不跟瞄准角绕枪、实机 5–16 和视频全没做。
- `bread_mw` 协议现在是 `"2"`（`bread/MianbaosModernwarfareMod.java:63`）。`tools/ai/bread/test_bread_hmg.sh` 里的模型检查要 Windows 上的 jar 路径，云端跑不了这一项。

## 3 设计（定死）
### 3.1 子弹换成自己的类，不再像导弹（高风险，要审）
- 删 `bread/entity/GunTurrettansheEntity`、`bread/client/renderer/GunTurrettansheRenderer`。
- 新顶层类 `bread/entity/BreadHmgBulletEntity extends AbstractArrow`，注册名 `bread_hmg_bullet`（128 格跟踪、每刻更新、收速度更新、0.5×0.5）。类名和注册名里不许出现 `BreadHmgBulletRules.namedLikeMunition` 列的任何词。
- 新纯类 `bread/entity/BreadHmgBulletRules`（不引 Minecraft，离线可测）：
  ```java
  static final int LIFE_TICKS = 150; static final float SOFT_HARDNESS = 2.0F;
  static boolean namedLikeMunition(String lower);   // missile rocket tanshe agm cruise jdam bomb torpedo nuke nuclear guided antitank antiair arm penetrat shell warhead
  static boolean passesOwnHull(long launchShip, long hitShip) { return launchShip != 0L && launchShip == hitShip; }
  static boolean chips(float hardness) { return hardness >= 0.0F && hardness <= SOFT_HARDNESS; }
  static boolean expired(int age) { return age > LIFE_TICKS; }
  ```
- 实体：无重力；`launchedFrom(long shipId, Vec3 muzzle)` 记发射船和枪口，存档键 `radaraddon_hmg_ship`、`radaraddon_hmg_x/y/z`（新键）。`tick`：过期或插在地上就 `discard`。
- `onHitBlock`：命中格属于发射船（`VS2ReflectionHelper.getShipManagingPos` → `VsPhysics.shipId`）且 `passesOwnHull` → **直接返回，不调 `super`**，子弹继续飞。否则：命中反馈（3.3）→ `chips(硬度)` 为真就 `WeaponDestructionService.damageCell(level, pos, 10, true)` → `discard`。只读已加载的格；先 `isLiveMinecraftLevel`。
- `onHitEntity`：`super`（原版箭伤害，基础伤害 × 速度，和面包一致）→ 命中反馈 → `discard`。发射者本人和骑着同一把枪的人不打。
- 炮塔自身：枪在激活的炮塔上时，炮塔占位格属于发射船（或地面座圈），子弹出膛前 2 刻不结算与枪口 2 格内方块的碰撞（照 `chipSoft` 的 `< 2.25` 近距保护）。不 pin、不改坐标。
- `BreadHmgFire`：改用新实体并调 `launchedFrom(VsPhysics.shipId(ship), pose[0])`；地面发射 `shipId = 0`。
- 旧档：`MianbaoMissingMappings` 把 `mianbaos_modernwarfare:gun_turrettanshe` 和 `radaraddon:gun_turrettanshe` 两个实体名都映射到 `bread_hmg_bullet`。语言键、`no_effect_by_aps.json` 追加新名，旧行留着。

### 3.2 模型和渲染（要审朝向）
- 新 `bread/client/model/ModelBreadHmgBullet`（顶层类，`LAYER_LOCATION = radaraddon:model_zi_dan_shi_ti / main`，`createBodyLayer` 照第 2 段的数），在 `MianbaosModernwarfareModModels` 追加注册。
- 新 `bread/client/renderer/BreadHmgBulletRenderer`：变换顺序照第 2 段；Q1 取 B 时光照用全亮（当曳光）。贴图从 vendor jar 拷到 `assets/radaraddon/textures/entities/zi_dan_shi_ti_.png`。
- 自有 buffer 规则不涉及（走实体渲染器）。

### 3.3 开火和命中观感（Q1 默认 B）
- 开火（`BreadHmgFire`）：删 `POOF`、`FLAME` 两行；枪口只留 `heavymachinegunfireparticle_1/2`；三声开火音不变。
- 抛壳：搬面包 `castingparticle`（粒子类型 + 客户端粒子类 + json + 贴图，全部追加注册），每发在枪身右侧出一个，方向经 `BreadHmgAim` 的同一套换算，炮塔和船上位置才对。
- 命中反馈，新顶层类 `bread/entity/BreadHmgBulletFx`（服务端）：播 `machine_gun_explode`（`MianbaosModernwarfareModSounds` 追加，`sounds.json` 追加，ogg 从 jar 拷）；调 `HitSfxService.report`，写法照 `SoldierFire.java:189-197`（口径 `SMALL`；钢 → `NONPEN`，其它 → `SURFACE`）。**不再放原版 `EXPLOSION` 烟**（和弹痕火花重复；Q1 选 A 时才放）。
- 近失：子弹每 4 刻查一次 6 格内的玩家（不含操作者），有就报一次 `FLYBY_SUPER`，每发最多一次（照 `SoldierFire.java:210-212`）。
- 震屏（Q4）：`BreadHmgFire` 成功开火且有操作者时 `RadarAddonNetwork.sendToClient(operator, new ScreenShakePacket(0.12F, 2))`。用已有包，不加包。
- 换弹声：没有合适的已移植声音，仍不播，写进结果。
- 上一卡没对过的俯仰符号：容器里验（验收 6），反了只改 `BreadHmgRenderer` 那一处。

### 3.4 网络、注册、存档
- 本卡**默认不加包、不改包字段**，`bread_mw` 保持 `"2"`。如果实现中不得不加 / 改 `bread_mw` 的包：协议升 `"3"`，新包在 `LOWEST` 追加在末尾，并在结果里写明。主通道一律不动。
- 实体类型换名意味着客户端和服务端必须同一份 jar。
- 新增注册只追加：1 实体、1 模型层、1 声音、1 粒子。方块实体存档键不动。
- 事件 / tick / 渲染 / 网络用到的数据类型全部顶层类；失败只 WARN 一次并返回，不吞异常代替修复。

### 明确不做
车组 NPC 机枪手；座位绕枪转；C 档两项；强制加载区块；改按名字认弹药的共享类；枪身细分枪管动画。

## 4 验收（不许删改；要改先在卡上申请）
**离线**（新增 `tools/ai/bread/test_bread_hmg_bullet.sh`，纯 JDK，带 `--mutate`）
1. `BreadHmgBulletRules`：`chips` 在 −1 / 0 / 2.0 / 2.01 处为 假 / 真 / 真 / 假；`passesOwnHull(0,0)` 假、`(7,7)` 真、`(7,8)` 假；`expired(150)` 假、`(151)` 真。
2. 读源码断言：`BreadHmgBulletEntity` 的类名、`bread_hmg_bullet` 都让 `namedLikeMunition` 返回假；`gun_turrettanshe` 返回真（证明旧名确实会中）。`BreadHmgFire.java` 里没有 `ParticleTypes.POOF` / `FLAME`；仓库里不再有 `GunTurrettanshe` 类。
3. 变异 ≥ 6 全杀：门槛改成 20、去掉负硬度判断、本船不放行、地面弹（船号 0）被当本船放行、寿命不过期、注册名改回带 `tanshe`。
4. `python3 tools/ai/check_model_textures.py heavymachinegun` 输出 ok；`python3 tools/ai/workspace.py check` 没有本卡引入的失败；原 `test_bread_hmg.sh` 的 Java 部分仍过。

**容器台**（执行者做；真实体 + 真模型 + 真渲染器进测试模组，破坏服务可用替身并写明；日志 + 截图存 `docs/ai/tasks/evidence/bread-hmg-2/`）
5. （**随 11-23 改题改写**：针对自有子弹，容器仍照跑；CBC 弹的对应项见第 6 段）地面：子弹打木板、玻璃 → 方块没了且走的是 `damageCell`；打铁块（硬度 5.0）→ 方块还在（写卡人 11-23 更正：原文写的是石砖，石砖硬度 1.5，按 Q2 的门槛本来就会被拆，例子举错了；门槛没变）；三发子弹都已消失。
6. 慢速子弹截图两张（平飞、斜上飞）：是面包的子弹模型，弹头朝飞行方向，不是箭、不是紫黑。枪身俯仰方向与瞄准一致的截图一张。
7. 静止的 VS 船上放一块木板：船外打来的子弹 → 木板没了，被破坏的是船坞里的那一格；带本船船号的子弹 → 穿过去，木板还在，没有任何格被破坏。
8. 打一只生物 → 掉血，子弹消失。
9. 炮塔容器全套不退化（基线 162 过 0 败）。

**本机实机**（合线部署后 Grok 做，先按 Q5 拿掉原版面包 jar；每项截图 + 一句日志；执行者报告里这一组一律写"运行待验"）
10. 激活炮塔随转：重机枪胶进炮塔并激活，画面里只有一把枪；`/radar_turret` 转 90°，枪、人、射向都跟着转。
11. 上机射击：右键坐上，枪跟视线转并在限位停住；左键连射，有枪口火光、抛壳、后坐、轻微震屏；右键放大；R 换弹。**录 10 秒视频**。
12. 红石连射：给信号沿搭建朝向连射，断信号停；有人上机时红石无效。
13. 生存扣弹：生存模式红石每发扣 1 个机枪子弹；上机时弹链每发减 1，R 从枪里再从背包取弹；打空自动停。创造机枪子弹不减。
14. （**随 11-23 改题改写**：装甲钢表现按 CBC 实际，不再是"只有火花"）打别的船：木板 / 玻璃结构被打穿，装甲钢只有火花和弹痕；日志里这发子弹**没有** `launch_guard`、`own_hull`、`shot_down_airburst`。
15. 不打本船：在行驶并倾斜的 VS 船的炮塔上朝各方向扫射，包括压到最低俯角扫过自己甲板 → 本船和炮塔一格不少。
16. 旧档：用上一版放过枪、天上有子弹时保存的档打开，没有 `gun_turrettanshe` 的 missing 警告。
17. 专用服：旁观者看到子弹模型、听到开火和命中声；被近失的人听到呼啸。

## 5 自检（交付前逐条勾）
- [x] 已推送：`origin/feat/bread-hmg-2`（见分支末提交；已 rebase 到 integrate@9c22bc1f 并合入卡更正 1e04cb0c）；分支名照派单用 `feat/` 而非卡头 `fix/`
- [x] 离线 1–4 输出贴在第 6 段；容器 5–9 的日志和截图已入库（`docs/ai/tasks/evidence/bread-hmg-2/`）
- [x] 没改"不许碰"里的任何文件（对 `3d62b247b`：26 文件 +678/−62，无 turret/crew/destruction/sfx/rcws/按名字认弹药的共享类/主通道）
- [x] 注册只追加（另按卡删 `gun_turrettanshe` 一行）；`bread_mw` 仍为 `"2"`，未加包
- [x] 报告分三栏（见第 6 段）
- [x] `git merge-tree --write-tree origin/integrate-20261014 HEAD` 无冲突（integrate@9c22bc1f）
- [x] 云端编不了整模组：只编了容器台列出的类（下方），替身见 `tools/ai/bread/realgame/README.md`

## 6 结果（执行者填）
执行：Opus 云端会话 session_01AcTM7RqZomhEzJeRd8uaqi，2026-11-23。

**改了什么**：删 `GunTurrettansheEntity/Renderer`；新 `bread/entity/BreadHmgBulletEntity|Rules|Fx`、`bread/client/model/ModelBreadHmgBullet`、`bread/client/renderer/BreadHmgBulletRenderer`、`bread/client/particle/CastingparticleParticle`；`BreadHmgFire` 改用新弹（`launchedFrom`/`setGun`/射手为 owner）、删 POOF/FLAME、每发抛壳、上机震屏；`BreadHmgRules.ejectBuilt`（抛壳位置/速度，搭建坐标系，经 `BreadHmgAim` 同一套换算）；`MianbaoMissingMappings` 两个命名空间的 `gun_turrettanshe` → `bread_hmg_bullet`；注册加 1 实体（Entities 里在原 `gun_turrettanshe` 处原位替换，非尾部追加；Forge 按名同步，无影响）、1 模型层、1 声音 `machine_gun_explode`、1 粒子 `castingparticle`；资源追加 ogg/粒子贴图/json，子弹贴图仓库里已有（与 jar 逐字节相同）；语言键、`no_effect_by_aps.json` 追加。近距保护用 chipSoft 的 dist² < 2.25、出膛 ≤ 2 刻，距离取命中点到枪口。客户端 `onHitBlock` 直接返回（审查 11-23：客户端不知发射船，不让它插地停住；由服务端同步与 discard）。渲染第一步 `translate(0, pivotY, 0)`（只平移 y）是 jar 字节码原样（`fconst_0, pivotY, fconst_0`），不是全量中心平移。

**编译通过**（容器台 javac，官方名 MC 1.20.1 + Forge 47.2.0 + VS 2.3.0-beta.10，无错误）：上述新类 + `BreadHmgFire/Aim/Rules/Gun`、`HeavymachinegunBlockEntity`、`BreadHmgRenderer/Anim`、`BreadHmgSeatEntity`、两种火光粒子、`sfx/hit` 枚举与 `HitSfxProbe/Rules/Layer/Outcome`。**未编**：整模组（init 注册类、`MianbaoMissingMappings` 只做了源码断言），等 Grok 本机 `compileJava`/`reobfJar`。

**运行已验（容器）**
- 离线：`test_bread_hmg_bullet.sh` → `ok`；`--mutate` 9 个全杀（门槛 20、去负硬度、本船不放行、船号 0 放行、寿命不过期、注册名带 tanshe、Fire 加回 POOF、去掉近距保护的刻数、旧名映射改错）；原 `test_bread_hmg.sh` Java 部分 `ok`（模型检查要 Windows jar 路径，未跑）；`check_model_textures.py heavymachinegun` → `model textures: ok`；`workspace.py check` → PASS。
- 容器台 `tools/ai/bread/realgame`：`HMG_TEST done: 23 pass, 0 fail`（`hmg-test.log`）。5：木板、玻璃经 `damageCell(10, true)` 没了，铁块（按 1e04cb0c 更正）还在且无 `damageCell`，三发都消失，每发一条命中音效报告。6：`hmg-6a-flat`、`hmg-6b-up` 是面包子弹模型、红色弹头朝飞行方向；`hmg-6c-gun-pitch-up30` 枪管向上偏北，同枪实发速度 (0, 4.06, −6.89) 同向——俯仰符号一致，`BreadHmgRenderer` 未改。7：船坞木板，本船船号子弹穿过（木板在、无 `damageCell`），船外子弹打掉的是船坞格。8：铁傀儡 100 → 76，子弹消失。另：近失每发 1 次 FLYBY_SUPER、150 刻寿命到期消失、红石扣 1 发且不震屏、上机发 `ScreenShakePacket(0.12, 2)` 给射手、子弹归射手。9：炮塔容器全套 `162 pass, 0 fail`（`turret-test-baseline.log`，rebase 后本分支重跑）。破坏服务、`HitSfxService`、网络为替身。

**运行待验**：10–17 全部（本机实机，部署后 Grok 做）；换弹仍无声音（无合适已移植音效）。

## 7 风险与未知
- 云端没有完整 Gradle 构建，整模组 `compileJava` / `reobfJar` 要等 Grok 本机；新类引用的 `HitSfxService.report` 签名以源码为准，容器台里可能只能用替身。
- 本船放行靠"命中格属于发射船"。枪在地面座圈的炮塔上时没有船号，靠出膛 2 刻 / 2 格的近距保护，俯角很低时可能打到自己炮塔的远端，验收 15 的地面版照实写。
- 子弹每刻飞 8 格，原版箭的逐刻射线对薄的 VS 船体是否漏判没验过；验收 7、14 覆盖，漏了就回卡，不许自行改成 pin 或瞬移。
- `ApsInterceptorGuidance` 等按类型（不按名字）判威胁的地方没逐个看；标签 `no_effect_by_aps` 已追加新名。
- "一堆 bug" 里用户没逐条列的部分，本卡只覆盖已有证据的 1–5 项；10–17 实机时新发现的问题记在第 6 段，不在本卡里顺手改。
- 写卡人曾按撤回的派单做过 3.1 / 3.2 的一版（没推送，离线 6 个变异全杀，四个新类单独编过），所以这两段的常量是实测过的，不是推测。

- 11-23 审查记录（不改）：放行本船的那一刻，同一刻剩余路程（≤ 8 格）里本船板后面的方块 / 实体不结算；枪坐标不存档，读档后在途子弹（≤ 150 刻）可能打到该枪座位上的人。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）

审查者：炮塔会话（写卡人），2026-11-23，范围按卡头只审 3.1 / 3.2 / 旧 ID 映射，读码 + 看证据图，未自行编译或实跑。结论：**修后合**。
- 通过：子弹类名与注册名不含任何弹药词；本船放行不调 super、顺序在 isLive / isLoaded 之后；软方块走 `WeaponDestructionService.damageCell`；两个命名空间的 `gun_turrettanshe` 都映射到 `bread_hmg_bullet`；模型数值与 jar 一致。证据图 hmg-6a / 6b：是面包子弹模型，红色弹头一端朝前，不是箭、不紫黑；6c：枪身上仰与弹道一致。
- 待修 1（小，合并前改）：`BreadHmgBulletEntity.onHitBlock` 在客户端仍走 `super.onHitBlock`。客户端没有发射船号，子弹穿本船 / 枪口近距保护时会被客户端置为插地并清速度，画面卡一下。客户端应直接返回，由服务端同步和销毁。@40b24ee6 未改。
- 验收 5 的石砖项失败是卡的例子写错（石砖硬度 1.5 低于门槛），写卡人已更正为铁块，门槛不变；换块重跑后才算过。
- 记录：放行本船的那一刻，同一刻剩余路程不再结算（8 格 / 刻）；`gun` 坐标不存档。两项可接受。
- 未审：3.3 观感（命中音效 / 近失 / 抛壳 / 震屏）、整模组编译、本机实机 10–17——均为运行待验。

执行者补记（f972f507）：待修 1 已改（客户端 `onHitBlock` 开头直接返回）；验收 5 换铁块重跑，容器台 23 过 0 败；炮塔全套 162/0。

**终审**（炮塔会话结论，执行者代贴原文）：
审查者：炮塔会话（写卡人），2026-11-23，@f972f507。范围按卡头：3.1 / 3.2 / 旧 ID 映射；读码 + 看证据图，未自行编译或实跑。结论：**通过，可合**。
- 3.1：子弹类名、注册名不含弹药词；本船放行不调 super，顺序在 isLive / isLoaded 之后；软方块走 `WeaponDestructionService.damageCell`；客户端不结算方块命中（首轮待修项已改）。
- 3.2：模型数值与 jar 一致；渲染首步 `translate(0,pivotY,0)` 经执行者核字节码为 jar 原样。证据图 hmg-6a / 6b 为面包子弹模型、红弹头朝前；6c 枪身上仰与弹道一致。
- 旧 ID：两个命名空间的 `gun_turrettanshe` 均映射到 `bread_hmg_bullet`。
- 执行者报告：容器台 23 过 0 败、炮塔全套 162 过 0 败（未复跑，采信）。
- 未审 / 运行待验：3.3 观感、整模组 compileJava / reobfJar、本机实机 10–17 与 10 秒视频。

执行者补记（用户看演示后指出，11-23）：①`BreadHmgRenderer` 偏航符号反了（`180 − facing + yaw`，开火用 `facing + yaw`），枪一偏航画出的枪管就和弹道反向——上一卡遗留，验收 6 只截了偏航 0 没暴露；改为 `BreadHmgRules.renderFace = 180 − facing − yaw`。②枪口原来绕方块底心转、模型绕枪身支点转，加上①火光离开枪口；改为取模型枪管尖（z = −16 px，x 8、y 8.5 px）绕渲染同一支点 `BreadHmgRules.PIVOT` 转（三型枪各自支点），抛壳同理；火光去掉 +0.1 抬高。③子弹出膛前两刻不画（插值从枪口画起时 1.25 格长的弹体正好横在枪管上，像"射出一根铅笔芯"）。`HmgOffline` 原"枪口绕底心"断言换成"画出的枪管轴 ∥ 开火方向（三型枪 × 四朝向 × 四角度）"，加变异 9（偏航符号反）被杀。容器台仍 23/0。
另：面包原版开火（javap `Heavy_machine_gun_fireProcedure`）就是火光粒子 + 三声 + 同一个子弹实体 8 格/刻，子弹模型即原版那根；演示片换成全程真速。
**B 档改题后**（用户 11-23）：新顶层类 `bread/block/BreadHmgCbcRound`（发 CBC `ap_autocannon`，8 格/刻、散布 0.4、寿命 100 刻、开曳光、射手为 owner、`radaraddon_host_ship` 记本船；本船船体在射线上 → `BLOCKED`，`BreadHmgFire` 返回 false 且不扣弹）；`BreadHmgRules.exitDistance`（纯函数）；`CastingparticleParticle` 改为六面立体盒（粒子图集内画，无自有 buffer），新贴图 `textures/particle/hmg_casing.png`，`particles/castingparticle.json` 改指向它（旧 png 留着）。容器台 `HMG_TEST done: 30 pass, 0 fail`：地面枪发出 `createbigcannons:ap_autocannon`、仰 30°/偏航 +30° 方向对、红石扣 1 发不震屏、上机震屏且子弹归射手、CBC 弹打穿 8 格外木板墙（`hmg-b-cbc-wall.png`）；静止 VS 船上枪正前 3 格本船木板 → 拒发、无弹、不扣弹，转 60° 后开火、扣 1 发、子弹带本船号、木板仍在。离线 `test_bread_hmg_bullet.sh` 变异 11/11 杀（新增：去掉拒发、先扣弹再发）。演示 `hmg-demo.mp4` 已换成 CBC 弹 + 立体弹壳。运行待验：CBC 弹打本船以外的船 / 炮塔、行驶中船上射击、专用服旁观者看到曳光。
执行者补记（0dd16d46）：另加容器演示片 `evidence/bread-hmg-2/hmg-demo.mp4`（无声，真枪扫射 + 慢动作子弹），不代替验收 11 的本机 10 秒视频。

**复核**（炮塔会话结论，执行者代贴原文）：
补（@1437be8e，用户 11-23 改题后复核；此前 @f972f507 的结论只对自有子弹 3.1 有效，发射路径已换）：
- `BreadHmgCbcRound` 与 `GunPodCbc` 同构：isLive 检查 → 本船 `hullInLine`（`WorldShipRayClip.clipShip` 只查发射船体素，线段取到船包围盒 +1.5 出口）→ 命中则 BLOCKED 不造弹；造弹后 setPos / shoot / 加船速（米每秒 ÷20）/ lifetime / tracer / owner / `radaraddon_host_ship`。不 pin、不改坐标，符合约束。
- `BreadHmgFire`：非 FIRED 一律 return false 且在扣弹之前，拒发不扣弹成立；音效、火光、抛壳、震屏都在 FIRED 之后。
- @7edf073e 的两处：枪身偏航改 `180 − facing − yaw` 并有"画出枪管轴 ∥ 开火方向"离线断言；枪口 / 抛壳取模型枪管尖绕渲染支点转——这改掉了上一卡 BREAD-HMG 验收 1 的"零角枪口 = 反编译常量"，写卡人同意（零角差约 0.05 格前后、0.13 格高，换来任意角度火光和弹都从画出的枪口出）。
- 需实机盯的三点（不阻塞合并，写进运行待验）：① 枪在**船上炮塔**里时，炮塔占位格是船上的真方块、不随炮塔转，转到某些方位射线会穿过占位格 → 被判 BLOCKED 不响；现在拒发没有任何提示，建议上机时给操作者一条节流的提示（如快捷栏"本船遮挡"），否则会被当成"枪坏了"。② 枪在**地面座圈炮塔**上时 ownShip = 0，没有本船检查，CBC 弹是否会打到自己炮塔的构件实体 / 占位格没验。③ 三种枪现在同用一种 CBC 弹，原来各自的 `gun.damage()` 不再生效，伤害和破坏力由 CBC 决定（会比"硬度 ≤ 2.0"强得多，卡 Q2 随改题作废）。
- 自有 `BreadHmgBulletEntity` 仅留注册和旧档映射，不再发射；其渲染 / 命中逻辑成为死路径，留着无害。
- 未审 / 运行待验：整模组 compileJava / reobfJar、本机实机 10–17 与 10 秒视频（其中 14"装甲钢只有火花"需按 CBC 实际表现改写）。

执行者补记：建议①已做——上机拒发时快捷栏提示"本船遮挡，无法射击"（每秒最多一次，语言键 `message.radaraddon.hmg_blocked_by_hull`）；②③列入运行待验。

