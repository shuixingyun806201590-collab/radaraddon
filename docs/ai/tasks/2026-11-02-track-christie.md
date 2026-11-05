# CH-1 克里斯蒂悬挂履带（轻 / 重各一个新方块）：履带断了还能跑

- 状态：`feat/track-christie`（叠在 `feat/track-interleave` 上，IL-1 没合时一起合），未合整合线；编译通过（全源码 javac 与基线逐文件比），运行待验
- 来源：用户 11-02「做一下克里斯蒂悬挂吧，这个悬挂的特点就是履带断了还能跑」；选「轻型重型各一个」
- 执行 / 审查：协调会话（Claude Opus 5.5）；用户 11-02「不需要太多审查 / 测试」→ 编译 + 关键回归
- 基线：`feat/track-interleave@925bffe5`（`integrate-20261014@2014c960` + IL-1）
- 部署：不部署；合入后由 Grok 4.6 构建
- 不许碰：已有 Registry ID / NBT 键（只新增 ID `track_light_christie` / `track_heavy_christie`，不加 NBT 键、不加包；`WheelCommand` 新标志位只在服务端物理里用）

## 1 结果
- 新方块 **轻型 / 重型克里斯蒂悬挂履带**：`TrackBlock(…, TRACK_LIGHT / TRACK_HEAVY, TrackStyle.CHRISTIE)`（新顶层枚举 `TrackStyle`：STANDARD / INTERLEAVE / CHRISTIE，IL-1 改用它）。种类同轻 / 重型，完好时物理、损伤、调校、下移全同；只跟同种方块连成一排；扳手点顶面不切平衡肘（回显 `radaraddon.track.bogie.christie`）。
- **履带断了还能跑**（BT 坦克轮式行驶）：`TrackDamage.flags(…, christie)` 断带 / 甩掉不置 `TRACK_NO_DRIVE` / `TRACK_BARE`，改置新位 `WheelCommand.TRACK_ON_WHEELS`：负重轮直接驱动、能刹车，抓地（驱动 / 刹车 / 侧向，`trackDrive` 与主循环摩擦椭圆）× `WheelTuning.CHRISTIE_WHEEL_GRIP` 0.7，不驱动时滚阻按胶胎（`ROLLING`）。主动轮被打坏照旧不驱动（动力从主动轮那头出来）。不是克里斯蒂的履带逐位不变。
- 画法：负重轮换成 BT / T-34 式大胶胎轮（骨骼 `ch_road`，同 road 枢轴，渲染器照搬 road 的姿态含打坏歪 / 搭在履带上，road 不画）：每片厚胶胎 + 两侧凸出的沙色轮盘，外片一圈 8 个减重孔 + 大轮毂；轮径同本型负重轮（下段接地 / 上段环带 / 物理不变）。物品图标画它。
- 预览：「克里斯蒂（新方块）」按钮，轻 / 重型都能看；断带 / 甩掉时 HUD 写「负重轮直接驱动，照样能开」。

## 2 文件
`TrackStyle`（新）/ `TrackBlock` / `TrackDamage` / `WheelCommand` / `WheelTuning` / `WheelVehicleSolver` / `TrackBlockEntity.trackFlags` / `TrackAdjust` / `TrackBones` / `client/TrackRenderer` / `RadarAddonMod` / `MixinPartialBlockDamageManager`（加两个 ID）/ 语言；`art/track/{geometry,build,animcheck}.py`、`preview/template.html`；测试 `test_track_sim`（christie_ 场景 + 标志位）、`test_track_assets`（克里斯蒂格 Java = Python、新方块资源）。

## 3 验证
- `animcheck.py --ch`：轻 / 重 1 / 3 / 4 格 × 预设外形 × 减震 × 左右 × 液气，无穿模、无闪烁。
- `test_track_sim` christie_：右侧履带甩掉、两侧同转速 4 m/s → 车速 ≥ 3 m/s（原履带同场景跛行 ≤ 1.8）、光负重轮不离地乱跳。
- 运行待验：打断 / 甩掉一侧履带后照常开，看车速、转向、声音 / HUD 是否还按"断带"显示。
