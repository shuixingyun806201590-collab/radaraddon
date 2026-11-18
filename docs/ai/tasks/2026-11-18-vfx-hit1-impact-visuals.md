# VFX-HIT-1 实弹命中视觉：跳弹 / 击穿 / 未击穿 / 落地

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：审查通过（§8.3），待合线（与 VFX-HIT-2 同一分支 `feat/sfx-hit-vfx`）
- 来源：用户 11-18“音效感觉没问题了，但是视觉效果差一点……切片分析”→ 选定主参考（S44《Reign of Steel》91.25 s 虎王跳弹；补充 2018 年《Post Scriptum》实机老版跳弹）→“补完就开始做吧”。参考：[切片分析](../research/2026-11-18-hit-vfx-reference.md)
- 执行：Claude Opus 5.5（本会话，接着 SFX-HIT-1）；允许替代：无
- 准入：能推送 GitHub；能在容器里编译、跑真游戏录像（TK-017）
- 审查：Claude Opus 5.5 审查子会话（用户 11-17：不用 Fable）
- 基线：`feat/sfx-hit-1@39f892206`（SFX-HIT-1 尚未合入整合线，本卡依赖它）｜分支：`feat/sfx-hit-vfx`
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署，**双端同 jar**（hitsfx 通道协议 1→2）
- 相关技术卡：[TK-015 船上效果跟船](../../../工作经验/tech/TK-015-ship-anchored-effects.md)（规则 1：船上位置按 shipId + 船坞坐标传，客户端解析）、[TK-017 容器真游戏](../../../工作经验/tech/TK-017-real-game-test-in-container.md)
- 不许碰：主通道 / ext 通道、Registry ID 改名、NBT/SavedData、CBC 炮弹的坐标和速度（只读）

## 1 目标与玩家可见结果
CBC 及附属模组的实弹、我们的地面炮塔、RCWS、士兵子弹命中时，在弹着点画出分层视觉：闪光 → 放射细长火花 → 余烬 / 碎片 → 热斑 → 烟尘。跳弹按主参考做暖色，并沿 CBC 的偏转方向拖一段红热曳光；击穿更橙、带火舌和黑烟；土、石、木命中出现用方块本色着色的尘云和碎块。远处按距离减量，跟随原版粒子设置，可以在客户端配置里关闭。

## 2 已证事实（文件:行号）
- CBC 5.8.2 `AbstractCannonProjectile.clipAndDamage`：`:308` 调用 `calculateBlockPenetration`；`:315-322` BOUNCE 时 `nextVelocity = trajectory - normal * (normal·trajectory) * 1.7`。我们在 `:308` 的 redirect 里调用 `HitSfxBridge.cbcBlock`，这时 `getDeltaMovement()` 还是入射速度（`HitSfxBridge.java:62` 已用它算速度）。
- 现在的事件只带世界点：`HitSfxService.java:48` 用 `BlastWorldPoint.worldOrNull` 换算；`HitSfxBatchPacket.java:20-31` 的线格式没有方向、法线和船锚点；`HitSfxNetwork.java:12` 协议是 "1"。
- 各上报点都拿得到方向：`GroundTurretArmor.java:92` 的 `dir` 参数；RCWS 有 `round.velMps`；`SoldierFire.java:104` 的调用方有 `dir`。地面炮塔另有服务端原版粒子（`:100-101` 跳弹 CRIT/ELECTRIC_SPARK、`:125-127` 命中 CRIT/LAVA/烟），本卡保留不动。
- TK-015 规则 1 已有现成实现：`vs2/ShipAnchor.at`（服务端）、`ShipAnchorCodec.write/read`、客户端 `ShipAnchor.resolve`。
- 粒子写法参考：`client/fx/BackfaceFx.java:65-80` 按原版粒子设置给系数，`:104` 用 `mc.particleEngine.createParticle` 生成后再配置；`BackfaceChipParticle.java:52` 全亮；`client/ParticleWaterSheet.java` 是自定义 `ParticleRenderType`，光影包在用时（`ShaderPipelineCompat.packInUse()`）退回原版类型。
- 现状录像（r7b）：命中时只有 CBC 方块碎屑，30 格外几乎看不见（研究文档 §2）。

## 3 设计（定死）
1. **事件加几何**（`sfx/hit/HitSfxEvent`，纯 Java）：新增 `shipId, lx, ly, lz`（船锚点；不在船上时 shipId=0），以及入射方向 `dx, dy, dz` 和命中面世界法线 `nx, ny, nz`（float，未知为 0）。旧构造保留，几何字段取默认值。
2. **线格式**（`HitSfxBatchPacket`，协议 "1"→"2"）：每个事件依次是 kind、material、caliber、origin、count，各 1 字节；然后 `ShipAnchorCodec`（varlong shipId + 世界 xyz，船上再加船坞 xyz）；float speed；方向 3 字节、法线 3 字节（有符号，×127，用 `HitVfxMath.q/dq` 量化）。
3. **服务端**（`HitSfxService.report` 增加带 `dir`、`storageNormal` 的重载，旧签名委托过去）：世界点照旧用 `worldOrNull`；船锚点用 `ShipAnchor.at(level, at)`，在船上时记 shipId 和船坞点；法线换算成世界方向 = `world(at + n) − world(at)` 再归一化。调用点：`HitSfxBridge.cbcBlock` 传 `getDeltaMovement()` 和 `hit.getDirection()`；`cbcFluid` 传速度方向和向上的法线；`GroundTurretArmor` 传 `dir`；RCWS 传 `velMps`；士兵传 `dir`；法线拿不到的传 null。合并（Throttle）时保留同格第一个事件的几何。
4. **纯计划**（`sfx/hit/HitVfxPlan` + `HitVfxMath`，纯 Java）：输入 kind、material、caliber、count、方向、法线、距离、粒子档位（0 全部 / 1 减少 / 2 最少）、强度倍率；输出各层的数量与参数：闪光、辉光（假光）、火花、圆火星、深色碎片、偏转曳光、热斑、火舌、烟、方块碎块、尘云。规则：
   - 法线未知时取 −方向；法线必须背向入射方向（点积 > 0 就翻转）。偏转方向 r = 方向 − n·(n·方向)·1.7，再归一化，与 CBC 一致。
   - 距离系数：≤48 格 1.0，≤96 格 0.6，≤192 格 0.3，≤320 格只留大口径（0.15，仅闪光和辉光），更远不出。粒子档位系数：1 / 0.5 / 0（“最少”只留闪光和辉光）。合并数量 c 时再乘 √min(c, 9)。每个事件最多 160 个粒子。
   - 飞越事件不出视觉；水面不出（CBC 自己有水花）。
   - 钢材的三种结果（小 / 中 / 大口径数量）：
     - 跳弹：火花 12/25/45，背离装甲面的半球，偏向 r；圆火星 3/5/8；碎片 0/4/10；偏转曳光 1 条；热斑 6/10/16 tick；烟 0/1/2。
     - 未击穿：火花 8/18/32；热斑 4/8/12 tick。
     - 击穿：火花 10/24/40（60% 溅回入射面、40% 沿弹道向前）；火舌；余烬 6/12/24；红色热斑 12/20/30 tick；黑烟 1/2/4。
   - 土、石、木（SURFACE）：方块碎块（用该方块的 `BlockParticleOption`）呈向上的冠状喷射，加用方块地图色着色的尘云；石头带少量短火花；大口径加一个小闪光。
5. **客户端**：`client/HitVfxClient.spawn`，在 `HitSfxClient.receive` 里对每个事件先调用，与音效开关无关。按计划用 `particleEngine.createParticle` 生成，不受原版 32 格裁剪。每 tick 总量上限 900。热斑挂船锚点，每 tick 用 `ShipAnchor.resolve` 重新定位。
6. **粒子**：`client/particle/HitSparkParticle`（顺速度拉长的四边形：火花、圆火星、碎片、曳光；可全亮、受重力、可碰撞）和 `client/particle/HitGlowParticle`（面向镜头的软圆贴片：闪光、辉光、热斑、火舌用加色混合，尘云用半透明）；`client/HitVfxRenderType`（加色混合；光影包在用时退回 `PARTICLE_SHEET_TRANSLUCENT`）。新增粒子 ID `radaraddon:hit_spark`、`radaraddon:hit_glow`；贴图由 `tools/ai/sfx_hit/vfx_textures.py` 确定性生成。
7. **配置**：`radaraddon-hitsfx-client.toml` 增加 `[hitVfx] enabled=true, intensity=1.0 (0.25–2.0)`。
- **明确不做**：屏幕全屏闪光 / 镜头光晕；真动态光；改 CBC 自己的粒子；改地面炮塔已有的服务端粒子；背面崩落（归 OP-01 `BackfaceFx`）。

## 4 验收（不许删改）
- 4a 纯计划（`tools/ai/test_hit_vfx.py`，调真实类）：反射与 CBC 公式一致；法线未知 / 朝向错误时纠正；距离分档的边界两侧都测；粒子档位“最少”时只剩闪光和辉光；飞越和水面为空；大口径数量 ≥ 中 ≥ 小；单个事件不超过 160；量化往返误差 ≤ 1/127。另做变异测试，全部杀死。
- 4b 源码约定：hitsfx 协议 = "2"；主通道 377/251、ext 13 不变；纯类不引用 MC；新粒子类都是顶层类；`test_hit_sfx.py` 仍全过（协议断言同步改成 2）。
- 4c 回归：旧代码上 4a 无法编译或失败（事件没有几何、没有计划类）。
- 4d 编译：容器里用真实源码编译通过（ART 转 SRG）。
- 4e 真游戏（TK-017，录像带画面）：用 SFX-HIT-1 的 9 条测试场景重录，切片看到跳弹（闪光、放射火花、偏转曳光、热斑）、击穿（橙色、火花、烟）、土和石的尘云与碎块；日志里没有异常；帧时间写进结果。
- 游戏内检查项（交整合）：坦克（VS 船）移动时被打，热斑跟着车走；原版粒子设置为“最少”时只剩闪光；配置 `hitVfx.enabled=false` 时不出视觉、音效不受影响。

## 5 自检
- [x] 已推送，提交号：见第 6 段末
- [x] 编译通过：测试模组（真代码 + 替身）0 错；全量改动集只剩容器缺 Forge 访问转换器造成的 2 条，同文件原有注册同样报（[证据](evidence/vfx-hit1-compile.txt)）
- [x] test_hit_vfx 62/62，变异 22/22；test_hit_sfx 188/188，变异 22/22；贴图 `vfx_textures.py --check` 通过
- [x] 回归在旧代码上失败（[证据](evidence/vfx-hit1-regression-old-code.txt)：旧事件没有几何字段，编译不过）
- [x] 无吞异常；静态状态（每 tick 预算）登出时清理
- [x] 协议：hitsfx 1→2（双端同 jar）；注册 ID：新增 `radaraddon:hit_spark`、`radaraddon:hit_glow`；存档：未改
- [ ] 与整合线冲突文件：本卡叠在未合的 `feat/sfx-hit-1` 上，等它合入后再查
- [x] 不违反 TK-015 规则 1：审查 8.1 指出原先只有 CBC 方块命中带船锚，地面炮塔、RCWS、士兵三处传的是世界点；返修 `c6ac75853` 改为这三处先用 `ShipAnchor.storagePoint` 换回船坞点再上报（见 8.2）

## 6 结果（执行者填）
**编译通过**：见第 5 段。**离线测试通过**：见第 5 段。

**运行已验（容器真游戏，TK-017，Forge 47.2.0 + CBC 5.8.2 + Create 0.5.1.j，llvmpipe 软件渲染；测试模组 = 真代码 + 替身，无 VS）**：录了三轮，用 SFX-HIT-1 的 9 条测试场景，每道切到约 9 格外的近景机位。
- 第 1 轮发现两处问题：辉光贴片插进墙里，被切成硬边方块（原因是 `quadSize` 是半宽，实际画了两倍大）；加色火花在白天的白铁块上发白、看不见。已改：贴片尺寸减半并往镜头方向挪；只有闪光和辉光保留加色，其余改成半透明全亮。
- 第 2 轮发现火花只有 1–2 像素宽，被 CBC 自带的奶白色碎屑盖住。已改：加宽、加长，颜色调成更饱和的金橙色，贴图中间做成实心。
- 第 3 轮：
  - 跳弹（C）：1–2 帧白黄闪光 → 一圈橙色细火花向上散开 → 深色碎片飞起 → 小热斑。
  - 击穿（A、B）：橙色闪光 → 火花 → 红色热斑约 1 s → 下落的余烬 → 黑烟。
  - 土和石（D、H）：方块碎块加材质色尘云；机炮连射（F）每发都有闪点和火花。
  - 水面（E）和飞越（I）按设计不加视觉。
  - 日志里有 92 行 `[HITSFX] vfx`，没有异常；只有 CBC 自带 mixin 的 framedblocks 类找不到警告，与本卡无关。
  - 帧率：录屏 20 fps 下，空闲和各道命中时每秒画面更新 18.5–19.3 帧，没有可见下降。这只能说明没掉到 20 fps 以下，真实帧时间待整合包实测。

**运行待验**：
- VS 船（坦克）移动中被打时热斑是否跟车。容器里没有 VS，`ShipAnchor` 用的是替身。
- 整合包里 CBC 5.8.3edited / CBCMS 下的表现。
- Oculus 光影包下加色闪光退回半透明的效果。
- 原版粒子设置调成“减少 / 最少”，以及配置 `hitVfx.enabled=false` 的实机表现（纯计划部分已有测试）。
- 地面炮塔、RCWS、士兵三处上报点带方向（只有编译检查，没有实跑）。

**没做**：屏幕全屏闪光 / 镜头光晕、真动态光、改 CBC 自带粒子（它的奶白色碎屑仍然在）。

## 7 风险与未知
- 加色混合在 Oculus 光影包下的表现未验，现在的做法是光影包在用时退回半透明。
- 大量并发命中（机炮连射）时的帧率需要实测，上限值可能要调。
- 已核实（审查 8.1）：RCWS 和士兵的 `WorldShipRayHit.location` 以及地面炮塔的 `hit` 都是世界点，已修，见 8.2。
- 与第 3 段的小偏差：石头（CONCRETE）中口径也有闪光（半尺寸 0.18），卡上原写只有大口径加闪光。这是视觉取舍，保留。

## 8 审查结论

### 8.1 代码审查（claude-opus-5-5，11-18）
范围：`39f892206..ee661765d`（基线 = 卡头，`merge-base` 核对通过；远端 `feat/sfx-hit-vfx` = `ee661765d`）。按 REVIEW.md 1→4 做；第 5 步（试合并）按卡第 5 段，等 `feat/sfx-hit-1` 合入后再做。

**结论：驳回（返修量小）。** 有 1 条违反 TK-015 规则 1 的问题（按 REVIEW §4 算阻断），而且第 5 段自检写的“不违反 TK-015 规则 1”与代码不符。其余部分质量好：协议、计划规则、渲染状态、测试都没有问题。修完下面“返修清单”后复审一次即可，只需看这几处改动。返修基线 `feat/sfx-hit-vfx@ee661765d`。

**1 交付物**：齐。分支已推送，基线正确，自检每项都有证据文件。

**2 逐条验收**
- 4a 完成：`test_hit_vfx.py` 调用真实的 `HitVfxPlan/HitVfxMath/HitSfxEvent`。反射公式、法线纠正、距离分档（48/96/192/320 两侧）、“最少”只剩闪光和辉光、飞越和水面为空、口径顺序、160 上限、量化误差都有断言。变异 22/22 都有意义（如 elasticity-2、dq-unsigned、cap-off、far-keeps-sparks）。
- 4b 完成：协议 "2"；主通道 377/251、ext 13 不变；纯类不引用 MC；新类都是顶层类（provider 单独成文件）。`test_hit_sfx.py` 只把协议断言 1 改成 2，没有放宽别的断言。
- 4c 完成：我自己在 `39f892206` 的源码上跑了一遍，缺 `HitVfxMath/HitVfxPlan`，测试失败退出。执行者的证据（旧事件没有几何字段，编译不过）也成立。
- 4d 部分：测试模组 0 错。但全量编译是在 6073 条缺依赖错误的背景下只数“改动行”，而且 `ShipAnchor`（真 VS 路径）在测试模组里用的是替身。真正的 `reobfJar --offline` 留到整合时做。
- 4e 部分：CBC 方块命中路径已验。船锚、光影包、地面炮塔、RCWS、士兵三处上报点都没有实跑（卡第 6 段已如实列为待验）。
- 第 3 段规则对照：钢材三种结果的数量、热斑时长、60/40 前后分流、偏转 r = d − n(n·d)·1.7、√min(c,9)、距离 / 档位系数都和卡一致。小偏差：石头（CONCRETE）中口径也有闪光（0.18），卡上写的是只有大口径加闪光。属于视觉取舍，可以保留，但要在卡里注明。

**3 测试复跑（本审查容器）**：test_hit_vfx 62/62，变异 22/22；test_hit_sfx 188/188，变异 22/22；`vfx_textures.py --check` 通过。

**4 问题**
1. **阻断（TK-015 规则 1）只有 CBC 方块命中带船锚。** 场景：坦克（VS 船）行进中，炮塔被 `GroundTurretArmor` 判定击穿，或者 RCWS / 士兵子弹打中船体。错误：这三处传给 `report` 的都是**世界点**。`GroundTurretArmor.java:85` 的 `hit` 来自 `shape()` 已换成世界坐标的方块（`:163-165`）；RCWS 和士兵的 `WorldShipRayHit.location` 由 `WorldShipRayClip.java:69-72/188-190` 换成世界点。`ShipAnchor.at` 用世界点查不到船，所以 shipId=0，热斑不跟车。击穿热斑 30 tick，车速 10 m/s 时会落在车后约 15 格，卡第 4 段的游戏内检查项“热斑跟着车走”对炮塔命中必然不过。修法：给 `HitSfxService.report` 加一个能传 shipId 的入口（或者调用方先用 `VsPhysics` 把世界点按 `e.shipId()` / `hit.shipId()` 换回船坞点，炮塔可以直接用 `yard`），保证船上命中带 shipId 和船坞点。改完把第 5 段自检那条改成实情，第 7 段关于 RCWS 和士兵的未知改成“已核实：是世界点，已修”。
2. **中：船上的土、石、木命中没有碎块和尘云。** 场景：CBC 打中船上的木板或石块（shipId≠0）。错误：`HitVfxClient.surface` 用解析后的世界点查 `level.getBlockState`，可是船上方块在船坞里，世界那一格是空气，直接 `return`。修法：船上事件改用船坞点（lx,ly,lz）沿船坞法线反推方块位置，或者在船坞点周围 6 格里取第一个非空气方块。
3. **中：线格式只有 grep 契约，没有执行过的往返测试；船上分支（多 3 个 double）在真游戏里一次都没走过**，因为替身的 `ShipAnchor` 永远返回 shipId=0。我人工核对了：编码和解码顺序对称；`sane()` 为假时字段已经读完，丢弃这条不会错位；缓冲区不够时 decode 抛异常，Forge 断开连接，和协议 1 一样，不会让客户端崩溃；n>24 也会拒收。建议：用 `Unpooled` + `FriendlyByteBuf` 补一个编解码往返测试，覆盖 shipId=0 和 ≠0 两种情况以及截断包。
4. **低：** `HitVfxClient.spawn` 在 `receive` 循环里先于音效执行。如果它抛异常（比如 VS 反射出错），这一批剩下的音效全部丢失。建议给每个事件包一层 try/catch，并打印完整堆栈（不能吞掉）。
5. **低：** 锚定热斑的偏移 `(hp − at)` 是世界系下的，船转向时不会跟着转，误差 ≤0.4 格。每 tick 解析并在 xo→x 之间插值，最多比船的渲染晚 1 tick，符合 TK-015“粒子每 tick 解析”。开销是每个热斑每 tick 查一次 `loadedShipById` 并新建一个 lambda，量很小。
6. **低（无需改）：** `HitVfxRenderType.end` 把剔除和深度写入恢复成固定的开启状态，而不是恢复调用前的值。这和原版粒子默认状态一致，原版 `ParticleEngine.render` 结束时也会重设 depthMask，所以没有泄漏。光影包在用时 begin 和 end 都走 `PARTICLE_SHEET_TRANSLUCENT`，两边对称（和 `ParticleWaterSheet` 写法一样，Oculus 下的效果待验）。
- 已核对，没有问题的部分：服务端法线 = world(at+n) − world(at) 再归一化，船上和世界点都正确（缩放被归一化抵消）。CBC 路径船上的 `hit.getLocation()` 是船坞点（SFX-HIT-1 卡 :74 有证据），`ShipAnchor.at` 的用法符合规则 1。四处上报传的方向都是世界系入射方向：CBC 的 `getDeltaMovement` 是反弹前的速度，炮塔是 `b−a`，RCWS 是 `velMps`，士兵是 `dir`。合并时 `putIfAbsent` 保留同格第一个事件的几何。粒子上限：服务端每 tick 每个维度最多 48 个事件，按优先级排序，大口径先占预算；超过 900 后只出闪光（每事件 +2）。机炮单发约 13 个粒子，连射远低于上限。最坏情况下存活粒子会接近原版每类 16384 的上限，实际帧时间要在整合包里测（第 7 段已列）。没有吞异常，没有 tick 内 IO，登出时清理预算，没碰存档和 Registry 改名。

**第 6 段“运行已验”的可信度：中。** 能证明的：真实 Forge 47.2.0 + CBC 5.8.2 下粒子注册、贴图、加色和半透明两种渲染类型在原版管线里能正常画；计划的视觉层次和数量合理；CBC 方块命中路径（含协议 2 的 shipId=0 分支，单人存档同样会走 SimpleChannel 编解码）没有异常。不能证明的：船锚和热斑跟车（替身让这条路径成了死代码，见问题 1、3）；光影包退回（替身固定返回 false）；帧时间（录屏 20 fps 封顶加 llvmpipe，只能说明没掉到 20 以下）；炮塔、RCWS、士兵路径；多人。

**返修清单**（执行者修，审查者复审）：① 问题 1（必改）；② 问题 2（必改）；③ 问题 3 的往返测试（必改，至少覆盖 shipId≠0 和截断包）；④ 问题 4（建议）；⑤ 第 5、7 段按实情更新，石头中口径闪光的偏差在卡里注明。

### 8.2 返修说明（执行者，11-18，提交 `c6ac75853`，等复审）
- ① 问题 1（必改）：新增 `vs2/ShipAnchor.storagePoint(level, shipId, world)`，用 `VsPhysics.shipById` + `pointToLocal` 换回船坞点。地面炮塔用 `e.shipId()`，RCWS 和士兵用 `hit.shipId()`，都改为上报船坞点，这样 `report` 里的 `ShipAnchor.at` 就能带上船锚，热斑跟车。
- ② 问题 2（必改）：`HitVfxClient.surface` 在船上改用船坞点和船坞法线（有命中面用命中面，没有就用反向的局部入射方向）查方块。
- ③ 问题 3（必改）：新增 `tools/ai/test_hit_vfx_wire.py`，在真实 `FriendlyByteBuf`（`Unpooled`）上做往返测试，覆盖不在船上、在船上（船坞 3 个 double 精确还原）、坏世界点被丢弃且下一条不错位、截断包抛异常、25 条拒收、编码时截到 24 条。结果 16/16；在 `ee661765d` 上编译不过（[证据](evidence/vfx-hit2-regression-old-code.txt)）。需要 MC 类路径（容器测试包里有）。
- ④ 问题 4（建议，已做）：`HitSfxClient.receive` 对每个事件的视觉单独 try/catch，出错时打完整堆栈（前 5 次，之后每 200 次一次），不会再连累这一批的音效。
- ⑤ 第 5、7 段已按实情更新。
- 注意：同一分支上已经接着做 VFX-HIT-2（[卡](2026-11-18-vfx-hit2-decals-spall-shaders.md)），hitsfx 协议现在是 "3"。复审时请把 VFX-HIT-2 一起看，或者只看上面四处。

### 8.3 复审（Claude Opus 5.5 审查子会话，11-18）
范围：返工提交 `c6ac75853`（分支头 `ebf8d58c4`），只核对 8.1 的返修清单。

**结论：通过。** 8.1 的阻断已修，自检第 5 段那条现在和代码一致。本卡和 VFX-HIT-2 在同一分支上，合线要等 VFX-HIT-2 修完一起合（见该卡 §8）。

逐条核对：
- ① 阻断（TK-015 规则 1）**已修**。`vs2/ShipAnchor.storagePoint`（`ShipAnchor.java:60-66`）先用 `VsPhysics.shipById`，再用 `pointToLocal(ship, world, false)` 把世界点换回船坞点；shipId=0、找不到船或换算失败时原样返回世界点。三处上报点都改了：地面炮塔 `GroundTurretArmor.java:104,136` 用 `e.shipId()`（`:93`），RCWS `RcwsRoundService.java:244` 和士兵 `SoldierFire.java:117` 用 `hit.shipId()`。上报后 `HitSfxService.report` 里的 `ShipAnchor.at` 拿到的是船坞点，所以能带上船锚。服务端用的是物理变换，和 `WorldShipRayClip` 和炮塔 `shape()` 算世界点时用的同一个变换，前后对得上。
- ② 船上表面查询**已修**。`HitVfxClient.surface`（`:350-359`）在船上用船坞点 `e.lx/ly/lz` 查方块，法线用船坞系的命中面；没有命中面时，用渲染变换的转置把入射方向换到船坞系再取反。
- ③ 线格式往返测试**已补**。`tools/ai/test_hit_vfx_wire.py` 用真 `FriendlyByteBuf` 测 16 项，覆盖：不在船上、在船上（船坞 3 个 double 精确还原，字节数正好多 24 字节加 varlong 的差）、坏事件被丢弃且下一条不错位、截断包抛异常、25 条拒收、编码时截到 24 条。**本环境未跑**（没有 MC/Forge 类路径，脚本打印 SKIPPED 并退出 2）。我采信执行者的证据：`evidence/vfx-hit2-compile.txt` §3 是 16/16，`vfx-hit2-regression-old-code.txt` §2 显示测试在旧代码上编译不过。我另外人工核对了 `HitSfxBatchPacket` 的协议 3：encode 和 decode 的字段顺序对称，face 和 exit 两个字节在 `sane()` 判断之前就已经读完。
- ④ 逐事件异常保护**已做**。`HitSfxClient.receive`（`:43-47`）对每个事件的视觉单独 `catch RuntimeException`，出错时打完整堆栈（前 5 次，之后每 200 次一次），不会再连累这一批的音效。
- ⑤ 第 5、7 段已按实情更新，石头中口径闪光的偏差已在卡里注明。

复跑（本审查容器，`ebf8d58c4`）：test_hit_vfx 99/99，变异 39/39；test_hit_sfx 188/188，变异 22/22；`vfx_textures.py --check` 通过。

遗留（低，不挡合并）：地面炮塔的装甲块是 Create 装配体方块，不在船坞世界里。所以船锚只能让热斑跟车体走，不会跟炮塔转动。热斑只存在 30 tick，这点误差可以接受。另外，坦克在行驶中被打时热斑是否跟车，仍在“游戏内检查项（交整合）”里待验。
