# IL-1 重型交错负重轮履带（新方块，虎王式）+ 车轮 / 履带应力减半

- 状态：`feat/track-interleave`，未合整合线（用户 11-02「不用你合线」）；编译通过（全源码 javac 与基线逐文件比），运行待验
- 来源：用户 11-02「做一下交错负重轮，并且把我们的轮子和履带的机械动力应力消耗减少一点」→「不是，而是新增履带方块，属于重型履带类型」→「记得先给我看一下 3D 模型」→「不太行，参考虎王重型坦克的设计图」→「这个空隙都能再塞入一个轮了」（主动轮 / 诱导轮旁空一个轮位）
- 执行 / 审查：协调会话（Claude Opus 5.5）；用户 11-02「不需要太多审查 / 测试」→ 编译 + 关键回归
- 基线：`integrate-20261014@2014c960`
- 部署：不部署；合入后由 Grok 4.6 构建
- 不许碰：已有 Registry ID / NBT 键（本卡只新增 ID `track_heavy_interleave`，不加 NBT 键、不加包）

## 1 结果
- 新方块 **重型交错负重轮履带**（`radaraddon:track_heavy_interleave`）：`TrackBlock(…, WheelKind.TRACK_HEAVY, true)`，种类就是重型 → 物理、损伤、调校、下移全同重型；只跟同种方块连成一排（`TrackBlock.rowNeighbours` 要同一方块）；扳手点顶面不切平衡肘（`TrackAdjust.toggleBogie` 回显 `radaraddon.track.bogie.interleave`）。
- 画法（R1 虎王式，Tiger II 一侧 9 组 800 mm 双片钢缘轮、两排错开重叠）：每格两个轮位，每个轮位一组双片钢缘轮（钢胎 + 沙色轮盘，夹着导向齿）；相邻轮位内外两排错开（`geometry.il_layers`：外排第 2 / 4 层，内排第 1 / 3 层），重叠 6 px；外排最外那片带 8 颗螺栓 + 轮毂盖。两轮位轮轴插在扭杆臂那层的短梁上，扭杆臂改到安装板那层接梁中点。打坏了只搭在履带上、不歪。
- 轮位（R2 两头补轮）：`il_layout` = `TrackPose.ilLayout` = 预览 `ilLayout`。理想 = 格中心 ∓4（轮距 8）；两头离端轮心不够「负重轮 + 端轮外缘 + 0.3」的那段之外等距排满（轮距 ≥ `il_min_gap` = 负重轮 + 0.6√2 + 0.1，邻轮位轮轴不碰对面那排轮片），轮位归最近的有轮格（每格最多两个）。5 格一排：默认 5 组（原来 4 组，两头空），前伸 9 组。梁两半沿 z 拉到够着本格轮位。
- 履带板让开交错轮位（`TrackLoop.drawnWheels(…, interleave, dzF, dzR)` / `links(…, interleave)`）。
- 应力：`VsPhysics.inertiaMass` 读 VS 2.3 `ServerShip.getInertiaData().getMass()`（原 `VsPhysics.mass` 在 VS 2.3 恒 100 t，所有车按 100 t 摊应力）；`WheelTuning.TORQUE_PER_SU` 250 → 500（同质量应力减半）。比 100 t 轻的车降得更多；比 200 t 重的车会比原来高（原来按 100 t 算）。
- 11-10 追加（用户「轮子也需要减半，目前的发动机根本带不动高转速的应力」）：车轮（标准车轮 / 汽车轮胎 / 起落架机轮，不含履带）应力再 × `WheelTuning.WHEEL_STRESS_SCALE` 0.5（`stressImpact(kind, 份额, 加速度)`，方块实体改调它）；履带不变。分支 `feat/wheel-stress-half`。
- 11-10 RB-1 反转刹车（用户「怎么去刹车？瞬间通入相反转速就刹车，速度接近 0 时履带往后走」）：`WheelVehicleSolver` 有驱动的可刹车轮子 / 履带格，目标地速跟接地点纵向速度反向且还 > `WheelTuning.REVERSE_BRAKE_SPEED` 0.3 m/s → 按刹车（`REVERSE_BRAKE` 1.0 × TU-1 刹车力，不抱死、不进驱动分配 / 变速箱），慢下来后照常反向驱动。`test_track_sim` revBrake_：6 m/s 反转后平均减速 ≥ 4 m/s²、3 s 后往后 ≥ 1 m/s。分支 `feat/reverse-brake`（含车轮应力减半）。
- 11-14 RB-1 R1（整合会话转来 `test_ground_chain` 失败，用户「接手吧，合并修好推上去」）：反转刹车改按车身平动速度（不含车身转动）在轮子朝向上的分量判，只给履带。原因与对比见 [履带经验](../../../工作经验/lessons/tracks.md)：`w_sector_c6` 修前卡死 / 修后到达、`car_w_tunnel` 回到撤掉 RB-1 时同值、`ledge` 单跑 / 全量都过（整合会话那次失败是墙钟预算下的偶发）；`test_track_sim` revBrake_ 照过、FAIL 47 与合并前 integrate 逐条同名同值。

## 2 文件
`art/track/{geometry,build,animcheck}.py`、`preview/template.html`；`TrackBlock` / `TrackPose`（`ilLayout`、`IL_*`）/ `TrackBones` / `TrackLoop` / `TrackAdjust` / `client/TrackRenderer` / `RadarAddonMod` / `MixinPartialBlockDamageManager`（CBC 不打坏完好履带按 ID 判，加新 ID）/ 语言；`VsPhysics` / `WheelBlockEntityBase` / `WheelTuning`；测试 `test_vs_wheel_sim` / `test_car_tire_sim` / `test_track_sim`（应力门槛减半 + 渲染器源码串）、`test_track_wheel_debris`（源码串）、`test_track_assets`（交错格 Java = Python 逐值、新方块资源）。

## 3 验证 / 已知
- `art/track/build.py` 0 错；`animcheck.py --il`：交错一排 1–4 格 × 端轮偏移 × 减震 × 相位 × 左右 × 液气 + 负重轮打坏，无穿模、无闪烁。
- 已知：两头补轮后轮位可落到格界过渡段（|格内 z| 到 8），3 格前伸 + 交替压到底 + 液气升满时下段相邻两块履带板互碰 0.39 px（`animcheck.IL_LINK_TOL` 0.4）；只排平段会让 4 格默认只剩 2 组、中间空一截，没采用。
- 运行待验：放一排新方块看交错轮、过台阶、打坏负重轮；看机械动力应力数值。
