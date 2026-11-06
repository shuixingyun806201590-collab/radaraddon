# LANCE-2 光矛动画、贴图、音效全接（拨杆/内镜/充能条/风扇、emissive、散热片连续红热、白烟、光束材质、余下音效）

- 状态：待审（编译待验、游戏内待验）
- 来源：用户 11-06“让它接吧”“动画 贴图 音效全接”（整合会话转达）；接 [LANCE-1](2026-11-06-lance1-light-lance.md) 第 3 段“明确不做”的动画/emissive，范围扩到美术两分支全部资源
- 执行：LANCE 子会话（Claude）；准入：能推 GitHub；容器无 Gradle/MC
- 审查：整合会话 `session_01SwoeVDMmcxhb1tnsJRg9fP` 指定
- 基线：`integrate-20261014@238d2fad`（含 LANCE-1 合并 04e06817）｜分支：`feat/light-lance-2`
- 部署：本卡不部署
- 相关技术卡：[TK-013](../../../工作经验/tech/TK-013-cbc-cannons.md)（CBC 组装后是 contraption 实体）；本卡不碰破坏/网络
- 不许碰：light_lance 通道协议（仍 v1）、已有 Registry/NBT、主通道

## 1 目标与玩家可见结果
充能时炮尾调焦拨杆扳下 35°、炮口内镜前移 0.08 格、镜片上下两条充能条长出并发光；出束瞬间充能条闪一下（放大到 1.2 倍）后在 0.6 s 内收起，镜片按光束颜色发光（过载时闪烁）；停火后 2.6 s 内拨杆和内镜复位，冷却风扇一直转到冷却结束。散热片随热量从冷灰连续变暗红再变亮红，红热部分在暗处也发亮；只有散热片变色，机身、托梁、连接箍不变。停火后先排两股大白烟，冷却期间继续冒小股烟。放在地上（未组装）时可动件处于静止姿态。

## 2 已证事实
- 美术 `light_lance.bbmodel` 关键帧：
  - charge 1.8 s：`focus_lever` 绕 X 0→−35°，枢轴 (19.52,8.64,14.56)px；`focus` 平移 −Z；`charge` 缩放 0.001→1，枢轴 (8,8,−42.72)px。
  - fire 0.6 s：charge 1→1.2（0.15 s）→1（0.45 s）→0.001（0.6 s）。
  - cool 2.6 s：`cooling_fan` 绕 Z 转 1080°，枢轴 (8,6.4,34.48)px；拨杆和内镜复位。
  - aim 由 CBC 炮座自己转，不需要我们做。
- 骨骼成员（与 OBJ 的 `o` 名一一对应）：
  - `focus_lever` = lever_hub/arm/grip（lever_shaft 不动，保留在静态模型里）；
  - `cooling_fan` = fan_hub + fan_blade_0..3；
  - `focus` = lens_inner_seat_0..3 + pixel_focus_lens；
  - `charge` = charge_edge_±1。
- `light_lance_emissive.png` 只有 7 个不透明像素，逐三角形 UV 核对后只落在 charge_edge_±1 上。
- `light_lance_heat_mask.png` 有 407 px，是鳍片区。heat_warm/hot 在 mask 外与底图也有 268 px 不同，所以叠层前必须按 mask 裁剪。
- 内镜前移量：bbmodel 写的是 −0.08 px，README 写“前移 0.08 格”；按 README 和用户转述取 0.08 格。
- Create 0.5.1.j `Contraption.readBlocksCompound`（客户端）：带 NBT 的方块建 BE，放进 `presentBlockEntities` 和 `specialRenderedBlockEntities`，由 Create 用炮体变换调该 BE 的 BER。没有 Flywheel 实例的 BE 在 Flywheel 开、关两条路径上都走 BER。VS 船上的变换也由 Create/VS 负责。
- 面包 `Whitetrailsmoke1Particle`：quadSize×35（宽 7–14 格）、寿命 300、gravity 0.2，生成后可用 `setLifetime/scale/setParticleSpeed` 调整。
- 美术 `thermal_fx.json`：每节两个排气口交替，0.25 s 间隔，停火后 +0.08/+0.2 s 两股，寿命 2.3 s，宽 1.2–2.8（停火 1.65–3.25），上浮 0.85–1.54 格/s，最多 40 片。

## 3 设计（已实现）
- 资源（`tools/ai/install_light_lance_assets.py`，几何/UV 原样，只按 `o` 拆分并重编号）：
  - `*_module.obj` 是静态模型，去掉可动件，由 CBC/方块渲染；
  - `*_full.obj` 只给物品模型用；
  - `parts/receiver_lever|receiver_fan|muzzle_focus_seats|muzzle_focus_lens|muzzle_charge.obj`；
  - `parts/muzzle_charge_emissive.json` 用 emissive 图集；
  - `receiver|radiator_{warm,hot}_fins.json` 用 `light_lance_heat_{warm,hot}_fins.png`（美术热态图集按美术 heat_mask 裁掉鳍片外的区域）。
- `cannon/lance/LanceAnimMath`（纯 Java）：phase/charge/距出束秒数/距停火秒数/heat → `LanceAnimPose`（拨杆角、内镜前移、充能条缩放、emissive、镜片辉光、风扇角、warm/hot 透明度、红热亮度）。前摇按游戏 3.5 s 进度拉伸美术 1.8 s。
- `cannon/lance/client/LanceModuleRenderer`（BER，注册在 `LanceClientSetup`，附加模型走 `ModelEvent.RegisterAdditional`）：
  - 按 FACING 做与 blockstate 相同的 `rotateYXZ(−y,−x)`；
  - 机匣画拨杆和风扇，并叠热态；散热节叠热态；炮口画内镜座和镜片（前移）、镜片阶段色辉光、充能条（缩放）及其全亮 emissive 层；
  - 叠层用 `Sheets.translucentCullBlockSheet` + `LanceAlphaConsumer`，放大 1.002 倍防 z-fight；
  - 不碰 Tesselator、Flywheel、世界变换。
- `LanceClientBeams`：
  - 收包时把炮体 `presentBlockEntities` 里的 `LanceBlockEntity.clientLanceId` 绑到实体 id（每 20 tick 重绑一次）；
  - 记录出束/停火的客户端 tick；`heatShown` 每 tick 追 1/4，热量连续变化；
  - `poseFor(id, partial)` 供 BER 取姿态。
- 白烟：`cannon/lance/LanceSmokeMath`（纯 Java）定节奏和预算；客户端每 tick `setParticleSpeed` 补回面包烟片的重力，让烟匀速上浮。
- 服务端：不再按热量换散热节方块态（热态改由客户端连续画，也省掉 Create 网格重建），只把 LANCE-1 时期留下的 heat>0 态归零一次。`LanceRadiatorBlock.HEAT` 和对应 blockstate 保留。
- 协议：不变（`radaraddon:light_lance` v1，`LanceNetwork`/`LanceBeamPacket` 与 LANCE-1 字节相同），不需要升版本。
- 明确不做：炮口闪光模型（光柱渲染已覆盖）；风扇在冷却最后阶段的减速（冷却时长随开火时长变化，客户端不知道总长，到点直接停在 90° 对称角附近，视觉上不跳）。

### 3.1 扩大范围（“动画 贴图 音效全接”）
- 动画：
  - aim 是 CBC 炮座本身的回转/俯仰，由 CBC 驱动，不另做；
  - demonstration 只是把 aim/charge/fire/cool 连起来的 8 s 演示循环，游戏里由 phase 依次驱动同一组骨骼，不单独播放；
  - charge/fire/cool 的全部骨骼（focus_lever、focus、charge、cooling_fan）都接上了。
- 贴图：
  - emissive：充能条全亮；
  - 热态：heat_warm/hot 按 heat_mask 裁成只剩鳍片，连续插值；
  - `assembly_*_heat_*.png` 是美术“整炮装配工程”的合并图集，UV 布局和游戏模块图集不同（文件、哈希都不同）。游戏按模块拼装，用的是逐模块的 light_lance_heat_*，内容等价，不重复接；
  - 演示光束材质并入 `client/beam/BeamColumnRenderer`：各阶段白芯（LanceStage.core 都 ≥0xD8 近白）+ 阶段色边 + 光晕 + 两圈阶梯像素光晕（`PIXEL_HALO_STEPS` 1.35/1.75，透明度 0.10/0.05，近似美术 4 px 方框模糊）。
- 音效（`LanceSoundCue`/`LanceSoundPlan` 纯 Java，客户端只按它触发）：
  - 5 个成品不变；
  - laser-audio 分支 `forts_laser_audio` 与美术分支里的原始文件是同一批（同名、同哈希来源）。charge_ready、stop_ready 本来就是 reload、post_fire 的截段，余下部分新截三段，单声道、做 10/30 ms 淡入淡出：
    - `light_lance_ready`：reload 4.60–5.30 s 末段机械咔哒，冷却结束时在炮口放；
    - `light_lance_overload`：reload 3.70–4.25 s，升调 ×1.6，过载期间每秒一声，取代原先的纯合成音；
    - `light_lance_vent`：post_fire 2.35–3.20 s 第二股嘶声，降调 ×0.85，热量 ≥0.5 停火时随第一股白烟在第一节散热顶部放。
  - 声源：charge/fire_start/fire_loop/stop/ready/overload 在炮口，impact 在命中点，vent 在散热片。
  - 自爆不放停火声；中途放弃充能不放任何声。
  - 合成脚本 `gen_light_lance_placeholder_sounds.py` 只留作后备，不带参数时什么都不写。
- 新声音事件 ID：`light_lance_ready`、`light_lance_vent`（只追加）。

### 3.2 光束颜色渐变（用户 11-06“这个光颜色变化能做成渐变吗”）
- `cannon/lance/LanceBeamColor`（纯 Java）：每档前 60% 时间保持本色，最后 40%（`BLEND_FRACTION`，随散热节同比例拉长）用 smoothstep 过渡到下一档颜色，到升档那一刻正好是下一色；淡蓝（过载）不再变。外壳色、内芯色都渐变。
- **只改颜色，伤害档不变**：伤害、破坏、耗电仍按服务器 `LanceTuning.stageAt` 跳档。颜色变化起到“快升档了”的预告作用。
- 客户端 `LanceClientBeams.beamColors`：用本地记录的出束时刻估计已出束 tick，再夹进服务器同步的当前档时间窗，所以颜色不会跑到和伤害档不一致的颜色。光柱、命中点光团、镜片辉光都用它。协议不变（v1）。

## 4 验收（不许删改）
- `python tools/ai/test_light_lance_anim.py`：
  - 各阶段关键帧与时长：idle、charge、fire（0.15/0.45/0.6）、overload、cool（2.6 s 复位、风扇 1080°/2.6 s）；
  - emissive 只在充能和出束前 0.6 s 出现；
  - 热态叠层连续、单调、先 warm 后 hot；
  - 白烟：每节 4 片/s、错开、4 节不超过 40 片、冷却阈值、停火后两股、宽度、上浮速度；
  - BER 的 FACING 旋转与 blockstate 一致；
  - 11 个变异必须被抓；
  - 资源：静态 + 部件 == 美术 OBJ、物品用全模型、枢轴 == bbmodel、fins 图集 == 美术图集在 mask 内且 mask 外透明、emissive 只在充能条上；
  - 源码契约：BER 不依赖 Flywheel/Tesselator/自建世界变换、注册齐全、服务端不换热度方块态、协议文件与 LANCE-1 相同、只用顶层类型。
  - 声音：各阶段变化触发哪些声、声源在哪（炮口/命中点/散热片）、循环在起音后 86 tick 接上、热量 ≥0.5 才排气、自爆和放弃充能不响、冷却完放 ready、过载每秒一声；每个 cue 都有 sounds.json 事件和单声道 OGG，客户端每个 cue 都映射到声音；光束像素光晕与白芯。
- `python tools/ai/test_light_lance.py` 继续通过。
- 游戏内（交整合卡）：
  1. 放在地上的四件模块外观与 LANCE-1 相同（拨杆、风扇、内镜都在）；物品图标完整；
  2. 组装后充能：拨杆扳下、内镜前移、充能条长出并发光，暗处可见；
  3. 出束：充能条闪一下、0.6 s 内收起；镜片按红/黄/白/淡蓝发光，过载时闪烁；
  4. 停火：两股大白烟，拨杆和内镜 2.6 s 复位，风扇转到冷却结束；
  5. 持续照射：散热片冷→暗红→亮红连续变化，机身不变色，夜里红热片发亮；
  6. Flywheel 开（默认）和关（`/flywheel backend off` 或配置关闭）各看一遍；VS 船上组装看一遍；
  7. 一门炮在 96 格外：可动件不画，FPS 无明显变化；
  8. 听：充能 → 起音 → 循环衔接无断，命中声在目标处；高热停火有排气嘶声，冷却完有咔哒声，过载每秒警报；
  9. 光束：每个阶段都是白芯 + 色边，外圈有阶梯光晕，远处仍可见。

## 5 自检
- [x] 已推送（见第 6 段）
- [ ] 编译：**待验**（容器无 Gradle/MC；Create 0.5.1.j / CBC 5.8.2 反编译核过 API）
- [x] `test_light_lance_anim` 179/0（19 变异，含颜色渐变），`test_light_lance` 163/0，回归见简报
- [x] 回归：新测试在基线上失败（基线没有 LanceAnimMath/部件模型）；变异全部被抓
- [x] 协议、存档键没改；注册只追加两个声音事件（ready/vent），其余新增的是模型、贴图资源和客户端类
- [x] 新增静态状态（RIDES/LANCES）在登出时清理

## 6 结果
见提交与整合会话简报。编译待验、游戏内待验。

## 7 风险与未知
- 包里的 Create 若不是 0.5.1.j，`readBlocksCompound` 把 BE 放进 specialRendered 的逻辑可能不同：那样组装后的炮看不到可动件（静态部分正常），需实机确认。
- `ModelManager.getModel` 拿不到附加模型（加载失败）时，该部件静默不画，查日志里的 forge:obj 报错。
- 热态叠层是同几何放大 1.002 倍的半透明层，极近距离斜看边缘可能有一丝描边。

## 8 审查结论
（审查者填）
