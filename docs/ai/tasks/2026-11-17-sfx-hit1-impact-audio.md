# SFX-HIT-1 实弹命中装甲音效：跳弹 / 击穿 / 未击穿 / 飞越 / 近失溅落

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：进行中（审查“修后可开工”，M1–M8 已改；用户 11-17“修就行”，免复审开工）
- 来源：用户 11-17 原话“做一下我们 mod 的实弹武器和 CBC 和其他 CBC 附属模组的实弹武器命中装甲的音效，主要是跳弹和击穿装甲的音效，还有炮弹飞越等等音效，且基本上要使用 GPT 给的网站拿取音效。”整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 派发。
- 执行：Claude Opus 5.5（`claude-opus-5-5`，本会话 SFX-HIT）；允许替代：无
- 准入：能推送 GitHub、能在容器里离线编译纯类并跑 python 台架；Forge 全量编译与部署归 Grok
- 审查：Claude Opus 5.5（`claude-opus-5-5`）审查子会话（用户 11-17：不用 Fable）；实际审查模型以第 8 段记录为准
- 基线：`origin/integrate-20261014@733533d63`｜分支：`feat/sfx-hit-1`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 编译部署，**双端同 jar**（新独立通道）
- 相关技术卡：[TK-013 CBC 大炮](../../../工作经验/tech/TK-013-cbc-cannons.md)、[TK-008 游戏尺度速度](../../../工作经验/tech/TK-008-game-scale-speeds.md)、[TK-017 容器真游戏](../../../工作经验/tech/TK-017-real-game-test-in-container.md)、[TK-012 本舰保护](../../../工作经验/tech/TK-012-own-ship-guard.md)；经验 [弹坐标](../../../工作经验/lessons/projectile-shipyard.md)、[碰炸](../../../工作经验/lessons/hull-contact-fuze.md)
- 不许碰：CBC 物理/穿深计算（只读结果）、Registry ID（只新增 SoundEvent）、NBT/SavedData、主通道 `radaraddon:main`（377，251 包）、ext 通道（13）、`NavalApImpact` 的判定逻辑、炮弹实体坐标（不 pin/discard）

## 1 目标与玩家可见结果
所有实弹（CBC 本体、CBCMS 等附属、我们自己的舰炮/RCWS/机炮/步兵/GV 坦克炮）打到方块或 VS 船时，按“结果 × 口径 × 材质 × 距离”放专门的声音：
- 跳弹：小/中/大口径各有金属“铛—啾”尾音；
- 击穿：金属撕裂 + 内部碎片；未击穿：闷响；
- 打到木/土/混凝土/水：对应材质命中声（=近失弹溅落、落地）；
- 炮弹/子弹从头顶掠过：亚音速“呜—”，超音速“啪”+ 呼啸；
- 每种都有近/中/远三层、≥3 个随机变体，音量随距离衰减，远处声音按声速延迟。

游戏里看：站在钢板墙后让 CBC 炮对墙打 AP（击穿/未击穿各一）、斜射打跳弹、对水面和土地打近失、站在弹道旁 5 格内听飞越；机炮连射不爆音、不卡顿。

## 2 已证事实（文件:行号）

### 2.1 素材来源与下载可行性（已实测）
- 入口：Steam 社区 The Bizarchivist Sound Project 帖 `steamcommunity.com/groups/bizarchivistsoundproject/discussions/2/2638497042767952957/`（记录于 `origin/art/cbc-light-lance-20261106:docs/ai/assets/post_scriptum_audio_sources.md`，提交 2ce5dac6a）。11-17 容器内 HTTP 200。
- 帖内共 21 个 MediaFire 链接；与先例一致选 **Squad 44 v2.2**（作者标注提取日 2025-06-25）：`mediafire.com/file/vm6tg1en369v94u/Squad_44_(v2.2)_Sound,_VO_&_Music.zip`，跳转到 `download942.mediafire.com/...`，**未被网络策略拦截**，直接下载成功。
- 压缩包：393,241,941 字节，sha256 `0422f52f8e4c55df2eafd8a7c19ee98ec8d5cdfe591c188573383f92b4f1f280`；14022 项，其中文件全部是 `.ogg`（11160 个），无可执行文件。放在会话草稿目录单独空目录，只用 python `zipfile` 解析，未执行任何内容。
- 版本核对：先例 `audio/naval-cannon-squad44:art/naval_audio/manifest.json` 记录的 8 个源文件 sha256 在本包内 **8/8 一致**。
- 素材格式：48 kHz 立体声 ogg（例 `Game/Audio/Impacts/Bullethits/30mm/AP/Concrete/impact_30mm_AP_concrete_01.ogg`），需转单声道。
- 现有音效响度（ffmpeg ebur128）：`naval_cannon_fire.ogg` −23.0 LUFS / 峰值 −3.0 dBFS；`naval_shell_explode_near.ogg` −20.3 LUFS / −3.0 dBFS。

### 2.2 CBC 本体（反编译 Modrinth `createbigcannons-5.8.2-mc.1.20.1-forge.jar`，sha256 `66455fe5…190c9e`，CFR 0.152；行号为 CFR 输出行号；整合包实际是 `5.8.3edited`，云端无该 jar，差异未核）
- `AbstractCannonProjectile.clipAndDamage`：每段射线 `calculateBlockPenetration(projCtx, state, blockHitResult)`（约 :308），结果 `ImpactResult.kinematics ∈ {PENETRATE, STOP, BOUNCE}`；BOUNCE 改速度反射（弹性 1.7），STOP 停弹。客户端也跑 `clipAndDamage`。
- `AbstractBigCannonProjectile.calculateBlockPenetration` :183–255：
  - :209 `outcome = surfaceImpact && canBounce && rand < bounceChance ? BOUNCE : (blockBroken && !isClientSide ? PENETRATE : STOP)` → **PENETRATE 只在服务端出现**，客户端结果不可信；BOUNCE 含随机数，两端不一致。
  - :224 服务端为每次命中排 `ClientboundPlayBlockHitEffectPacket(state, type, bounced, …)`；:251 `!blockBroken` 分支（STOP 或未破块的 BOUNCE）服务端在 spall 点播放方块破坏声（`SoundType.getBreakSound`）。
- `AbstractAutocannonProjectile.calculateBlockPenetration`：:208 结果只有 BOUNCE / STOP（机炮不出 PENETRATE，击穿与否看 STOP 前是否破块）。:132–158 **客户端**（`isClientSide && enableAutocannonFlybySounds`）给弹道 AABB 扩 3 格内玩家放 `autocannon_round_flyby` / `machine_gun_round_flyby`（r1 误写服务端，审查 8.1 更正）。
- `AbstractCannonProjectile.onImpactFluid`：入水，水面跳弹判定（`criticalAngle && buoyant && rand < chance`），服务端排 hit effect 包。
- 大口径飞越：`AbstractBigCannonProjectile` :119–133 客户端 `CBCClientCommon.playShellFlyingSoundOnClient(SHELL_FLYING)`，半径 `min(200, 位移×30)`，受客户端配置 `enableBigCannonFlybySounds` 控制。
- 客户端命中效果：`block_hit_effects/BlockHitEffect.playEffect` :88–95，最后 `sound.playSound(...)`（:95）放 CBC 的 impact/deflect 声（`projectile_impact` 实际是 `mortar_stone_explode`）。
- CBC 声音事件（`CBCSoundEvents` :36–56）：`shell_flying`、`autocannon_round_flyby`、`machine_gun_round_flyby`、`projectile_impact`、`projectile_splash` 等；**没有跳弹/击穿专门声**。

### 2.3 CBC 附属模组
- 构建依赖：`build.gradle:329` CBC `5.8.3edited`（implementation），`:335` `cbcmoreshells-0.2.23.jar`（compileOnly）。仓库无 `libs/`，云端没有这两个 jar。
- CBCMS（CBC Military Supplement，modid `cbcmoreshells`）公开版只有 Modrinth 0.1.0（`cbcmoreshells-0.1.0.jar`）：`ShellessFuzedBigCannonProjectile`、`ShellessInertBigCannonProjectile` 继承 `AbstractBigCannonProjectile`；`AbstractCannonTorpedoProjectile` 继承 `AbstractCannonProjectile`（自带 `calculateBlockPenetration`）；我们源码还引用 0.2.23 的 `munitions.dual_cannon.AbstractDualCannonProjectile`（父类未核）。
- CBC Nukes 等其他附属：源码 `isLoaded` 只出现 `createbigcannons`、`cbcmoreshells`；整合包实际模组列表云端无，**未核**（见第 7 段）。

### 2.4 本模组命中入口（前缀 `src/main/java/com/yourname/radaraddon/`）
| 武器 | 命中点 | 侧 | 已有数据 / 结果 | 现有声音 |
|---|---|---|---|---|
| 任意 CBC 大炮弹（CBC、CBCMS、GV 坦克 `createbigcannons:ap_shot` 经 `ai/ground/gun/GroundGunLoader.java:29`、我们的舰炮 HE） | `mixin/cbc/MixinAbstractBigCannonProjectile.java` HEAD :43（可取消）/ RETURN :125 | 两端，逻辑看 `!isClientSide` | `cir.getReturnValue().kinematics()`、`state`、`blockHitResult`、弹速、质量、类名 | CBC 自带 |
| 任意 CBC 机炮弹（RCWS 重站 `rcws/GunPodCbc.java:42`、AI 机头/机尾/直升机炮、Gepard） | `mixin/cbc/MixinAbstractAutocannonProjectile.java` :27 HEAD、**:37 RETURN**、:47 HEAD 可取消 | 服务端 | 同上，`big=false` | CBC 自带 |
| 舰炮 AP 弹/AP 实心弹（`NavalApShellProjectile.java:24`、`NavalApShotProjectile.java:61` **重写** `calculateBlockPenetration` 不调 super；`NavalNukeShellProjectile`:53、`NavalLandingPodProjectile`:669、CBCMS 鱼雷同理） | `munitions/big_cannon/NavalApImpact.java:50 apply`，`classify` :263 → `NavalArmorHitKind` PLUG :114 / RICOCHET :137 / SHATTER :148 / STOP :164 | 服务端权威 | 入射余弦、法线、穿深、层数 | `spall()` :176–184 方块破坏声 |
| 舰炮入水 | `NavalFuzedShellProjectile.java:69`、`NavalApShotProjectile.java:46` → `cannon/naval/NavalGunFx.java:87 splash` | 服务端 | 位置、是否 AP | 客户端 `client/NavalGunFxClient.java:270` 原版 `GENERIC_SPLASH` |
| 地面炮塔装甲 | `ai/ground/gun/GroundTurretArmor.java:55 tryHitClip`（经 `MixinAbstractCannonProjectileTurretArmor.java:28` onClip） | 服务端 | `cosIn`、大小口径、HE/动能 | 跳弹 :103 `ANVIL_LAND` 音高 1.7；命中 :127 音高 0.55 |
| 履带/车轮 | `vehicle/wheel/TrackArmorBridge.java:26` → `TrackDamageFx.java:16` | 服务端 | — | 已有 `track_hit_*`/`track_ricochet`，**本卡不动** |
| 战役船体/部件 | `campaign/CampaignCbcHits.java:30 kinetic` | 服务端 | 速度、大口径 | 无 |
| RCWS 机枪（逻辑弹） | `rcws/RcwsRoundService.java:182 finish`（实体 :201、方块/船 :213） | 服务端 | `round.weapon`、`velMps`、`WorldShipRayHit` | 机枪无命中声；客户端 `client/rcws/RcwsTracerRenderer.java:56` 只收尾曳光 |
| 步兵（战役攻城兵） | `campaign/soldier/SoldierFire.java:61 shoot`，`switch` :87 BODY/HULL/BLOCK | 服务端 hitscan | 起点、方向、落点、`SoldierKind` | 飞越 `flyby()` :111 `MUSKET_FLY_BY`（3 格） |

- 混入写法约束：`mixins.radaraddon.json` 插件 `mixin/RadarMixinPlugin.java` 对 `.cbc.` 一律启用；混入类织进 CBC 类，**只能反射调我们的类**（例 `MixinAutocannonImpactVisual.java:29` `Class.forName(..., mod classloader)`）。
- HEAD 取消（`cir.setReturnValue`）后 RETURN 注入**不执行**（Mixin 语义），所以 `MixinAbstractBigCannonProjectile` HEAD 里的早退分支（本舰穿过、战役部件 STOP、履带、弹药库 STOP）要单独上报或明确不报。
- 现有网络：主通道 `RadarAddonNetwork.java:21` 协议 377、251 包（上限 256，:491 抛异常）；ext `ExtNetwork.java:16` 协议 13、11 包；另有 26 个独立通道。
- 现有声音：`init/ModSounds.java` 111 个、`bread/init/MianbaosModernwarfareModSounds.java` 49 个，`sounds.json` 168 项、`sounds/` 143 文件；已有 `bullet_flyby`（无 Java 引用）、`warium_crack1-3`、`sonic_boom_*`、`track_*`。距离分层先例 `cannon/naval/NavalGunFxKinds.java:28–33`（近 <128、中 <640、远）、声速延迟 17 格/刻、`NavalGunFxClient` 待播队列 :205/:214。
- 材质分类：**没有共用分类器**，只有 `client/TrackEffects.java:156`（私有）、`client/ConventionalDebris.java:61`、`client/StrafeImpactFx.java:44`（CBC 标签 `createbigcannons:spark_effect_on_impact`）。
- 已加载区块检查先例：`rcws/RcwsRoundSim.java:25`、`vs2/WorldShipRayClip.java:388/494`、`munitions/WariumBlastFx.java:97`。
- 游戏尺度声速：TK-008 用户口径 100 m/s ≈ 5 格/刻（音爆按 100 m/s）。

### 2.5 技术卡不变量（抄录）
- TK-012：发射本舰命中由本舰保护处理，本舰穿过分支（HEAD 早退 PENETRATE）**不发命中声**。
- 弹坐标经验：CBC/TAOV 弹在船坞坐标是正常 VS 变换，**不 pin/discard**；船上命中点 `blockHitResult.getLocation()` 是船坞坐标（~2.8e7），发声前必须转世界坐标（`NavalGunFx.send` 已有换算，复用 `VsPhysics`）。
- 碰炸经验：不要拿船的大 AABB 当命中。
- TK-013：CBC 行号以 5.8.2 反编译为准，包内 5.8.3edited 差异未核。
- 无效试法：无（新功能）。

### 2.6 容器真游戏取证（11-17，编码前；只验 CBC 行为，不含本卡生产代码）
环境：Forge 47.2.0 + Create 0.5.1.j + CBC 5.8.2（Modrinth），xvfb + llvmpipe，`ALSOFT_DRIVERS=null`（OpenAL 空设备，`PlaySoundEvent` 正常触发）。探针模组与脚本在 `tools/ai/sfx_hit/realgame/`，日志摘录在 `docs/ai/tasks/evidence/sfx-hit1-probe-20261117.txt`。场景：超平坦，生成 CBC 弹实体直接给速度（质量由构造器按 `durabilityMass` 设，同真实开炮）；A 1 格铁墙正射 v=8、B 4 格铁墙 v=4、C 铁地板 8° 掠射 ×10、D 土墙、E 水面 6° ×5、F 机炮 5 发/刻 ×20 刻打铁、G 机枪弹打木板、H 石墙、I 机炮弹从观察者 3 格外飞过。
- 三种结果都实测到（服务端）：大炮弹 PENETRATE 58、STOP 20、BOUNCE 52；机炮弹 STOP 100、BOUNCE 124、**无 PENETRATE**（STOP 后方块变空气 35 次，可据此推断机炮击穿）。入水 5/5 `bounced=true`。
- **客户端也跑 `calculateBlockPenetration` 和 `onImpactFluid`，结果与服务端不同**（客户端大炮弹 STOP 31/BOUNCE 18、0 次 PENETRATE；入水 2 true / 3 false）→ 只能以服务端结果发声（3.2 已如此）。
- **BOUNCE 也会打碎方块**（大炮弹 `BOUNCE broke` 15 次，对应反编译 :227 `blockBroken` 与 outcome 无关）→ BOUNCE 一律记 RICOCHET，不看 broke。
- **一发弹会连报很多次**：A 道 1 发 AP 击穿铁墙后贴地连跳 8 次（grass BOUNCE），C/E 道每发 4–6 次；F 道 100 发机炮弹 → 213 个服务端事件，其中 115 次是跳过草地。
- 每刻服务端事件峰值 9（F 道 5 发/刻），50 刻满载里 5–9 条/刻。
- 材质：原版泥土/砂土/灰化土的 `SoundType` 是 **GRAVEL**、草方块 GRASS、基岩 STONE、铁块 METAL、木板 WOOD → 3.1 的映射成立（GRAVEL→EARTH）。
- **CBC 命中声有两条路**：铁块走 `BlockHitEffect.playEffect`→`HitSound.playSound`（实测 `block.netherite_block.break` 81 次、木板 `wood_splinters` 10 次，Redirect 目标在 5.8.2 存在且命中）；没有命中效果数据的方块（草、土、石、水）走 `BackupBlockHitEffects.backupSolidEffect` :43 `PROJECTILE_IMPACT.playAt`（54 次）和 `backupFluidEffect` :65/:81/:89 `PROJECTILE_SPLASH.playAt`（5 次）。另有服务端 STOP 分支的方块破坏声（grass/stone/metal.break 共 47 次）。
- 飞越：CBC `shell_flying` 每发大炮弹都在客户端放（18 次，最远一次听者距弹道 45 格，声源在弹道中点、距听者 75 格）；机炮 `autocannon_round_flyby` 只在 3 格内放（1 次）。客户端用实体 `xo→当前位置` 线段算最近距离可行：瞄准离观察者 3 格的机炮弹测得 `closest=3.01`。

## 3 设计（定死）

### 3.1 包与类（全部顶层类，包 `com.yourname.radaraddon.sfx.hit`）
纯类（不引 Minecraft，离线台架直接编译）：
- `HitSfxKind`（enum）：`RICOCHET, PENETRATE, NONPEN, SURFACE, FLYBY_SUB, FLYBY_SUPER`。`SURFACE` = 打到非钢材质（含近失溅落/落地）。
- `HitSfxMaterial`（enum）：`STEEL, WOOD, EARTH, WATER, CONCRETE`。
- `HitSfxCaliber`（enum）：`SMALL`（步兵、机枪、RCWS 机枪、CBC 机枪弹）、`MEDIUM`（CBC 机炮弹、≤40 mm）、`LARGE`（CBC 大炮弹、舰炮、坦克炮）。
- `HitSfxRules`：
  - `material(String soundTypeKey, boolean fluidWater, boolean sparkTag, boolean logOrPlanks)`：水 → WATER；`sparkTag` 或 SoundType ∈ {METAL, ANVIL, NETHERITE_BLOCK, COPPER, CHAIN, LANTERN, IRON(无)…} → STEEL；WOOD/BAMBOO_WOOD/CHERRY_WOOD/NETHER_WOOD/STEM/SCAFFOLDING 或 `logOrPlanks` → WOOD；GRASS/GRAVEL/SAND/ROOTED_DIRT/MUD/MUDDY_MANGROVE_ROOTS/SNOW/POWDER_SNOW/MOSS/WET_GRASS/SOUL_SAND/SOUL_SOIL → EARTH；其余（STONE、DEEPSLATE*、TUFF、BASALT、混凝土、砖、玻璃等）→ CONCRETE。
  - `kind(outcome, material)`：outcome 非钢材质一律 SURFACE；钢材质 BOUNCE→RICOCHET、PENETRATE→PENETRATE、STOP→NONPEN。
  - `cbcCaliber(boolean bigCannon, boolean machineGunAmmo)`。
  - `layer(kind, caliber, distance)` → NEAR/MID/FAR/NONE；`gain(kind, caliber, distance)`；`delayTicks(distance)` = `round(distance / 17)`（与舰炮同口径）。听距：SMALL 近 <24 / 中 <64 / 远 <128；MEDIUM 近 <48 / 中 <160 / 远 <320；LARGE 近 <96 / 中 <320 / 远 <640；超过远界 NONE。
  - `flyby(px,py,pz, x0..z1, speedBlocksPerTick, caliber)`：线段到听者最近距离 d 与是否在本刻经过垂足；`speed ≥ 5` 格/刻（TK-008 声速）→ FLYBY_SUPER，否则 FLYBY_SUB；d 界：SMALL 近 <3 / 中 <8 / 远 <16，MEDIUM 4/12/24，LARGE 6/20/48；超出 → 不响。
- `HitSfxThrottle`：每 tick 合并器。键 = (kind, material, caliber, ⌊x/2⌋, ⌊y/2⌋, ⌊z/2⌋)，同键合并为一条并累计 `count`（上限 255）；每 tick 最多保留 `MAX_EVENTS_PER_TICK = 48` 条，超出按优先级（LARGE > MEDIUM > SMALL，PENETRATE > RICOCHET > NONPEN > SURFACE）丢弃低者；`drain()` 返回本刻列表并清空。
- `HitSfxShotGate`（纯，11-17 实测后加，见 2.6“一发弹连报”）：按（维度, 弹实体 id）记上次发声刻（r3 按 8.5）；同一弹 RICOCHET/PENETRATE/NONPEN 之后 3 刻内的 SURFACE 不报（和 CBC 自己的 `localSoundCooldown=3` 一致），同一弹 SURFACE 之间也隔 3 刻；弹速 < 1 格/刻的 SURFACE 不报；表在弹移除或 8 秒未见时清掉，停服与卸载 level 时整表清空。
- `HitSfxClientGate`（纯）：客户端每 tick 最多播放 `MAX_PLAY_PER_TICK = 16` 条；同 (kind, 格子 4×4×4) 3 tick 内只播一次；同一弹实体对同一听者只响一次飞越（表上限 512，实体移除、换世界、登出时清；L4）。
- 声速取舍（L6）：远处声音延迟沿用舰炮先例 17 格/刻（与已上线舰炮声一致），飞越亚/超音速界用 TK-008 的 5 格/刻（用户定的“音速”）；有意不同，用户要统一时只改常量。

MC 适配类：
- `HitSfxProbe`：服务端从 `BlockState`/`FluidState` 提特征给 `HitSfxRules.material`；读方块前 `level.isLoaded(pos)`，未加载 → 不报。
- `HitSfxService`：服务端入口 `report(Level, Vec3 hitPos, BlockState, HitSfxKind 或 CBC outcome, HitSfxCaliber, double speed)`。船坞坐标经 `VsPhysics` 转世界坐标；放进本 level 的 `HitSfxThrottle`。`ServerTickEvent.END` 时 drain，按玩家（同维度、在 LARGE/MEDIUM/SMALL 对应远界内）筛选，每玩家每 tick ≤ 24 条，打包发送。停服 `ServerStoppedEvent` 与 `LevelEvent.Unload` 清空每 level 的节流器（静态 Map 以维度键）。
- `HitSfxNetwork`：**新独立通道** `radaraddon:hitsfx`，协议 `"1"`，1 个包 `HitSfxBatchPacket`（`varint n ≤ 24`；每条 `byte kind, byte material, byte caliber, byte count, double x, y, z, float speed`，世界坐标）。不碰主通道（仍 377/251）与 ext（仍 13）。
- `HitSfxBridge`：给 CBC 混入反射调用的静态入口（`cbcBlock(Object projectile, Object state, Object hitResult, Object result, int tag, Object beforeState)`；口径由实体类判定：`AbstractBigCannonProjectile` 或舰炮/鱼雷 → LARGE，机炮弹 → MEDIUM，机枪弹类型 → SMALL），内部 try/catch 只记一次 WARN 带堆栈后停用该桥（不吞异常静默）。
- `HitSfxCallTag`、`HitSfxMute`、`HitSfxFallback`：纯类，见 3.2 第 1/10/11 条。
- 客户端 `client/HitSfxClient`（`@OnlyIn(Dist.CLIENT)` 的注册分离在客户端事件类）：收包 → 按听者距离选层与增益 → 进延迟队列（同 `NavalGunFxClient` 做法）→ 到点 `level.playLocalSound(x,y,z, event, SoundSource.BLOCKS(命中)/NEUTRAL(飞越), gain, pitch 0.94–1.06, false)`；受 `HitSfxClientGate` 限流。
- 客户端 `client/HitSfxFlybyClient`：`ClientTickEvent.END`，遍历客户端 level 中摄像机 64 格内的 `AbstractCannonProjectile` 实体（`instanceof` 经反射类对象判断，未装 CBC 不运行），用 `xo/yo/zo → 当前位置` 线段调 `HitSfxRules.flyby`；RCWS 机枪弹用 `RcwsTracerRenderer` 现有曳光数据（每刻段）同样判定；口径：大炮弹 LARGE、机炮弹 MEDIUM（机枪弹类型 SMALL）。每 tick 最多检查 128 个弹。
- `ModSounds` 只新增 SoundEvent（`registerFixed(name, 层听距)`），`sounds.json` 只新增条目，不改旧条目。

### 3.2 挂钩（只读结果，不重算物理；r2 按审查 M1–M7 重写）
1. **CBC 方块命中，单一挂点（M3/M4/M5）**：新增混入 `mixin/cbc/MixinCannonProjectileHitSfx`，目标 `AbstractCannonProjectile`，对 `clipAndDamage` 内唯一一次 `calculateBlockPenetration` 调用（5.8.2 :308，javap 确认该方法内只有 1 个调用点；仓库无其他混入改该调用点）做 `@Redirect`：先清 `HitSfxCallTag`，调原方法（虚调用，子类重写版本照常执行），拿到**最终**结果（`MixinOwnCannonDestruction` RETURN 改写、各 HEAD 早退都已生效），仅服务端 `HitSfxBridge.cbcBlock(this, state, hitResult, result, tagSnapshot)`，原样返回结果。覆盖 CBC、CBCMS（含重写的鱼雷/双联）、我们的舰炮 AP/HE/核弹/登陆舱、其他继承 `AbstractCannonProjectile` 的附属。
   - `HitSfxCallTag`（纯，服务端线程单槽，不跨刻）：调用期间由我们的代码写入“这次命中怎么报”，Redirect 读后清空。取值 `DEFAULT / SKIP / FORCE(kind)`。
   - 现有 HEAD 早退逐条（大炮 `MixinAbstractBigCannonProjectile`，机炮 `MixinAbstractAutocannonProjectile` :47 可取消 HEAD）：本舰穿过 → `SKIP`；履带/车轮 → `SKIP`（`TrackDamageFx` 已有声）；战役部件 STOP、弹药库 STOP → `DEFAULT`（按材质报 NONPEN/SURFACE）。机炮 RETURN 在 :37（卡 r1 写 :47 有误）。
   - 舰炮 AP（M3 第 4 条改）：`NavalApImpact.classify` 后**只写标签不发包**：PLUG → `FORCE(PENETRATE)`、RICOCHET → `FORCE(RICOCHET)`、SHATTER/STOP → `FORCE(NONPEN)`（非钢材质仍 SURFACE）。
   - 本舰（L3）：Bridge 上报前再调 `OwnShipCbcBridge.transparent(projectile, cell)`，为真 → 不报（覆盖不经 HEAD 的重写方法）。
   - 机炮击穿推断：Redirect 调用前读一次 `level.getBlockState(pos)`（已加载才读），调用后变空气且结果 STOP → PENETRATE。状态存在 Redirect 局部变量，不需要字段。
   - 结果映射：BOUNCE 一律 RICOCHET（2.6：BOUNCE 也会破块）；PENETRATE → PENETRATE；STOP → NONPEN；非钢材质 → SURFACE；再过 `HitSfxShotGate`。
2. （r1 第 2 条并入第 1 条。）
3. **入水（M2/L1）**：新增混入注入 `AbstractCannonProjectile.onImpactFluid` RETURN，仅服务端、仅水（`FluidState.is(FluidTags.WATER)`；岩浆等不报），报 SURFACE/WATER；跳水返回 true 时音量 ×0.8。**它是唯一的入水出声源**：第 5 条不再在客户端放任何入水声。
4. （r1 第 4 条并入第 1 条，改为只写标签。）
5. **舰炮入水（M2）**：`NavalGunFx.splash` 视觉照旧；客户端 `NavalGunFxClient` :270 的 `GENERIC_SPLASH` 改为**仅在 `hitSfx.enabled=false` 时播放**（即回退声，见 M6）；开启时入水声由第 3 条出（Naval 弹 `onImpactFluid` 调 super，:75/:52，第 3 条必经）。
6. **地面炮塔装甲（M7）**：`GroundTurretArmor.tryHitClip`（经 onClip，不走第 1 条）：跳弹 :103 → RICOCHET；命中 :127：HE（:96 `he`）→ 不报（爆炸声另有）；非 HE 大口径（`AbstractBigCannonProjectile`）→ PENETRATE；非 HE 小口径 → NONPEN。材质固定 STEEL，口径 big → LARGE、否则 MEDIUM。原 `ANVIL_LAND` 两处改为不在服务端直接播放，作为客户端回退声（M6）。
7. 战役船体：`CampaignCbcHits.kinetic` 不另报（第 1 条已在方块层报）。
8. RCWS：`RcwsRoundService.finish` 方块/船分支 :213 报 SMALL（MG）/MEDIUM（CANNON 逻辑弹）；命中点 `WorldShipRayHit.location` 是世界坐标（审查 8.1 已核）。逻辑炮弹 `RcwsShellFlight.impact` 原有 `GENERIC_EXPLODE` **有意保留叠加**（L8）。
9. 步兵（L2）：`SoldierFire.shoot` HULL/BLOCK 报 SMALL，仅 `!musket`（:103 musket 接管时它自带全部效果）；`flyby()` :111 不再在服务端直接放 `MUSKET_FLY_BY`，改为对 3 格内玩家发 FLYBY_SUPER/SMALL 事件，客户端 `enabled=false` 时回退 `MUSKET_FLY_BY`。
10. **CBC 自带命中声去重（M1/M6）**：静音判定集中在纯类 `HitSfxMute.cbcHitSound(enabled, replaceCbcHitSounds, entityNamespace)` = `enabled && replace && ns ∈ {createbigcannons, cbcmoreshells, radaraddon}`，三处使用：
    - `MixinBlockHitEffectSfxMute`：`@Redirect` `BlockHitEffect.playEffect` 内 `HitSound.playSound`（:95；11-17 真游戏已证目标存在并命中）；
    - 备用路径（M8，r3）：`BackupBlockHitEffects.backupSolidEffect/backupFluidEffect` 参数里没有实体类型（5.8.2 :36/:47），实体类型只在调用方 `CBCClientHandlers.playBlockHitEffect`（:179）的 `pkt.entityType()` 里有。`MixinCbcHitEffectContext` 在该方法 HEAD 把实体命名空间写进客户端线程单槽 `HitSfxMuteContext`（纯，渲染线程专用），RETURN 清空；`MixinBackupHitEffectSfxMute` 用不带 ordinal 的 `@Redirect` 改写这两个方法里**全部** `AllSoundEvents.SoundEntry.playAt` 调用（5.8.2 共 :43/:65/:73/:81/:89/:97/:105/:113/:121 九处），读单槽，判 `HitSfxMute`；单槽为空（被别的路径调用）→ 不静音。粒子不动。
    - `client/StrafeImpactFx.block` :66（`MixinAutocannonImpactVisual` 取消 `playEffect` 后自己重放 CBC 声的那一行）也先问 `HitSfxMute`（M1）。
    第 1 条覆盖所有 `AbstractCannonProjectile` 子类后，被静音的弹都会有我们的声（M3 的“静音无声”不再出现）。CBC `shell_flying` 与机炮 flyby **保留**；`hitSfx.flyby=false` 只关我们的飞越。
11. **关闭开关（M6）**：服务端不读客户端配置，照常发事件，并且不再直接 `playSound` 被替换的原声（第 5/6/9 条）。客户端 `HitSfxClient` 在 `enabled=false` 时按事件播放原版回退声：入水 → `GENERIC_SPLASH`（HE 4.0/0.55，AP 2.5/0.8，与原值一致）；地面炮塔跳弹/命中 → `ANVIL_LAND`（3.0/1.7、4.0/0.55）；步兵飞越 → `MUSKET_FLY_BY`；其余事件（新增的命中声）不播。第 10 条静音同样受 `enabled` 控制，所以关闭后 CBC 原声恢复。回退表放纯类 `HitSfxFallback`，台架覆盖。
12. 所有混入：目标类不存在时由 `RadarMixinPlugin` 已有逻辑处理；新混入只引 CBC 类，调用我们的类一律反射（`MixinAutocannonImpactVisual` 同款）；5 个新混入的注入点全部 `require = 0`（审查 N2：注入点失配时不生效、不崩服），首次触发时记一行 `[HITSFX] … active`；但 `@Shadow calculateBlockPenetration` 不受 require 管，签名变了仍会崩溃（审查 R3），所以部署前必须先做第 7 段的 javap 核对。
13. 坐标（L4）：船坞 → 世界换算失败的事件直接丢弃，不以船坞坐标发包；包内坐标用 double（世界坐标 ±3e7 内 float 精度不够，r1 写 float 改掉）。

### 3.3 音效清单（全部来自 Squad 44 v2.2 包；路径前缀省略 `Squad 44 (v2.2) Sound, VO and Music/`）
命名：`radaraddon:hit_<kind>_<cal>_<layer>`、`radaraddon:hit_surface_<cal>_<mat>_<layer>`、`radaraddon:flyby_<cal>_<sub|super>_<layer>`。每个事件 3–4 个变体（sounds.json 同一事件多文件随机）。层由同一组源派生时按下表滤波；有专门远/中素材的用专门素材。

| 事件组 | 近层源 | 中层 / 远层 | 处理（除通用外） |
|---|---|---|---|
| `hit_ricochet_small_*` | `Game/Audio/Impacts/Bullethits/Vehicle/RicoSmall/bhit_rico_armor_small_0{1,2,5,8}.ogg` | 同源 lowpass 3500 / 1500 | — |
| `hit_ricochet_medium_*` | `Game/PostScriptum/Audio/Impacts/Shell_Debris/Ricochet/EXT/Close/14mm/Impact/14mm_shell_ricochet_impact_close_0{1-4}.ogg` + `.../14mm/Whizz/14mm_shell_ricochet_whizz_close_0{1-4}.ogg` | 同源 lowpass 3000 / 1300 | Whizz 层 volume 0.6、adelay 40 ms，amix |
| `hit_ricochet_large_*` | `Game/PostScriptum/Audio/Impacts/Shell_Debris/Ricochet/EXT/Close/Tank_shell_ricochet_close_0{1-4}.ogg` | 中 `.../Ricochet/EXT/Mid/Tank_shell_ricochet_mid_0{1-4}.ogg`；远 = 中 lowpass 1200 + asetrate −1 半音 | — |
| `hit_penetrate_small_*` | `Game/Audio/Impacts/Bullethits/Metal_target/bhit_metal_target_0{1-4}.ogg` | 同源 lowpass 3500 / 1500 | — |
| `hit_penetrate_medium_*` | `Game/Audio/Impacts/Bullethits/30mm/AP/Metal/impact_30mm_AP_metal_0{1-4}.ogg` + `Game/Audio/Impacts/Vehicles/MetalDebris/ArmoredMedium/metal_debris_armored_medium_0{1-4}.ogg` | 中 = 近 lowpass 3000；远 `.../30mm/AP/Distant/impact_30mm_AP_dist_0{1-4}.ogg` | Debris volume 0.5、adelay 60 ms |
| `hit_penetrate_large_*` | `Game/PostScriptum/Audio/Explosion/Shell_explosions/Large_AP/Hull/Close/Shell_impact_large_AP_hull_close_0{1-4}.ogg` + `Game/PostScriptum/Audio/Impacts/Shell_Debris/Hull/INT/AP/AP_impact_hull_INT_0{1-4}.ogg` | 中 = Hull/Close lowpass 2500 + `Shell_Debris/Hull/3p/Debris/Tank_shell_impact_hull_debris_0{1-4}.ogg` ×0.3；远 = Hull/Close lowpass 900 + `Game/PostScriptum/Audio/Echoes/Impacts/Shells/Tank_shell_impact_echo_close_stereo_0{1-4}.ogg` ×0.5 | INT 层 volume 0.45、adelay 30 ms |
| `hit_nonpen_small_*` | `Game/Audio/Impacts/Bullethits/Metal_Container/bhit_metal_container_0{1-4}.ogg` | lowpass 3000 / 1200 | — |
| `hit_nonpen_medium_*` | `Game/Audio/Impacts/Bullethits/30mm/AP/Generic/impact_30mm_AP_generic_0{1-4}.ogg` | lowpass 3000 / 远 `30mm/AP/Distant` 另 4 个（05–08） | 近层 lowpass 5000（闷） |
| `hit_nonpen_large_*` | `Game/PostScriptum/Audio/Impacts/Shell_Debris/Hull/3p/Impact/Tank_shell_impact_hull_body_3p_0{1-4}.ogg` | lowpass 1500 / 700 + Echo ×0.4 | 近层 lowpass 3000（闷） |
| `hit_surface_small_{wood,earth,concrete,water}_*` | `Bullethits/Wood/50cal/bhit_50cal_wood_0{1-3}`、`Bullethits/Dirt_Gravel/Bhit_dirt_gravel_0{1-3}`、`Bullethits/Concrete_50cal/bhit_50cal_concrete_0{1-3}`、`Bullethits/Water/New/bhit_water_new_0{1-3}` | 中 = lowpass 3000；远 = 中 | — |
| `hit_surface_medium_{…}_*` | `Bullethits/30mm/AP/{Wood,Dirt,Concrete,Water}/impact_30mm_AP_<mat>_0{1-3}` | 中 lowpass 3000；远 `30mm/AP/Distant` 09–11 | — |
| `hit_surface_large_earth_*` | `Game/PostScriptum/Audio/Explosion/Shell_explosions/Large_AP/Ground/Close/…_0{1-3}` | 中 `.../Ground/Mid/…_0{1-3}`；远 `.../Ground/Far/…_0{1-3}` | — |
| `hit_surface_large_concrete_*` | Ground/Close + `Shell_Debris/Brick_concrete/Debris/Tank_shell_impact_brick-concrete_debris_0{1-3}` ×0.6 | 中/远 同 earth | — |
| `hit_surface_large_wood_*` | Ground/Close + `Bullethits/Wood/50cal` 04–06 ×0.5 | 中/远 同 earth | — |
| `hit_surface_large_water_*` | `Game/Audio/Impacts/Explosions/Debris/Water/Shell/Large_explosion_water_splash_0{1-3}`（裁到 4.0 s、末 0.8 s 淡出） | 中 `.../Water/Initial/exp_debris_water_intiial_0{1-3}` 裁 3.5 s lowpass 2500；远 = 中 lowpass 1000 | — |
| `flyby_small_super_*` | `Game/Audio/Impacts/Bulletpassbys/Cracks/50cal/crack_50cal_close_0{1-4}` | 中 `.../50cal/medium/crack_50cal_mid_0{1-4}`；远 `.../50cal/far/crack_50cal_far_0{1-4}` | — |
| `flyby_small_sub_*` | `Bulletpassbys/Cracks/Rifle_762/Medium/wizz_rifle_762_medium_0{1-4}` | 中/远 同源 lowpass 3000 / 1500 | — |
| `flyby_medium_super_*` | `Bulletpassbys/Cracks/30mm/Close/projectile_30mm_AP_passby_close_0{1-4}` | 中 = 近 lowpass 3500；远 `.../30mm/Far/projectile_30mm_AP_passby_far_0{1-4}` | — |
| `flyby_medium_sub_*` | `Bulletpassbys/Wizzes/40mm/Medium/40mm_flyby_medium_0{1-4}` | lowpass 3000 / 1500 | — |
| `flyby_large_super_*` | `Game/PostScriptum/Audio/Impacts/FlyBy/Shell/Flyby/Shell_flyby_0{1-4}` + `Bulletpassbys/Cracks/Crack_Hiss/passby_crack_hiss_0{1-4}` ×0.7 | 中 = Flyby + `Crack_Hiss/Far/passby_crack_hiss_far_0{5-8}` ×0.5；远 `Game/PostScriptum/Audio/Ambient/Artillery/artillery_flyby_0{1-3}` lowpass 1500 | — |
| `flyby_large_sub_*` | `.../FlyBy/Shell/Flyby/Shell_flyby_0{1-4}` | 中 lowpass 3000；远 `Ambient/Artillery/artillery_flyby_0{1-3}` | — |

通用处理（每个输出文件，参数逐个写进 `art/hit_audio/manifest.json`）：`aformat=channel_layouts=mono`（立体声 `pan=mono|c0=0.5*c0+0.5*c1`）→ `aresample=44100` → `silenceremove=start_periods=1:start_threshold=-55dB:stop_periods=-1:stop_threshold=-55dB:stop_duration=0.15` → 可选滤波/混合 → `loudnorm` 两遍（近层 I=−20 LUFS、中层 −22、远层 −24，TP=−3 dBTP）→ `afade=t=out:d=0.05` → `libvorbis -q:a 5`，44.1 kHz 单声道。预算：输出 ≤ 240 个 ogg、总 ≤ 6 MB；源文件 ≤ 220 个（占全包 2%）。
- 记录：`art/hit_audio/SOURCES.txt`（照 `art/naval_audio/SOURCES.txt` 格式：网址、版本 v2.2、提取日、压缩包 sha256、版权声明“游戏资产，仅按用户要求本地制作，未获发布授权”）、`art/hit_audio/manifest.json`（每输出：output、duration_s、sample_rate、channels、decoded_peak_dbfs、integrated_lufs、filter、sha256、sources[file, sha256]）、`art/hit_audio/build_hit_audio.py`（读 zip、只取清单文件、调 ffmpeg；可重跑、输出哈希可复现）。原始包与解包目录**不入库**。

### 3.4 存档/网络/配置
- 存档：无新 NBT/SavedData。注册：只新增 SoundEvent ID。
- 网络：新独立通道 `radaraddon:hitsfx` 协议 `1`；主通道 377/251、ext 13/11 不变。**两端必须同 jar**（缺通道会被 Forge 拒连）。
- 客户端配置（现有 client config 文件追加）：`hitSfx.enabled`(true)、`hitSfx.flyby`(true)、`hitSfx.replaceCbcHitSounds`(true)、`hitSfx.volume`(1.0)。服务端配置：`hitSfx.maxEventsPerTick`(48)。

### 3.5 明确不做
- 不改任何穿深/跳弹/弹速计算，不改 CBC 配置；不碰履带音效；不做实体（生物）命中声；不做 HE 爆炸声（已有舰炮/航弹体系）；不加主通道包；不删 CBC 的 `shell_flying`/机炮 flyby。

### 3.7 编码时修订（r4，执行者记，第 4 段不变）
- 音频 3.3：输出 216 个（预算 ≤240）：每事件 3 变体，仅近层跳弹/击穿 4 变体；源文件实用 141 个。表里“同源/远=中”的事件在 `sound_events.json` 里指向同一组文件（不重复存）。
- 响度：瞬态组（小/中口径超音速啪声、小/中口径材质命中、小口径未击穿）目标再低 3 dB——峰值因数约 20 dB，压到 -20 LUFS 需 24 dB 限幅，会毁掉“啪”；客户端 `HitSfxRules.transientGroup` 用增益补回。测量：积分响度，尾部补 2 s 静音（<400 ms 的短片段也能测，静音块被 -70 LUFS 门限排除）。限幅：4 倍过采样 `alimiter`，上限 -4/-5/-6 dBFS 逐档，选第一档同时满足峰值 ≤ -2.6 dBFS 与 ±1 LU 的。`-fflags +bitexact`，两次构建逐字节一致。
- 播放：客户端自算增益（层级 × 线性衰减），`SimpleSoundInstance` 用 `Attenuation.NONE` 定位播放（避免原版线性衰减叠加）；声音事件用可变距离注册（`HitSfxSounds`，独立 DeferredRegister，`ModSounds` 不动）。
- 包：`HitSfxEvent` 增加 `origin`（0 通用 / 1 地面炮塔 / 2 步兵）字节，客户端关开关时据此回退原声；坐标为 double。
- 地面炮塔：HE 命中仍在服务端放原 `ANVIL_LAND`（爆炸就是它的声音，关开关也不缺声）；只有非 HE 走事件。
- 跳过的格子：履带/车轮格（`TrackArmor.isTrack`、`WheelArmor.isWheelBlock`，不带副作用）与本舰（新加的无副作用 `OwnShipCbcBridge.isOwnHull`；`transparent` 改为调用它，行为不变）由 Bridge 自己判断，**现有 HEAD 早退混入一行未改**；战役部件/弹药库按材质照常报。已断带的履带格 CBC 照常打掉时也不响（小缺口）。
- 飞越：本机炮口附近（弹龄 <3 刻）不判，免得自己开炮听到“啪”。RCWS 机枪逻辑弹的客户端飞越**未做**（3.1 写的 `RcwsTracerRenderer` 接入留待后续）；入水跳弹音量 ×0.8 **未做**（包里没有音量字段）；服务端配置 `hitSfx.maxEventsPerTick` **未做**（常量 48）。
- r5（审查 8.6 N1/N2/低）：机炮“STOP 且块变空气 → 击穿”只给动能弹（`APAutocannonProjectile`、`MachineGunProjectile` 及子类），规则移进纯类 `HitSfxRules.autocannonOutcome(…, kineticRound, …)`，台架加一例+变异；5 个混入 `require = 0` + active 日志（真游戏 5/5 行）；`HitSfxCallTag` 只在服务端写（Redirect 的 begin/take 与 `NavalApImpact` 都有 `!isClientSide`），集成服客户端线程不碰它。
- r6（代码审查 8.8 R1–R4 + 低）：调用点 Redirect 的混入 `priority = 500`（别的模组在同点 Redirect 时对方生效、我们静默让位）；部署检查改为服务端 2 行 + 客户端 3 行、开炮后才打印、5 行齐全才部署，并加整合包 CBC jar 的 javap 核对（`@Shadow` 不受 require 管）；客户端闸按**开始播放的刻**计数（延迟命中不再扎堆），飞越也走同一上限；熔岩/蜂蜜/熔融金属入液不再静音 CBC 原声（`HitSfxMuteContext.replaced`）；关飞越开关时步兵飞越回退原 musket 声；主通道包数检查改为真实断言 251。自定义 SoundType 落 CONCRETE 照旧（记风险）。台架 182/182、变异 19/19；真游戏复跑 5 行 active，客户端每刻起播峰值 12。
- r7（用户 11-18：“改吧，保留第一次落地”）：录像发现击穿后的弹在平地上连跳，每跳一次响一次落地声（A 道击穿后 6 次）。`HitSfxShotGate` 改为：同一发弹同一刻只报一次（连穿多块合成一声）；有过跳弹/击穿/未击穿的弹之后只保留**第一次落地**；第一下就是材质命中（土/石/水）的弹保留该命中 + 第一次落地；之后的弹跳不响；新的主命中（如跳弹后又击穿）重新给一次落地。台架 188/188、变异 22/22；容器真游戏重录：我们的声音 110 → 52 次，A/D/H 每发恰好命中 + 1 次落地。已知：一发从没打中东西、只在地上跳的弹（I 道机炮弹）会响前两次落地。
- 混入成员名：织进同一目标类的混入，`@Unique` 静态字段同名会串用——真游戏里入水桥接因此静默失效，已改为每个混入独有前缀，台架加源码检查（经验 `工作经验/lessons/mixin-unique-static-clash.md`）。

## 4 验收（不许删改）
1. 离线台架 `tools/ai/test_hit_sfx.py` 编译真实纯类 `HitSfxRules`/`HitSfxThrottle`/`HitSfxClientGate`/枚举，断言：
   a. 材质：METAL/ANVIL/sparkTag → STEEL；WOOD/STEM/logOrPlanks → WOOD；GRASS/GRAVEL/SAND/MUD/SNOW → EARTH；水 → WATER；STONE/DEEPSLATE/未知 → CONCRETE。
   b. 结果：钢 BOUNCE/PENETRATE/STOP → RICOCHET/PENETRATE/NONPEN；非钢任意 → SURFACE。
   c. 分层：每口径在近/中/远边界两侧各一点（如 LARGE 95.9→NEAR、96.1→MID、639.9→FAR、640.1→NONE），增益随距离单调不增。
   d. 飞越：亚/超音速以 5 格/刻为界；最近距离超过远界不响；弹已远离（垂足在线段起点之前）不响。
   e. 节流：同格同刻 100 次命中 → 1 条 count=100；200 个不同格 → 输出恰为 48 条且全部是最高优先级者；drain 后为空。
   f. 客户端闸：一刻 40 条 → 播 16；同格 3 刻内二次 → 不播；第 4 刻 → 播。
   g. （审前 11-17 追加，按 2.6 实测）单弹闸：同一弹 PENETRATE 后 1–3 刻内的 SURFACE 不报、第 4 刻报；弹速 0.9 格/刻的 SURFACE 不报、1.1 报；另一弹不受影响。
2. `--mutate` 至少 8 个变异（材质表一项、BOUNCE↔STOP 映射、分层边界 `<`↔`<=`、声速阈值、节流键去掉 y、上限 48→49、优先级反序、客户端闸窗口 3→2）全部被杀；`--only=` 演示回归在旧（变异）代码上失败。
3. 资源台架 `tools/ai/verify_hit_audio.py`：manifest 每项输出文件存在且 sha256 一致；全部单声道 44.1 kHz；首 20 ms 不是静音（已裁静音）；峰值 ≤ −2.5 dBFS；integrated LUFS 在目标 ±1.5；`sounds.json` 每个新事件的文件都存在、每事件 ≥3 变体、每个 `ModSounds` 新注册名都在 `sounds.json`；没有改动旧条目（与基线 diff 比对）。
4. 源码约束（台架里检查，作补充而非唯一证据）：`mixin/` 下新代码不 `import com.yourname.radaraddon`；`RadarAddonNetwork` 包数仍 251、协议仍 377；`ExtNetwork` 协议仍 13；`hitsfx` 通道协议 `"1"`。
5. 容器真游戏（TK-017 环境，测试模组 = 真 `sfx.hit` 源码 + CBC 5.8.2 + 替身主类）：脚本场景对钢块墙打 AP（击穿、未击穿各 ≥1）、30° 掠射出跳弹、打土地、打水面、在弹道旁 4 格放观察者，日志 `hitsfx.log` 出现 `RICOCHET/PENETRATE/NONPEN/SURFACE(EARTH)/SURFACE(WATER)/FLYBY_SUPER` 各至少一行（含口径、层、距离）；机炮 15 档连射 20 秒对一格，服务端每刻发送条数 ≤ 48、客户端每刻播放 ≤ 16（日志统计）。做不到的项写“运行待验”及原因，不许写已验。
6. 游戏内检查项（交整合卡）：小/中/大口径跳弹听得出差别；击穿有撕裂+碎片、未击穿是闷响；近/中/远三处各听一次；飞越近处有“啪”；机炮连射无爆音、无掉帧；关 `hitSfx.enabled` 后完全回到原声；CBC 原有 impact 声在 `replaceCbcHitSounds=true` 时不再叠加。

## 5 自检（交付前逐条勾）
- [x] 已推送，提交号：见 `feat/sfx-hit-1` 最新提交（r6 代码修改提交号写在 8.9；首版代码 `8fe108fa6`）
- [ ] 编译：Forge 全量编译待 Grok（容器无 `libs/`）。已做：新代码 39 个类对 MC 1.20.1 官方名 + Forge 47.2.0 + CBC 5.8.2 + Create 0.5.1.j 编译通过；全树 javac（缺 VS/TAOV/5.8.3edited 等 jar，5783 个无关错误）中，落在本次新增行和新文件上的错误 0 个。
- [x] 相关测试全跑：`test_hit_sfx.py` 188/188 + 源码约束 ok；`--mutate` 22/22 杀死；`verify_hit_audio.py` PASS（216 文件、3.78 MB、81 事件）；`workspace.py check` PASS。
- [x] 回归在旧代码上失败：`--only=bounce-maps` → `FAIL 1b steel bounce`、`FAIL L7 tag default`；混入同名字段：临时改回同名，源码检查报 `shares ['radar$hsfxHitLooked']`，改回后 ok。
- [x] 无吞异常：桥接失败记一次 WARN 带堆栈后停用；节流器/单弹闸在 `ServerStoppedEvent`、`LevelEvent.Unload` 清；客户端闸登出清。
- [x] 协议/存档/注册：新通道 `radaraddon:hitsfx`=1；主通道 377/251、ext 13 未改；无 NBT/SavedData；只新增 81 个 SoundEvent ID。
- [x] 与整合线冲突：`merge-tree` 对 `origin/integrate-20261014@b76003c7d` 只有 `AGENTS_HANDOFF.md`（交接行，合线时保留两边）。
- [x] 不变量：船坞坐标经 `BlastWorldPoint.worldOrNull` 换算，失败丢弃；本舰不报；不 pin/discard；只读已加载方块。

## 6 结果（执行者填）
- 第一批（11-17）：只交本卡 + 下载可行性（2.1）。未编码、未处理音频。
- 第二批（11-17，用户要求“模拟游戏环境测试”）：容器真游戏探针跑通 CBC 5.8.2 命中/入水/飞越/自带命中声取证（2.6），据此加 `HitSfxShotGate`、去重补 `BackupBlockHitEffects`、验收 1g。仍未编码；这是 CBC 行为“运行已验”，本卡音效本身全部“运行待验”。
- r2（11-17，审查 `review/sfx-hit-1-card`@ee29a0a58“修后可开工”后改卡）：M1 → 3.2-10 `StrafeImpactFx`:66 走 `HitSfxMute`；M2 → 3.2-3 为唯一入水出声源、3.2-5 原声只做回退；M3/M4/M5 → 3.2-1 改为 `clipAndDamage` 调用点单一 `@Redirect` 读最终结果 + `HitSfxCallTag`（早退逐条写明、舰炮 AP 只写标签）；M6 → 3.2-11 客户端回退表 `HitSfxFallback`；M7 → 3.2-6 判据写死。L1 仅水；L2 仅非 musket；L3 Bridge 再查 `OwnShipCbcBridge.transparent`；L4 飞越表上限与清理、换算失败丢弃、坐标改 double；L5 包条目用顶层类；L6 3.1 写明声速取舍；L8 3.2-8 写明有意叠加。2.2/2.4 按 8.1 更正行号与“:147 服务端”误述。第 4 段未改（1g 为审前追加，见第二批）。
- L7 落实计划（不改第 4 段，额外加）：台架另测 `delayTicks` 边界、`HitSfxMute` 真值表、`HitSfxFallback` 表、`HitSfxCallTag` 读后清空；4.5 真游戏日志统计“同一发入水/机炮命中，客户端声源数 = 1”（CBC 原声计数为 0）。
- r3（11-17，审查 8.5 @112c41c11：a5076050 上的复核，未含 r2）：M8 → 3.2-10 备用路径改为 `playBlockHitEffect` HEAD/RETURN 写/清 `HitSfxMuteContext` + Redirect 备用类内全部 9 处 `playAt`；`HitSfxShotGate` 键改（维度, 实体 id）并在停服/卸载清。M1–M7 已在 r2（03fba3d62）处理；8.5 提到的“备用路径静音但我们没报”由 3.2-1 单一挂点覆盖（草/土/石/水命中都经 `clipAndDamage` 调用点或 `onImpactFluid`）。

- **编码交付（11-17，用户“修就行”免复审开工）**：
  - 编译通过：仅限上面第 5 段所述范围；**Forge 全量 `reobfJar` 未做**。
  - 测试通过：离线台架、变异、资源校验（第 5 段）；r5 后 179/179、变异 18/18，真游戏复跑 5 行 active、结果同上（`run-hit7`）。
  - 运行已验（容器真游戏，Forge 47.2.0 + Create 0.5.1.j + **CBC 5.8.2**，测试模组 = 真 sfx 代码 + 替身，`tools/ai/sfx_hit/realgame/hitsfx/`，证据 `docs/ai/tasks/evidence/sfx-hit1-game-{on,off}-20261117.txt`）：
    - 开：服务端上报 RICOCHET 37、PENETRATE 147、NONPEN 553、SURFACE EARTH 611 / WATER 5 / WOOD 10 / CONCRETE 10；客户端实播我们的 390 个、21 种事件，含 `flyby_large_super_near`、`flyby_medium_super_near`；单弹闸挡掉 104 次；服务端每刻合并后峰值 18 条（≤48），客户端每刻新起声音峰值 14（≤16）；CBC 自带命中声（`projectile_impact`/`projectile_splash`/`wood_splinters`/数据驱动 `netherite_block.break`）0 次，客户端静音 805 次。
    - 关（`enabled=false`）：我们的声音 0；CBC 原声回来（`projectile_impact` 54、`projectile_splash` 4、`wood_splinters` 10、`netherite_block.break` 753）。
    - 首轮真游戏查出并修了混入同名字段串用（见 3.7）。
  - 运行待验：整合包 CBC 5.8.3edited / CBCMS 0.2.23 下混入是否命中；VS 船上命中（船坞坐标换算）；地面炮塔、RCWS 机枪、步兵三处的事件与关开关回退声；舰炮 AP 标签（`NavalApImpact`）；实际听感、音量平衡、多玩家专服；CBC 服务端方块破坏声与新声叠加（开时仍有 grass/metal/stone break 共 ~127 次）。
  - 未做：RCWS 机枪逻辑弹客户端飞越、入水跳弹 ×0.8、服务端每刻上限配置（见 3.7）。
  - 需要两端同一个 jar（新通道），双端全退再进；存档无需迁移。

## 7 风险与未知
- 版权：素材为商业游戏提取资产，仅按用户要求本地制作；只入库处理后的少量 ogg 与来源记录，不入库原包。是否可随整合包分发由用户决定。
- 整合包 CBC 是 `5.8.3edited`，本卡行号基于 5.8.2/5.9.0（代码审查 javap 核对两版一致）。`require = 0` 管注入点，**管不到 `@Shadow calculateBlockPenetration`**（配置 `required:true`），签名改了会崩溃（审查 R3）。**部署前检查（交 Grok，两步都要过才部署）**：
  1. 对整合包实际的 CBC jar 跑（类名不变，成员是 SRG/CBC 原名）：
     `javap -p -cp <cbc.jar> rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile | grep -E "calculateBlockPenetration|onImpactFluid|clipAndDamage"` → 应有 `ImpactResult calculateBlockPenetration(ProjectileContext, BlockState, BlockHitResult)`、`boolean onImpactFluid(ProjectileContext, BlockState, FluidState, Vec3, BlockHitResult)`、`void clipAndDamage()`；
     `javap -c -p -cp <cbc.jar> rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile | sed -n '/void clipAndDamage/,/^$/p' | grep -c calculateBlockPenetration` → `1`；
     `javap -c -cp <cbc.jar> rbasamoyai.createbigcannons.block_hit_effects.BlockHitEffect | grep 'HitSound.playSound'`、`… BackupBlockHitEffects | grep -c 'SoundEntry.playAt'`（5.8.2 为 9）、`javap -p -cp <cbc.jar> rbasamoyai.createbigcannons.network.CBCClientHandlers | grep playBlockHitEffect` 都在。
  2. 进游戏**开一发炮打方块、一发打水**后看日志（R2）：**服务端**日志 2 行 `[HITSFX] call-site redirect clipAndDamage active`、`[HITSFX] water inject onImpactFluid active`；**客户端**日志 3 行 `… mute redirect BlockHitEffect.playEffect active`、`… mute redirect BackupBlockHitEffects active`、`… context inject CBCClientHandlers.playBlockHitEffect active`（单人存档两者在同一个 latest.log）。**5 行齐全才部署**：只挂上一部分时会出现“CBC 原声被静音却没有替代声”或“舰炮入水无声”。缺行时整合会话决定：撤包，或在客户端配置里关开关——只缺客户端静音/上下文那几行时关 `replaceCbcHitSounds` 即可；缺服务端 `onImpactFluid` 或 `clipAndDamage` 行时要关 `hitSfx.enabled`（否则舰炮入水、命中会没声，因为原声已改为仅关闭时回退）。
- CBCMS 0.2.23 的 `AbstractDualCannonProjectile` 父类未核（云端只有 0.1.0）；若不继承 `AbstractBigCannonProjectile`/`AbstractAutocannonProjectile`，其命中声缺失（入水仍由第 3 条覆盖，若继承 `AbstractCannonProjectile`）。
- 整合包里其他 CBC 附属（CBC Nukes、Modern Warfare 等）是否存在未核；只要继承 CBC 基类且不覆盖 `calculateBlockPenetration` 就自动覆盖，覆盖了的不响。
- CBC 机炮 PENETRATE 只能用“调用前后方块是否变空气”推断，部分块（`PartialBlockDamageManager` 累积伤害）不会立刻破，记 NONPEN 属可接受偏差。
- 客户端飞越用实体 `xo→当前` 线段，客户端插值与服务端位置差 1 刻；高速弹（>40 格/刻）段长，近距判定仍成立但时机可能早/晚 1 刻。
- 每刻 48/24/16 上限为估计值；11-17 实测单门机炮 5 发/刻峰值 9 事件/刻，多门齐射与真实射速（≤15 档）待统计。
- CBC 服务端 STOP 分支自己放方块破坏声（`AbstractBigCannonProjectile` :251，实测 47 次），本卡不去掉，可能与 NONPEN/SURFACE 叠加，听感待验。
- 2.6 取证用 CBC 5.8.2，整合包 5.8.3edited 行为未核。
- 模组方块用自定义 SoundType（非原版常量）一律按 CONCRETE；钢质模组装甲若没有 CBC `spark_effect_on_impact` 标签，会出混凝土命中声而不是跳弹/击穿声（审查 8.8 低）。
- 新通道使未更新客户端连不上服务器（与其他独立通道一致），部署须双端同 jar 全退再进。

## 8 审查结论（审查者填，见 [REVIEW](../REVIEW.md)）
- 审查模型：Claude Opus 5.5（`claude-opus-5-5`），卡审（编码前），11-17
- 结论：**修后可开工**。架构方向可行（独立通道、服务端合并节流、客户端分层/延迟、纯类台架），但第 3 段有 3 处会**重复发声**、1 处**漏发声 + 静音**、2 处行号/语义错误需先改卡；必改项（M1–M7）改完由本审查者复审一次（只看第 3 段改动）再开工。第 4 段未改动。
- 核对方式：基线 `git merge-base origin/feat/sfx-hit-1 origin/integrate-20261014` = `733533d6` ✔；仓库源码逐行核对；CBC 自行从 Modrinth 下载 `createbigcannons-5.8.2-mc.1.20.1-forge.jar`（sha256 `66455fe5…190c9e`，与卡一致）用 CFR 0.152 反编译核对。

### 8.1 已证事实核对
- 属实：2.2 `clipAndDamage` 调用 :308、`calculateBlockPenetration` :183、结果 :209（PENETRATE 仅服务端）、hit effect 包 :224、大炮弹飞越 :119–133、机炮结果仅 BOUNCE/STOP :208、`onImpactFluid` :372（服务端发包 :401）、`BlockHitEffect.playEffect` :88 / `sound.playSound` :95、`CBCSoundEvents` :36–56；2.4 `MixinAbstractBigCannonProjectile` HEAD :43 / RETURN :125 及其早退分支；`NavalApImpact` :50/:97/:114/:137/:148/:164/:176/:263；`NavalFuzedShellProjectile`:69、`NavalApShotProjectile`:46、`NavalGunFx.splash`:87；`GroundTurretArmor`:55/:127；`CampaignCbcHits`:30；`RcwsRoundService`:182/:201/:213（`WorldShipRayHit.location` 与世界坐标 `p0` 直接比距离，可认定为世界坐标）；`SoldierFire`:61/:87/:111；主通道 377 / ext 13；`ModSounds` 111、`MianbaosModernwarfareModSounds` 49、`sounds.json` 168、`sounds/` 143；`NavalGunFxKinds` :28–33；`GroundGunLoader`:29。
- 有误（改卡时一并修正）：
  - `MixinAbstractAutocannonProjectile`：实际 :27 HEAD（enter）、**:37 RETURN**、**:47 HEAD 可取消**；卡写“:27/:37 HEAD、:47 RETURN”，第 3.2 条 2 写“RETURN :47”错。
  - 2.2“:147 服务端给弹道 3 格内玩家放机炮 flyby”：实为**客户端**（:132 `isClientSide && enableAutocannonFlybySounds`，:150 AABB 扩 3，:158 `playSound(player,…)`）。
  - 2.2“:251 STOP 时”：实为 `!blockBroken` 分支（STOP 或未破块的 BOUNCE 都放）。
  - `NavalGunFxClient` 的 `GENERIC_SPLASH` 在 :270（:268 是 `}`）；`GroundTurretArmor` 跳弹声在 :103（:100 是 `ricochets++`）。
  - 2.4 表“舰炮 AP 弹 … 是 `AbstractBigCannonProjectile` 子类，第 1 条对它要跳过”前提错：`NavalApShellProjectile.java:24`、`NavalApShotProjectile.java:61` **重写** `calculateBlockPenetration` 且不调 super，基类混入对它们根本不执行（同理 `NavalNukeShellProjectile`:53、`NavalLandingPodProjectile`:669、CBCMS `AbstractCannonTorpedoProjectile`）。

### 8.2 必改（场景 → 错误 → 修法｜严重度）
- **M1** CBC 机炮 AP/防空弹命中 → 现有 `MixinAutocannonImpactVisual`（client，HEAD 可取消）对 `createbigcannons:ap_autocannon/flak_autocannon` 取消 `playEffect` 并在 `client/StrafeImpactFx.java:66` 自己重放 CBC impact/deflect 声 → 第 10 条对 :95 的 `@Redirect` 永远不执行，CBC 声 + 我们的声**双响**（最常见的机炮连射场景）→ 第 10 条补：`StrafeImpactFx.block` :66 走同一静音判定（判定放纯类，台架覆盖）。｜高
- **M2** 舰炮 HE/AP 入水 → `NavalFuzedShellProjectile`:75、`NavalApShotProjectile`:52 都 `return super.onImpactFluid(...)` → 第 3 条 RETURN 混入照报 SURFACE/WATER，同时第 5 条客户端把 `GENERIC_SPLASH` 换成 `hit_surface_large_water_*` → **双响**，与“服务端不再另报”矛盾 → 二选一：第 3 条对已由 `NavalGunFx.splash` 处理的弹（`instanceof` 我们的 Naval 弹基类/实体命名空间 `radaraddon`）跳过；或删第 5 条替换改由第 3 条统一出声。卡里写死一种。｜高
- **M3** 重写 `calculateBlockPenetration` 的弹（我们的舰炮 AP/核弹/登陆舱、CBCMS 鱼雷、可能的 CBCMS 双联/其他附属）→ 第 1/2 条基类混入不执行，无我们的命中声；而第 10 条按命名空间 `createbigcannons/cbcmoreshells/radaraddon` 静音 CBC 原声 → 这些弹命中**完全无声**（第 7 段“覆盖了的不响”低估为缺声，实为静音）→ 推荐改挂点：在 `AbstractCannonProjectile.clipAndDamage` :308 对 `calculateBlockPenetration` 调用点做 `@Redirect`（仓库无 MixinExtras；现无其他混入改该调用点）读**最终**结果，一处覆盖所有子类；本舰穿过/履带等不报的分支在 HEAD 早退处给实体置一个 `@Unique` 瞬态标志，调用点读后清除；舰炮 AP 的 PLUG/RICOCHET/SHATTER 细分若需要，由 `NavalApImpact` 同样置标志而不是另报（第 4 条改成“只标注，不发送”，避免一发两报）。若坚持逐类挂钩，则第 10 条静音必须收窄到“已确认会上报”的实体类型白名单，并列出名单。｜高
- **M4** 机炮 HEAD 早退（战役部件 STOP :57、履带 :64、弹药库 STOP :81/:97）→ `cir.setReturnValue` 后 RETURN :37 不执行 → 第 2 条“同上”未写清哪些报 → 照第 1 条逐条写明（战役/弹药库 → NONPEN/SURFACE，履带 → 不报）；“调用前后变空气”须在 HEAD 把调用前状态存进 `@Unique` 字段，并写明该字段在早退分支也要清。M3 采用调用点挂钩则一并解决。｜中
- **M5** 本模组大炮弹撞受保护方块 → `MixinOwnCannonDestruction`（common 列表第 18 行，RETURN :26 可取消）会把 PENETRATE 改写为 STOP；它与第 1 条 RETURN 的执行先后无保证 → 可能报 PENETRATE 而实际停弹 → 用 M3 调用点读最终值，或把上报放到该混入改写之后，卡里写死。｜中
- **M6** 客户端 `hitSfx.enabled=false` → 第 5/6/9 条已在服务端/客户端删掉原声（`GENERIC_SPLASH`、`ANVIL_LAND`、`MUSKET_FLY_BY`），服务端不知道客户端配置 → 关闭后这些命中**无声**，验收 4.6“完全回到原声”做不到；第 10 条/M1 静音也须受 `enabled` 控制 → 改成：服务端照常发我们的事件（不再直接 `playSound` 原声），客户端 `enabled=false` 时按事件播放原版回退声；静音判定 = `enabled && replaceCbcHitSounds`。｜中
- **M7** 第 6 条地面炮塔 → `PENETRATE|NONPEN` 判据未定义，且 HE 弹（`GroundTurretArmor` :96 `he`）会同时有爆炸 → 写死：大口径非 HE → PENETRATE，小口径 → NONPEN，HE → 不报。｜中

### 8.3 建议（不阻断开工）
- L1 `onImpactFluid` 对岩浆也触发（`LiquidBlock`），`HitSfxProbe` 遇非水流体 → 不报。
- L2 第 9 条步兵：仅 `!musket` 时上报（:103 musket 接管时自带命中效果），与飞越规则一致。
- L3 TK-012：舰炮 AP 走重写方法，不经 HEAD 本舰穿过分支；无论 M3 选哪种，上报前须对本舰/本组船块不报（复用 `OwnShipCbcBridge.transparent` 或 HEAD 标志）。
- L4 `HitSfxClientGate` 的“每弹每听者一次飞越”表要随实体移除/客户端换世界/登出清理并设上限；服务端船坞→世界换算失败的事件直接丢弃，不以 2.8e7 坐标发包（float 精度也不够）。
- L5 网络包条目若用 record/数据类，按 AGENTS 用顶层类。
- L6 声速口径不一致：延迟用 17 格/刻（舰炮先例），飞越亚/超音速界用 5 格/刻（TK-008）；卡里注明是有意取舍，或请用户定。
- L7 第 4 段未覆盖 `delayTicks` 与 M1/M2 去重；执行者在台架/4.5 日志里**额外**加断言（不改第 4 段）：`delayTicks` 边界、静音判定纯类、同一发入水/机炮命中客户端只出一个声源（日志计数）。
- L8 RCWS 机炮逻辑弹 `RcwsShellFlight.impact` :131/:154 已放 `GENERIC_EXPLODE`，第 8 条再叠 MEDIUM 命中声可接受，但卡里写明是有意叠加。
- 版权：仓库为 private；按用户要求本地制作、不入库原包，与 naval_audio 先例一致，分发与否由用户定。

### 8.4 第 4 段验收评估
- 4.1–4.4 可证明、可离线测；4.2 变异集合合理。4.5 依赖 TK-017 环境，未做到须写“运行待验”。4.6 为人工项。
- 缺口：M1/M2 双响与 M3 静音只有 4.6 人工能发现，按 L7 补自动证据。

### 8.5 对 a5076050 增量的复核（原发于 `review/sfx-hit-1-card`@112c41c11，r2 合的是更早的 ee29a0a5，此处补回）
- 2.6 取证：探针与日志已入库，与反编译一致（客户端也跑 `calculateBlockPenetration`、:227 `blockBroken` 与 BOUNCE 无关、机炮无 PENETRATE）。接受为“CBC 行为运行已验（5.8.2）”。1g 为审前追加、未删改原验收，接受。
- `HitSfxShotGate`：方向正确。建议键用（维度, 实体 id），`ServerStoppedEvent`/`LevelEvent.Unload` 与 `HitSfxThrottle` 一起清。｜低
- **M8**：`BackupBlockHitEffects.backupSolidEffect`(:36)/`backupFluidEffect`(:47) 参数里**没有 `EntityType`**（只有 `ProjectileHitEffect`），在其内部按实体命名空间静音做不到；唯一调用方 `CBCClientHandlers.playBlockHitEffect`（5.8.2 :179；:196/:198 调备用、:201 调 `playEffect`）才有 `pkt.entityType()`。修法：对该方法 HEAD 记 `pkt.entityType()` 到客户端线程 `@Unique` 静态、RETURN 清；或在该方法内 Redirect 两个 `backup*` 调用。另 `backupFluidEffect` 还有 :105/:113/:121 `HOT_PROJECTILE_SPLASH.playAt`，卡只列到 :97，改为“该方法内全部 `playAt`”。｜中

### 8.6 r2（`03fba3d6`）复审 — 审查模型 Claude Opus 5.5（`claude-opus-5-5`），11-17
- **结论：修后可开工。** M1–M7、L1–L8 已按建议落实，核对如下；剩 3 条中等级局部问题（M8、N1、N2），执行者在卡第 3 段改完即可开工，**不再单独审卡**，代码审查时逐条核对。第 4 段：仅审前追加 1g，原验收未改 ✔。
- 已核通过：
  - M3/M4/M5 → 3.2-1：`clipAndDamage` 单一调用点 `@Redirect`。5.8.2 反编译该方法内只有 :308 一处调用 ✔；仓库现无混入改该调用点 ✔（`MixinOwnCannonDestruction` Redirect 的是 `calculateBlockPenetration` 内的 `setBlock`，不冲突）；虚调用照常分派到重写版本，能读到 `MixinOwnCannonDestruction` 改写后的最终值 ✔；HEAD 早退逐条写明 ✔；舰炮 AP 改为只写标签 ✔；L3 再查 `OwnShipCbcBridge.transparent` ✔。
  - M1 → `StrafeImpactFx`:66 走 `HitSfxMute` ✔；M2 → 入水唯一声源为 3.2-3，`NavalGunFxClient`:270 仅回退 ✔；M6 → 服务端不再直接放被替换原声、客户端 `HitSfxFallback` 回退、静音含 `enabled` ✔；M7 判据写死 ✔；L4 坐标改 double、换算失败丢弃 ✔；L6 写明有意取舍 ✔。
- **M8**（见 8.5）r2 未处理：3.2-10 第二个子项仍按实体命名空间对 `BackupBlockHitEffects` 静音，参数里拿不到实体类型；行号仍只到 :97。｜中
- **N1** 3.2-1“调用后变空气且结果 STOP → PENETRATE”未限定弹种 → 大炮 HE/榴霰弹、机炮防空/HE 弹 STOP 时在同一调用内 `onImpact`→`detonate` 起爆（CBC :254；我们的弹药库/战役分支也 `tryDetonateAt`），爆炸把命中块炸成空气 → 被误报为**击穿**（撕裂+碎片声叠在爆炸上）→ 推断只用于动能机炮弹白名单（5.8.2 为 `APAutocannonProjectile`、`MachineGunProjectile` 及其子类；`FlakAutocannonProjectile` 等会起爆的排除，5.8.2 无 `FuzedAutocannonProjectile` 类），其余 STOP 一律 NONPEN/SURFACE；台架加一例“引信弹 STOP+变空气 → NONPEN”。｜中
- **N2** `require` 自相矛盾：3.2-12 写 Redirect `require = 1`（失配即崩），第 7 段仍写第 10 条 `require = 0` + INFO。整合包实际是 5.8.3edited（未核），为音效功能让整包启动崩溃代价过高 → 统一为 `require = 0`，加载后各记一行 INFO“命中/未命中”（`RadarMixinPlugin` 或首次调用时），并把“5.8.3edited 上各 Redirect 命中”列入交 Grok 的部署前检查；第 7 段同步。｜中
- 低：`HitSfxCallTag` 写“服务端线程单槽”——单人游戏里集成服与客户端是两个线程，而 `NavalApImpact`、各 HEAD 分支在客户端也会执行；写入处一律限 `!isClientSide`（或用 `ThreadLocal`），台架覆盖“客户端写入不影响服务端读取”。

### 8.7 开工依据（执行者记）
- 用户 11-17 原话“修就行”：M1–M8 按 r2/r3 修完即开工，不再复审卡（审查会话已通知停止）。代码交付后的代码审查另按 REVIEW 进行。
- 8.6 的 N1/N2/低三条在 r5 处理（见 3.7）。卡审结束；代码审查另开会话，结论写 8.8。

### 8.8 代码审查（`feat/sfx-hit-1`@507705bf7）— 审查模型 Claude Opus 5.5（`claude-opus-5-5`），11-17
- **结论：修后可合。** 无阻断；架构按 3.2 落实，台架可信。必改 4 条（R1–R4，执行者修，修完本审查者复审一次，只看改动）。第 4 段未删改 ✔。
- 交付物：分支已推送，远端 = 507705bf7 ✔；`merge-base` = 733533d63 = 卡头基线 ✔；第 5 段提交号仍写 `8fe108fa6`（r5 之后头是 507705bf7，第 6 段已记 r5），合线时更正｜低。
- 反查测试（审查容器实跑）：`test_hit_sfx.py` 179/179 + 源码约束 ok；`--mutate` 18/18 杀死；`--only=bounce-maps-to-nonpen` 在变异代码上 `FAIL 1b steel bounce`、`FAIL L7 tag default`（177/179）✔；`verify_hit_audio.py` PASS（216 文件、3.78 MB、81 事件）；`workspace.py check` PASS。断言对的是卡要求（1e 恰 48 且全最高优先级、1f 第 4 刻播、1g 单弹闸）✔。**缺陷**：源码约束里主通道包数检查是恒假式（`regs != len(同一正则)`），4.4“包数仍 251”实际没断言；事实本身成立（`RadarAddonNetwork`/`ExtNetwork` 对基线零改动，审查已核）→ 改成数 `registerMessage` 与 251 比｜低。
- CBC 签名核对（审查自下 Modrinth 5.8.2 sha256 `66455fe5…190c9e` 与 5.9.0 `2d47b9dd…221cb`，javap）：两版 `clipAndDamage` 内都只有 1 处 `invokevirtual calculateBlockPenetration`（字节码 553，接收者 `aload_0`，所以处理器里用 `this.` 调等价）；`calculateBlockPenetration` 都是 `protected abstract (ProjectileContext, BlockState, BlockHitResult)ImpactResult`；`onImpactFluid`、`CBCClientHandlers.playBlockHitEffect(Packet)` static、`BlockHitEffect$HitSound.playSound(Level,6×double,ProjectileHitEffect)`、`BackupBlockHitEffects` 两方法签名与 9 处 `SoundEntry.playAt`、`pkt.entityType()` 两版一致。5.8.3edited 夹在两者之间，签名成立的可能性高，但仍是“运行待验”。
- 混入成员：5 个新混入 `@Unique` 用专属前缀（`radar$hsfxHit*`/`hsfxFluid*`/`hsfxMute*`/`hsfxBackup*`/`hsfxCtx*`），与同目标 `AbstractCannonProjectile` 上 Munition/TorpedoNet/TurretArmor/TrackScope/Gas、`BlockHitEffect` 上 `MixinAutocannonImpactVisual`（`radar$looked/warned`）均不重名 ✔；5 个都不 import 本模组，一律 `Class.forName(…, 模组类加载器)` 反射 ✔；全部 `require = 0` ✔。
- 试合并：`merge-tree` 对 `origin/integrate-20261014`@b76003c7 只有 `AGENTS_HANDOFF.md` 文字冲突；两边共改只有 `工作经验/INDEX.md`、两份 lang（自动合并）；整合线新增改动不碰 `clipAndDamage`/`onImpactFluid`/`playBlockHitEffect`/`GENERIC_SPLASH`/`ANVIL_LAND`/`MUSKET_FLY_BY`，无语义冲突。合并树上台架 179/179、音频 PASS、`workspace.py check` PASS。

#### 必改（场景 → 错误 → 修法｜严重度）
- **R1** 整合包里另有模组（CBC 附属 / 5.8.3edited 魔改本身）在 `clipAndDamage` 同一调用点也用 `@Redirect` → 我们的 Redirect 默认优先级 1000；Mixin 对同一调用点的后到 Redirect：先到者优先级 ≥ 后到者就**跳过后到者**（只打 WARN），后到者若是 `require ≥ 1`（大多数模组 `defaultRequire = 1`）就**轮到对方模组启动崩溃**——我们的音效功能会把别的模组弄崩；同优先级谁先谁后取决于配置加载顺序。→ `@Mixin(value = AbstractCannonProjectile.class, remap = false, priority = 500)`（只给 `MixinCannonProjectileHitSfx`）：低优先级先应用，任何默认优先级的 Redirect 都会覆盖我们而不报错，我们这边 `require = 0` 静默失效、部署检查少一行即可发现。对方用 MixinExtras `@WrapOperation` 则能与我们串联，不冲突。云端无整合包 jar，是否真有冲突未核｜中。
- **R2** 部署前检查写错位置 → 第 7 段写“整合包**客户端**日志里应有 5 行 active”；但 `clipAndDamage`、`onImpactFluid` 两行只在**服务端**线程首次命中时打印（专服在服务端日志），另 3 行在客户端日志；且每行都要“真打一发”才会出现（首次调用时才打，不是加载时）。按卡执行会在专服环境把“服务端挂上了”误判成“没挂上”，或在没开炮时判全缺。部分挂上（客户端静音挂上、服务端上报没挂上）时的后果：CBC 原命中声被静音且无替代声、舰炮入水无声（`NavalGunFxClient` 已改成仅关开关时播）。→ 第 7 段改为：专服日志 2 行 + 客户端日志 3 行，开一发 AP 打铁块、一发打水面后看；**5 行不齐不部署**（或该版本把 `replaceCbcHitSounds` 默认改 false 再部署）。并加一条一次性 javap：`javap -p -cp <整合包 CBC jar> rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile | grep calculateBlockPenetration` 签名须与上面一致（见 R3）｜中。
- **R3** `require = 0` 不覆盖 `@Shadow` → `MixinCannonProjectileHitSfx` 的 `@Shadow calculateBlockPenetration` 若在 5.8.3edited 改了名/参数，`mixins.radaraddon.json` 是 `"required": true`，影子解析失败抛 `InvalidMixinException`，`AbstractCannonProjectile` 加载即崩（整个 CBC 不可用），与 3.2-12“失配不能崩服”不符。5.8.2/5.9.0 签名一致，概率低。→ 不必改代码，但 3.2-12/第 7 段如实写“Redirect 失配不崩；影子方法失配会崩，部署前 javap 核对（R2 那条命令）”｜中（文档承诺不实）。
- **R4** 客户端闸上限 16 对飞越不生效 → `HitSfxFlybyClient` 直接调 `HitSfxClient.play`，只过 `firstFlyby` 不过 `GATE.allowPlay`；每刻最多查 128 个弹，大口径远界 48 格。多门炮/多挺机炮从玩家身边扫过（多人对射常见）→ 同刻几十个飞越声，加上延迟命中声在**播放时刻**扎堆（闸按收包刻计，`playDelayed` 不计），可顶到声道池（247）挤掉别的声音；4.5“客户端每刻播放 ≤16”由代码保证不了（实测 14 只因弹少）。→ 飞越也走 `allowPlay`（或单独每刻 ≤4–6 的飞越闸），台架加“一刻 40 个飞越 → ≤ 上限”｜中。
- 多人场景结论（整合会话第 4 点）：服务端每 level 每刻合并后 ≤48、每玩家每刻 ≤24（包 ≤24 条约 0.8 KB，按 20 刻/秒每玩家最多 ~16 KB/s），按玩家距离筛，各客户端独立限流；修完 R4 后客户端每刻新起声音 ≤16（含飞越）。闸都在单线程上（服务端主线程 / 客户端渲染线程），`HitSfxCallTag` 写入均限 `!isClientSide` ✔。

#### 建议（不阻断）
- L1 静音波及非水流体：`backupFluidEffect` 里熔岩（`HOT_PROJECTILE_SPLASH`）、蜂蜜、巧克力、熔融铸铁/青铜/钢的入液声也被静音（按实体命名空间），而 `cbcFluid` 只报水 → 开着时这些入液**无声**。→ 上下文槽同时记“是否水”（`playBlockHitEffect` 的包里有方块状态）或在 `backupFluidEffect` HEAD 判 `FluidTags.WATER`，非水不静音｜低。
- L2 步兵飞越不看 `hitSfx.flyby`：`HitSfxClient.receive` 对 FLYBY 事件不查 `flyby()`，关飞越后步兵仍放我们的“啪”，且不回退 `MUSKET_FLY_BY`｜低。
- L3 材质：模组方块自定义 `SoundType`（非原版常量）一律 `OTHER → CONCRETE`，没打 `createbigcannons:spark_effect_on_impact` 标签的模组钢板只出 SURFACE（无跳弹/击穿声）。可加兜底：`getBreakSound()` 的 ID 含 metal/iron/steel/netherite/copper → STEEL｜低。
- L4 `HitSfxShotGate.forget` 未被调用，卡 3.1 写的“弹移除时清”实为只按 160 刻修剪；无害，卡或代码二选一对齐｜低。
- L5 `HitSfxClient.playFallback` 三元两支都是 `HOSTILE`（无行为差，删三元）｜低。
- CBC 服务端 STOP 分支方块破坏声仍叠加（r5 日志 grass.break 98 等），卡第 7 段已列，听感待 4.6。

#### “运行已验”证据可信度
- 可信的部分：真 `sfx/hit/*`、三个客户端类、5 个新混入在真 Forge 47.2.0 + Create 0.5.1.j + CBC 5.8.2 单机里运行；5 行 active、三种结果与入水、飞越、服务端合并峰值 16、客户端峰值 14、开/关两次对照（开时 CBC 命中声 0、关时回来）都有日志；首轮还真查出同名 `@Unique` 串用并修掉——说明这不是摆样子的测试。可以认定“纯类链路 + 5 个混入在 CBC 5.8.2 单机下工作”。
- 不覆盖的部分（仍属运行待验，不能外推）：① 测试模组的混入配置只有这 5 个、没有 `RadarMixinPlugin`/refmap，与同目标的另外十多个本模组混入（`MixinAbstractBigCannonProjectile` HEAD 早退、`MixinOwnCannonDestruction`、`MixinAutocannonImpactVisual`+`StrafeImpactFx` 的 M1 路径、TurretArmor/TorpedoNet/Munition）**没有同场**；② VS/履带/本舰/`BlastWorldPoint` 都是替身，船坞坐标换算与 TK-012 本舰不报未跑；③ CBC 5.8.2 ≠ 5.8.3edited，无 CBCMS；④ 集成服单人，未测专服/多人；⑤ OpenAL 空设备，只证明“发起了播放”，听感、音量、爆音未测；⑥ 地面炮塔、RCWS、步兵、`NavalApImpact` 标签与关开关回退声未跑。整体：**中等可信**，足以支撑“修后可合”，不能替代 4.6 与整合包部署前检查。

### 8.9 执行者对 8.8 的处理（r6）
- 代码修改提交 `54a1e261f`。R1 `priority = 500`；R2/R3 第 7 段部署检查重写（服务端 2 行 + 客户端 3 行，开炮后才出，5 行齐全才部署；整合包 CBC jar javap 核对 `@Shadow` 目标）；R4 客户端闸按起播刻计数、飞越走同一上限（台架 R4 两例 + 变异）。
- 低：非水液体不静音；关飞越时步兵回退原声；包数断言改真；自定义 SoundType 记风险；第 5 段提交号更新。
- 请复审第 3、5、7 段与对应代码（`HitSfxClientGate`、`HitSfxClient`、`HitSfxFlybyClient`、`HitSfxMuteContext`、`MixinCbcHitEffectContext`、`MixinCannonProjectileHitSfx`）。

### 8.10 复审（`feat/sfx-hit-1`@81d1a9a74，代码 `54a1e261f`）— 审查模型 Claude Opus 5.5（`claude-opus-5-5`），11-17
- **结论：通过（可合）。** R1–R4 全部落实，低级建议已处理；无新的阻断/高/中问题。第 4 段未删改 ✔；8.8 原文未改（仅末尾空行）✔。
- 核对：
  - R1 ✔ `MixinCannonProjectileHitSfx` `@Mixin(..., priority = 500)`，只加在调用点 Redirect 这一个混入上。
  - R2/R3 ✔ 第 7 段改成两步：先 javap 核对整合包 CBC jar（含 `@Shadow` 目标签名、`clipAndDamage` 内调用次数 = 1、两个静音目标），再开炮看日志（服务端 2 行 + 客户端 3 行，5 行齐全才部署）。命令与我在 5.8.2/5.9.0 上跑的一致。r6 证据里 2 行出自 `[Server thread]`、3 行出自 `[Render thread]`，与新写法相符。
  - R4 ✔ `HitSfxClientGate.allowPlay` 按起播刻（收包刻 + 距离延迟）计数，单元格窗口改用 `|Δ|`，支持延迟声乱序；`HitSfxFlybyClient` 飞越也走 `allowPlay`。台架新增“30 条同一起播刻 → 16”“下一刻有空位”，变异 `client-gate-counts-receive-tick` 被杀。表修剪（`playedAt` >256 删 64 刻前、`cells` >4096）有界 ✔。
  - L1 ✔ `MixinCbcHitEffectContext` 读 `pkt.blockState()`（5.8.2/5.9.0 javap 均有此访问器），非水 `LiquidBlock` 记 `replaced=false`，静音入口先查 `replaced()`；`exit` 清两项 ✔。L2 ✔ 飞越事件在 `flyby=false` 时走回退表（步兵 → `musket_fly_by`）。包数检查改为真断言 `== 251` ✔。L3 记入第 7 段风险 ✔。
- 审查环境实跑：`test_hit_sfx.py` 182/182 + 源码约束 ok；`--mutate` 19/19；`verify_hit_audio.py` PASS；`workspace.py check` PASS；`merge-tree` 对 `origin/integrate-20261014`@b76003c7 仍只有 `AGENTS_HANDOFF.md` 文字冲突。r6 真游戏证据：客户端每刻起播峰值 12（≤16）、5 行 active 齐全、服务端合并峰值 18。
- 遗留（低，不阻合，合线时顺手改）：
  - 3.2-12 仍写“失配不能崩服”，与第 7 段 R3 说法矛盾；改成“注入点失配不崩，`@Shadow` 失配会崩，见第 7 段 javap 检查”。
  - 第 7 段“缺行时关 `replaceCbcHitSounds`”只能恢复 CBC 原命中声；若缺的是服务端 `onImpactFluid`，舰炮入水仍无声（`NavalGunFxClient` 只在 `enabled=false` 时放 `GENERIC_SPLASH`），这种情况应关 `hitSfx.enabled`。
  - 飞越先 `firstFlyby` 后 `allowPlay`：被上限挡掉的那一发之后不会再响（有意丢弃，可接受）。
  - L4（`ShotGate.forget` 未用）、L5（回退三元）未改，无行为影响。
- 仍属运行待验（8.8 证据可信度一节不变）：整合包 5.8.3edited/CBCMS、与本模组其他混入同场、VS/本舰/履带、专服/多人、听感（4.6）；部署按第 7 段两步检查执行。
