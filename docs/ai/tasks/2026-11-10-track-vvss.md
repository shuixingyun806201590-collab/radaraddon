# VV-1 谢尔曼 VVSS 重型履带（新方块）

- 状态：`feat/track-vvss`（叠在 `feat/reverse-brake` 上：含车轮应力减半 + RB-1 反转刹车），未合整合线；编译通过（全源码 javac，改动文件 0 错），运行待验
- 来源：用户 11-10「做一个谢尔曼 VVSS 那种悬挂，可以把导轮装在那上面」→ 选「另做 VVSS 履带方块」「物理同重型履带」；导轮 = 诱导轮（大诱导轮 / 大主动轮另做方块，见 BE-1）；追加「其实也不需要内侧的那个板子」
- 执行 / 审查：协调会话（Claude Opus 5.5）；用户「不需要太多审查 / 测试」→ 编译 + 关键回归
- 基线：`feat/reverse-brake@c049e32f`
- 部署：不部署；合入后由 Grok 4.6 构建
- 不许碰：已有 Registry ID / NBT 键（只新增 ID `track_heavy_vvss`，不加 NBT 键、不加包）

## 1 结果
- 新方块 **重型 VVSS 履带**（`radaraddon:track_heavy_vvss`）：`TrackBlock(…, TRACK_HEAVY, TrackStyle.VVSS)`，种类 = 重型（物理、损伤、调校、下移、液气全同重型）；只跟同种方块连成一排。
- 物理：整排强制平衡肘（`TrackBlockEntity.rowBogie` 对 VVSS 恒 true，不看存的 `TrackBogie`），配对 / 下垂 / 软限位全同 TR-6 F；扳手点顶面不切（回显 `radaraddon.track.bogie.vvss`）。两端格、奇数剩下那格照旧扭杆独立。
- 画法（组内车头格画整组，`TrackPose.vvss` = `geometry.vvss_pose` = 预览 `vvssPose`）：钢灰大支架（格界 ±4.2 px，上沿同平衡肘支架 6.4 px）+ 沙色支架帽；两臂从支架下部的销（格界 ±3.2、比静载轮心高 0.4）转到各自轮心；中间两根竖蜗卷弹簧坐在弹簧座上顶着支架帽，弹簧座随两轮相对支架平均上移 × 0.3 升降、弹簧跟着压短（至少 0.35 px）。液气支柱共用 `bogie_strut`。
- 负重轮整排换谢尔曼式辐条轮（骨骼 `vv_road`，同 CH-1 `ch_road` 做法照搬 road 姿态、road 不画）：胶胎 + 暗色凹面 + 6 根沙色辐条 + 轮毂盖，轮径同重型负重轮（接地 / 环带 / 物理不变）。
- 不画静态方块模型（用户「不需要内侧的那个板子」）：所有方块状态 → 空模型 `models/block/track_heavy_vvss.json`（只给破坏粒子贴图），方块状态 `skirt` 恒 false（默认 false，扳手拆装侧裙回显 `radaraddon.track.skirt_vvss`）。物品图标画一整组 VVSS（两个辐条轮 + 支架 / 弹簧，辐条不进图标：物品模型只许 0 / ±22.5 / ±45°）。
- 预览：「谢尔曼 VVSS（重型新方块）」按钮。

## 2 文件
`TrackStyle`（加 VVSS）/ `TrackBlock`（`vvss()`、默认不装侧裙）/ `TrackBlockEntity.rowBogie` / `TrackAdjust`（不切平衡肘、不拆装侧裙）/ `TrackPose.vvss` / `TrackBones`（`vv_*` 6 根骨骼，`of(…, vvss)`）/ `client/TrackRenderer` / `RadarAddonMod` / `MixinPartialBlockDamageManager`（CBC 不打坏完好履带按 ID 判，加新 ID）/ 语言；`art/track/{geometry,build,animcheck}.py`、`preview/template.html`；测试 `test_track_assets`（VVSS 组 + 辐条轮 Java = Python 逐值、臂接点、JS vvssPose、新方块资源）。

## 3 验证 / 已知
- `animcheck.py --vv`：4 / 6 格 × 端轮偏移 × 减震（含组内满摆 / 下垂）× 相位 × 左右 × 液气 + 端格负重轮 / 端轮打坏，无穿模、无闪烁；`mount_sweep` VVSS 两臂远端离轮轴 0.000 px、液气支柱落在支架里。
- 已知：没做回带轮（谢尔曼支架顶上托上段履带的小轮）。上段履带 = 端轮之间的凸包顶边，端轮调到 −2 且全车下垂时降到离支架顶 0.56 px，支架做不高；回带轮要进环带求解（`TrackLoop` Java / Python / JS 三份 + 渲染器 / 缓存 / 断带 / 端轮掉了 十来个调用点）才不穿模，没采用。支架在侧面只从两轮之间的 V 形缝里露出来。
- 已知（原有，非本卡）：每格液气不同（端格升满、中间格不升）且中间格全下垂时上段会压到平衡肘 / VVSS 支架；animcheck 只扫整排同液气。
- 运行待验：放一排新方块看支架 / 弹簧随减震动、辐条轮转、液气升降；扳手点顶面 / 侧裙的回显。
