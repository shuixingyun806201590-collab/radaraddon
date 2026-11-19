# TK-013 CBC 大炮怎么用：组装、瞄准、装填、开火、炮弹和引信（首都防空的准备）

- 状态：反编译 CBC 5.8.2（Modrinth 官方 jar，CFR）通读；项目包里是 5.8.3edited，差异未核｜首次：2026-11-05
- 关键词：`CannonMountBlockEntity` `setYaw` `setPitch` `assemble` `PitchOrientedContraptionEntity` `MountedBigCannonContraption` `MountedAutocannonContraption` `Connections` `onPlace` `CannonMountPoint` `bigCannonInsert` `autocannonInsert` `setFireRate` `FIRE_RATES` `proximity_fuze` `FuzeTimer` `flak_autocannon` 高射炮 防空 近炸 定时引信 组装不上 炮座倒挂
- 牵涉模块：`campaign/CampaignGepardGun`（生成弹）、`rcws/GunPodCbc`、`ai/ground/gun/GroundTurretMount` `GroundGunLoader`、`ai/ground/body/GroundTankBuild` `GroundTankLayout`、`campaign/city/CityFlak` `CityBlocks`、`mixin/cbc/*`
- 相关：经验 [地面炮塔](../lessons/ground-turret.md)、[炮塔组装](../lessons/ground-turret-assemble.md)、[吊舱 CBC 弹](../lessons/gun-pod-cbc.md)；卡 [CITY-25](../../docs/ai/tasks/2026-11-05-city25-capital-flak.md)

## 用途
用户 11-05：CITY-25 的装饰炮"好像不是这么用的"，以后要做首都防空，先把 CBC 拆清楚。下文是源码事实（路径都在 `rbasamoyai/createbigcannons/` 下）。

## 一门炮是怎么成的
- 炮座 `cannon_mount`：
  - `facing`：水平四向，是炮口方向；
  - `vertical_direction=down` 是直立炮座，`up` 是倒挂（CITY-25 第一版写反了，已改）；
  - 直立时炮在炮座上方 2 格（`relative(vertical,-2)`），炮轴必须和 `facing` 同轴，否则静默不组装。
- 炮件：
  - 同一材质，完整件（不是 `unbored_*`/`incomplete_*`）；后膛关闭；
  - 方向件朝炮口：螺式后膛、炮尾端、机关炮后膛。
- **连接**：
  - 程序 `setBlock` 放的炮件不会相连。CBC 只在玩家用物品放置时调 `BigCannonBlock.onPlace`，而铸铁、青铜、钢的 `connectsInSurvival` 都是 false；
  - 必须对每块调 `BigCannonBlock.onPlace(level,pos)` 或 `AutocannonBlock.onPlace`，或者写 BE NBT `Connections:["north","south"]`（朝相邻炮件的面）；
  - 少了就从起点断开，报 `invalidCannon`。
- 组装：
  - 炮座背面（`facing` 反向）给红石，上升沿组装，下降沿拆开；
  - `assemble()` 是 protected，代码要用 invoker 或反射；
  - 组成后炮是实体 `PitchOrientedContraptionEntity`（`createbigcannons:pitch_contraption`），`mount.getContraption()` 取。区块重载后在它 tick 前为空，要按位置搜实体。
- 固定炮座 `fixed_cannon_mount` 只能 ±45° 微调，没有设角接口，不能做防空。

## 瞄准
- `CannonMountBlockEntity.setYaw(float)`、`setPitch(float)` 是公开的，每 tick 抄给炮实体，下一 tick 按限位夹住；不需要传动轴。
- 正俯仰角是仰角。
- 限位来自数据包 `data/<ns>/cannon_mounts/block_entities/cannon_mount/...`，与材质无关：

  | 炮 | 直立炮座 仰/俯 | 倒挂炮座 仰/俯 |
  |---|---|---|
  | 大炮 big_cannon | 60/30 | 15/90 |
  | 机关炮 autocannon | 90/45 | 30/90 |

  所以**大炮最高只能仰 60°**，机关炮能打到天顶。
- 实际炮膛方向：`poce.applyRotation(Vec3.atLowerCornerOf(initialOrientation.getNormal()), 1f)`，CBC 开炮用的就是它（地面坦克用 `toGlobalVector(…,0)` 读回，同理）。

## 装填和开火
- **大炮**：
  - 只有速射闩能装在已组装的炮上：`CannonMountPoint.bigCannonInsert(stack.copy(), false, contraption, poce)`，先弹后药筒，每次冷却 40 tick。模拟模式会改你传入的 stack，所以传副本；
  - 别的闩要在组装前装好，或者直接写进 contraption（`cannonBehavior().loadBlock` + `writeAndSyncSingleBlockData`）；
  - 开火：`poce.tryFiringShot()`，或开火面红石上升沿。`fireShot` 本身没有冷却；
  - 初速（格/tick）= 装药总威力：火药包每个 2，大药筒 2×Power（最多 4 级 = 8）。炮管长短只影响卡弹和散布；
  - 安全装药 = min(材质, 炮闩)。速射闩只扛 2，而开火走的是装药总和，所以速射闩上的大药筒容易炸膛；
  - 失败默认开着：炸膛 0.2/0.5、卡弹 0.25。
- **机关炮**：
  - 后膛有 5 发缓冲加一个弹匣，弹匣默认装 16 发（机枪弹 64 发）；
  - 喂弹：`CannonMountPoint.autocannonInsert(容器副本, …)`，或 `breech.setMagazine` / `getInputBuffer().add`，或 Forge 的 ITEM_HANDLER 能力（炮座、延长件、偏航控制器都转发）；
  - 射速：`breech.setFireRate(1..15)`，冷却表 `{120,80,60,48,40,30,24,20,15,12,10,8,6,5,4}` tick，即 10–300 发/分；
  - 默认档是 7（50 发/分）：用 invoker 组装后，一有弹就开打。炮座上任何真实的红石变化都会把射速改回实际信号；
  - 复进簧只是动画；`handle=true` 是人操纵的，炮座不能转它，防空要 false；
  - 速度 = base + 每节加速 × min(节数, 上限)。钢炮最多 7 节，3+1.5×4 = 9 格/tick，寿命 60 tick，约 400 格；铸铁、青铜更短。

## 炮弹和引信（对空）
- 机关炮弹：
  - `ap_autocannon` 伤害 14；
  - `flak_autocannon` 直击 10，引爆威力 2 + 15 片弹片（每片 6，散布 0.25）；
  - `machine_gun_bullet` 伤害 8；
  - 都是 g = −0.025，阻力 0.01（线性，每 tick 约减 1%）。
- 高射弹没装引信时永远不炸，等于一颗 10 伤害的实心弹。
  - 引信放在弹物品 NBT `Fuze`（是个物品）；在药筒里是 `Projectile.tag.Fuze`；
  - 曳光：`Tracer`。
- 引信：
  - 定时：`FuzeTimer`（tick，界面 1–495）；
  - 近炸：飞满 5 tick 才解除保险；
  - 着发：耐久 3，引爆概率 0.67；
  - 延时着发、线控（只在放置后的方块上有用）。
- **近炸引信对飞机很弱**：
  - 只在弹道两侧约 1 格内的实体里检查；
  - 侧向探测轴是"弹头方向 × 竖直向上"，没有归一化。仰角越大探测网越窄，**竖直射击时只剩中线**；
  - 弹片锥用同样的轴，竖直时也不散开（`ProximityFuzeItem.onProjectileClip`、`CBCProjectileBurst.spawnConeBurst`）。
- 大炮弹没有专门的高射弹：
  - 榴霰弹 50 片，每片 8，散布 0.6；
  - 榴弹威力 8；
  - 穿甲弹是弹底引信，只有定时引信管用；
  - 都可以装定时引信。
- 伤害：
  - 直击伤害固定，不随速度变；
  - 伤害源没有攻击者，不记击杀；
  - 开火不叠加炮座或船的速度；
  - 方块破坏受服务端配置 `damageRestriction` 控制（默认 ALL_DAMAGE）。
- CBC 源码里没有任何 VS 引用：打船靠 VS 对 `Level.clip` 的钩子，本卡没有验证。

## 首都防空的两条路
1. **实体炮**：
   - 真放炮座和炮件，补 `Connections`，组装后用 `setYaw`/`setPitch` 跟踪目标，喂弹，`setFireRate` 或 `tryFiringShot` 开火；
   - 地面坦克（GV-3/9）已经这样做过一门大炮；
   - 好处：炮真的转、真的打，玩家能拆能抢；
   - 代价：区块要加载、实体要找回、要自己解提前量，还得处理炸膛。
2. **生成弹**：
   - 炮只是摆设，开火时由我们从炮口生成 `flak_autocannon`，带引信和曳光（猎豹防空炮 `CampaignGepardGun` 就这样）；
   - 便宜稳定，但炮管不会跟着目标转。
3. **建议**：
   - 首都防空用机关炮实体炮：仰角能到 90°，有弹匣，射速可调；
   - 引爆由我们自己判距离：近炸引信对飞机太弱，可以用定时引信按目标距离设 `FuzeTimer`，或用生成弹路线自己引爆；
   - 重炮（大炮）最高仰 60°，只适合打低空或远距离。

## CITY-25 装饰和正规用法的差别
- 炮件是竖着堆在炮座上的，不在炮座上方 2 格，也没写 `Connections`，所以组装不起来。这是有意的：只当装饰，不会被玩家一键组装成真炮。
- 第一版炮座是倒挂状态（`vertical_direction=up`），已改成直立。
- 以后做实体防空炮时，按上面"一门炮是怎么成的"重建，不要沿用装饰炮的摆法。

## 坑
- 组装失败多半是静默的：位置不对、轴不对都直接 return。看 `getLastAssemblyException()`。
- `bigCannonInsert`、`autocannonInsert` 会改动或保存你传入的 stack，一律传副本。
- 机关炮默认射速 7；炮座上的真实红石会覆盖代码设的射速。
- 区块重载后 `getContraption()` 为空，要等实体 tick 后重新挂上，或者自己搜实体。
- 项目包是 5.8.3edited：动手前先用包里的 jar 核对这些方法还在不在。
- 自己的炮座装配体（ROT-2b `MountedGiantContraption`，5.8.2 反编译 + 容器实测）：
  - 拆炮前 `resetContraptionToOffset` 把俯仰归 0、偏航归装配时的朝向，方块原样放回、`StructureTransform` 是单位变换；别的 Create 装置（轴承）转着放下时才需要 `ITransformableBlockEntity` 转方块实体里存的偏移和朝向。
  - 装配体的 `tick(Level, POCE)` 两端都跑；方块实体放进 `presentBlockEntities`，改了用 `BigCannonBlock.writeAndSyncSingleBlockData` 写回 `blocks` 并发给客户端（客户端 `be.load`，此时 `level` 已设）。
  - TAOV 火控器开火是同一刻 `onRedstoneUpdate(…, 15)` 再 `(…, 0)`：只跟着信号电平开关的连射炮会一发不打，要认上升沿给一段点射。
