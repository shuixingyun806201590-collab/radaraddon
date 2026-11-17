# LIMB-4 步行机外观模型与受伤损毁（辅助会话；控制归 LIMB-3）

> 给执行者：这张卡就是你的提示词。第 3 段的分工与接口已定；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：进行中（11-17 执行会话开工：风格方案已出、命中路径已查清，等用户挑风格 / 确认损毁规则）
- 来源：用户 11-17 原话：“那就尝试额外做一个关节方块 其次就是你再开一个复制会话 这个会话会辅助你制作外观模型和受伤损毁和之前的履带类似。你主要是来做步行机的控制部分”；参考图：2D 机甲游戏“百足之虫”的多足步行机（灰色桁架腿段、橙色管线、圆形关节盖、脚掌）
- 执行：Claude Opus 5.5（用户指定的复制会话）；允许替代：无
- 准入：能推送 GitHub；能跑容器真客户端（`tools/ai/limb/realgame/`，见其 README）；无 `libs/` → 编译证据用全源 javac 与基线比对
- 审查：Claude Fable 5.1 / 最高（CBC / 爆炸钩子、新实体、新 NBT、新 Registry ID）；不是执行会话
- 基线：`feat/mech-limb@` 本卡提交（见通知）｜分支名：`feat/mech-limb-art`（从 `feat/mech-limb` 开，定期 **merge** `feat/mech-limb` 进来，不 rebase；不合整合线）
- 部署：本卡不部署
- 相关技术卡：TK-013（部件实体）；履带损毁 [TR-4](2026-10-29-tracks-tr4.md)、[巨型履带 GT-1](2026-11-12-track-giant.md)；经验 `工作经验/INDEX.md` 里“履带 / 部件实体 / 步行机”各条
- 不许碰：LIMB-3 控制文件（`limb/` 下 LimbLeg、LimbKinematics、LimbJoints、LimbGait*、LimbWalk*、LimbAdapt、LimbLegControl、LimbSupport、LimbPose、LimbFootContact、LimbFootSpec、LimbGround*、LimbHeading、LimbAssembler、LimbChain；`vs2/VsFootInducer`；`tools/ai/test_limb_walk.py`）；既有 Registry ID / NBT 键（只追加）；吊机（`crane/rig/*` 的吊机行为不能变）

## 1 目标与玩家可见结果
- 步行机有成套的外观：关节（1/2/3/5 铰链与 LIMB-3 新加的大角度关节 `limb_joint_wide`）、腿段（桁架梁）、脚掌、髋座（底座），风格统一（参考图：灰色桁架、橙色管线、圆形关节盖）。腿段 / 脚掌是普通装饰方块（组装后随腿一起动），玩家用它们搭腿。
- 受伤损毁（规则沿用履带 TR-4，用户当时选的：能打坏的 = 大炮穿甲弹、机炮穿甲弹、破甲射流；修理 = 只要扳手、不耗材料；另需用户确认是否沿用）：腿的部件被打中掉血 → 受损外观（裂纹、火花、冒烟）→ 打坏：该腿不可用（`LimbDamage#usable` 为 false），被打坏处以外的腿段作为物理实体掉落（同履带被打断甩出 / 负重轮掉落）；扳手修复回满。
- 走路中断腿：其余腿停下站住（控制会话已接好 `LimbWalk.legLost`，之后改为用剩下的腿重新规划）。

## 2 已证事实
- 腿组装后是 `CranePartEntity`（部件实体，不进 VS 碰撞），不是船上的方块；履带的命中钩子打的是船上的方块（TR-4），**部件实体能否被 CBC 炮弹命中、命中走哪条路，需执行者先查清**（反编译 / 实机），写进第 7 段再定实现。
- 铰链模型由 `tools/ai/limb/hinge_models.py` 生成，`test_limb.py` 检查资产与生成器一致（“hinge models / blockstates / item models / loot tables are what tools/ai/limb/hinge_models.py writes”）。
- 每条腿的状态在其底座方块实体 `LimbBaseBlockEntity`；LIMB-3 已加接口（`d9d001b29` 之后的提交）：`LimbDamage`（本卡独占，存根：永不受损）、`LimbBaseBlockEntity#damage()` / `#legUsable()`、NBT 键 `LimbDamage`（只在有损伤时写）、`LimbWalk.legs` 只取可用腿、`LimbWalk.legLost(level, pos)`。

## 3 设计（分工与接口定死；外观与损毁细节由执行者出方案、用户挑）
- 本卡独占：`limb/LimbDamage.java` 及新建的 `limb/damage/*`、新外观 / 装饰方块的类、`assets/radaraddon/{models,textures,blockstates}` 里的 limb 资产、`tools/ai/limb/hinge_models.py`（`limb_joint_wide` 的占位资产由 LIMB-3 先加，之后归本卡重做外观）、limb 的 lang 条目、损毁音效 / 粒子。
- 可动但要最小：`LimbBaseBlockEntity`（只在需要时加命中 / 修复入口的一两个方法，标 `// LIMB-4`；状态放 `LimbDamage`）；`LimbRegistry`（只追加）；`tools/ai/limb/realgame/LimbGameTest.java.txt`（只在文件末尾加新场景 `X` 和一个分派分支）；`tools/ai/test_limb.py`（追加检查）；部件实体渲染 `crane/rig/CraneRigRenderer` 等（吊机外观不变）。
- 打坏一条腿时：先改 `LimbDamage` 状态并同步客户端，再调用 `LimbWalk.legLost(level, basePos)`（服务端）。修好后不需要通知控制（下次 `walk` 自动包含它）。
- 明确不做：控制 / 步态 / 物理（LIMB-3）；部署；合整合线。

## 4 验收（不许删改；要改先在卡上申请）
- 外观：给用户 2–3 套风格方案（截图 / 网页预览，像履带的 JS 预览），用户挑定后做全套；每个模型无 z-fighting（`tools/ai` 现有检查或同法），实机截图里姿态正确（组装、站立、走路中）。
- 新方块：Registry ID 只追加；`test_limb.py` 资产一致性检查覆盖新方块；顶层类。
- 损毁：离线单元（掉血、状态转换、修复、NBT 往返、旧档无键 = 完好）；实机场景 `X`：四足站着，一条腿被穿甲弹打坏 → `legUsable` 为 false、腿段掉落为实体、其余腿停住站稳（控制会话的 `legLost`）；扳手修好 → `walk` 再次带上它；机枪 / 爆炸 / 破片不伤（若用户沿用 TR-4 规则）。
- 回归：`test_limb.py`、`test_limb_walk.py`（不改它，只跑）、实机全场景 A–F + W + N 全过。
- 游戏内检查项（交整合）：打坏 / 修复 / 存档重进后状态保持；多人时客户端看到的受损外观一致。

## 5 自检
- [ ] 已推送 `feat/mech-limb-art`，提交号：
- [ ] 全源 javac 与基线比对
- [ ] test_limb / test_limb_walk / 实机全场景通过数
- [ ] 协议 / 存档键 / 注册 ID 改了什么（只追加）
- [ ] 与 `feat/mech-limb` 冲突文件

## 6 结果（执行者填）
- 11-17 用户答复：损毁**沿用 TR-4**（能打坏 = 大炮穿甲、机炮穿甲、破甲射流；机枪 / 爆炸 / 破片不伤；修理只要扳手、不耗材料）。
- 11-17 外观方向（用户原话）：“要么就是黑暗工业风 要么就是机械动力的风格”；“最好是方块居多 不要有圆滑的圆 圆更多是多边形”。预览 `art/limb/preview/styles.html`：A 黑暗工业、B 机械动力（第二版：木芯机壳 + 齿轮箱关节 + 传动杆，第一版用户说“没看出来哪里参考了机械动力”）。待用户挑定。
- 11-17 用户：“还是不行 参考我们的建模技术卡 要么就是等我发艺术参考”；“最主要的是做铰链 和接地部分 …… 其他臂部分玩家是自由搭建的”。→ 范围收窄（追加，第 1 段“腿段（桁架梁）”不再做）：只做铰链（1/2/3/5/wide）和脚掌；腿段与车体由玩家自由搭。预览第三版按 TK-ART-001 先出材质小样（每材质四阶色、纹理方向区分材质、不铺随机噪点），附灰模开关与原版方块尺度参照。若用户发来艺术参考，以参考为准。
- 11-17 用户看第三版（机械动力铰链两端齿轮）：“还是不行 有一堆无意义的齿轮结构 又动不了你做出来干什么”。教训：不做不会动、没功能的装饰件；外形要表达铰链真实的动作（哪半固定、哪半转、绕哪根轴）。外观停在这里，等用户的艺术参考再做。
- 11-17 用户发来参考（老电影里的机甲腿：叉耳 + 销轴 + 带圆孔的平板连杆），并定规矩：“每个部件建模必须要有合理性或者说必要的理由才去建模”。第四版 `art/limb/preview/hinge.html`：铰链 = 底板 + 4 螺栓（固定在上一段）/ 偏航转盘（±20° 的转动面）/ 叉耳两片 + 销轴 + 八边形轴头 / 带孔平板连杆 + 连接板（接下一段）；大角度铰链底板开槽、叉耳无横梁，连杆从槽里折过去；脚掌 = 连接板 / 立柱 / 宽底板 / 防滑齿。页面逐件列理由。
  - 要做出“叉耳不动、连杆转”：组装后整个铰链方块只跟子段一起转（`LimbHingeShape` 的 D 形），客户端须按关节角把铰链拆两半画（叉耳跟父段、连杆跟子段）；碰撞 / 运动学不变。待用户认可后再定实现（渲染侧归本卡，关节角从 BE 姿态读）。
  - 1x1 大角度铰链折过约 120° 时子段方块与父段方块几何重叠（预览可见），由格子尺寸决定，已告知控制会话。
- 11-17 用户：“不要做那么多尖尖的 做成多边形就可以了 其次就是你没发现有穿模吗 穿模的话就做成多方快也就是超脱于1x1x1大小”。第五版：圆件改为三块轴对齐方块叠出的阶梯多边形（不用 45° 斜放方块——那是尖角来源；内两块沿轴内缩 0.05 px 防共面）；大角度铰链改为 **1×1×4 多格**：销轴高出父段顶 1.5 格、连杆 2.5 格到子段面。二维扫掠核对（父段方块 / 连杆半厚 5/32 / 子段方块，90°、120°、150°）：销轴 0.5 / 1.0 格高时连杆或子段都穿父段，1.5 格 + 连杆 ≥ 2.0 格才全不穿；取 2.5 凑整 4 格。后立柱兼反向限位约 −30°。会改变控制侧关节位置，已发控制会话共定。
- 11-17 用户：“让你做成多边形 8边形 6边形10边形这种 大角度铰链加上液压杆 普通铰链你看怎么加会合理一点”。第六版：
  - 正多边形 = 交叉长条的并集：八边形 4 根（宽 W·tan22.5°，0/45/90/135°）、十六边形 8 根（宽 W·tan11.25°，每 22.5°），并集恰为正多边形、无尖角；各条沿轴内缩 0.04 px 防共面。方块模型元件只能转 22.5° 倍数 → 六 / 十边形只能用在渲染器自画的件上。
  - 大角度铰链：液压缸（八边形截面，缸筒 1.0 + 杆 1.1 格），下销在两根立柱之间（销轴下 1.2、后 0.35 格），上销在连杆背面耳板（沿连杆 0.9、后 0.2 格）；-30°→150° 缸长 2.10→1.10，行程在缸筒 + 杆之内。立柱改为两根、中间留槽给缸。
  - 普通 1x1：一格放不下直线缸 → 销轴一端装回转（叶片）液压马达，十六边形壳，两根油管接头进转盘；顶替该侧轴头。

## 7 风险与未知
- 部件实体的命中路径（见第 2 段）。
  - **结论（执行者 11-17，反编译 CBC 5.8.2 / Create 0.5.1.j / VS 2.3.0-beta.10，仓库用 5.8.3edited，未实机）：现在 CBC 炮弹打不中组装后的腿，直接穿过去。**
    1. 方块路径：`AbstractCannonProjectile.clipAndDamage` 每段用 `level.clip`（VS 钩子让它能打到船上方块）；腿的方块已被部件实体收走，不在世界 / 船坞里 → 打不到。
    2. 实体路径：同一循环里 `level.getEntities(this, 本段扫过的 AABB)` + `canHitEntity`。两道都过不去：① 腿在船上组装时底座在船坞坐标，部件实体就生在船坞里（`LimbAssembler` 用船坞 `BlockPos` 当锚点）；VS 的 `get_entities/MixinLevel` 只把**船坞**查询框换到世界，不反过来，世界里的炮弹查不到船坞里的实体；② 即使查到，Create `AbstractContraptionEntity.isPickable()` 恒 false、`hurt()` 恒 false，`Projectile.canHitEntity` 直接拒。
    3. 能用的入口：`AbstractCannonProjectile.onClip(ctx, start, end)` 每段飞行都调，已有先例 `MixinAbstractCannonProjectileTurretArmor` → `GroundTurretArmor.tryHitClip`（Create 装配体炮塔，按类名反射，不硬引本模组）。拟照此加 `limb/damage/LimbArmor.tryHitClip(Entity, Vec3, Vec3)`：找世界框与线段相交的步行机船（`VsPhysics`），线段换到船坞，再对各条腿的部件实体逐块求交（用部件实体自己的局部变换）；穿甲命中 → 扣血、弹丸照常穿过（返回 false，同履带）；非穿甲不伤。新 Mixin 还是单独一个 `onClip` HEAD 钩子，或并入现有的，待定（审查者意见优先）。
    4. 另两条路也要接：我们自己的穿甲（`NavalApImpact`、RCWS）和破甲射流（`WarheadPenetration` / `WeaponDestruction`）都是对方块施加，腿不在方块里，需在各自入口加一次同样的线段求交。爆炸 / 破片：部件实体 `hurt` 恒 false、方块不在世界，本来就不伤（沿用 TR-4 规则时正好满足）。
- 与 LIMB-3 同改 `LimbBaseBlockEntity` / `LimbRegistry` / 实机测试架：小改、标注、勤 merge。

## 8 审查结论
