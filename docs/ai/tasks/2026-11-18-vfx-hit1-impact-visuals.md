# VFX-HIT-1 实弹命中视觉：跳弹 / 击穿 / 未击穿 / 落地

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：待审（容器真游戏三轮已验，见第 6 段）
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
- [x] 不违反 TK-015 规则 1（船上命中带 shipId + 船坞坐标，热斑每 tick 重新解析）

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
- RCWS 和士兵命中点是否在船坞坐标里，以各自的 `WorldShipRayHit` 为准，未逐一核实。

## 8 审查结论
