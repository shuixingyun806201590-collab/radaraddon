# CBC 重型转管机炮 · 建模（ROT-1a）

用户 11-17：做一门全新的重型转管机炮，部分思路同光矛，要自己建模，参考共用建模卡和光矛模型。同日拍板：专用弹药、射线+曳光、机匣+弹鼓+炮管段+炮口、过热卡壳强制冷却；看过第一版后追加：**阴影不够**、**做一个地面弹药箱方块，自动连出弹链接到炮上**；看过第二版后又追加：**弹药箱尽量接近方块、能多方块拼接**、**弹有点小**、**炮口焰和弹的出发点应在下面一点（击发那根炮管），不是转管中间**、**弹药箱有点脏**；改干净后又说**又没有阴影了，不要灰白色，只要军绿色 + 黄色**。本目录只是美术资产，**没有接入游戏**（任务卡 [ROT-1](../../tasks/2026-11-17-rot1-rotary-cannon.md) 第 3.2 段是接入设计）。

**巨型版**（3×3 截面，用户 11-17 追加）在 [`giant/`](giant/README_CN.md)。

## 怎么重建
`python -X utf8 art/cbc_rotary_cannon_20261117/build_rotary.py`（`--quick` 不出动画）。依赖 numpy、Pillow、仓库 `art/phalanx_20261104` 与 `tools/ai/polygon_triangles.py`；环境变量 `CBC_JAR` / `CREATE_JAR` 指向 CBC 与 Create 的 jar（只读它们的炮座/转台/车轴 JSON 和贴图当参照，见 `cbc_reference.json`；本次用的是公开 CBC 5.8.2，整合包 5.8.3edited 未核）。

## 结构（每件都有用途）
- 链（炮轴向前 -Z，每模块 = 一个 CBC 方块）：**弹鼓（闭口端，耳轴块后面）→ 机匣（耳轴块，在炮座上方 2 格）→ 炮管段 × N（每节 1 格，可重复）→ 炮口（开口端）**。默认 2 节，总长约 4.9 格、宽 0.99、高 1.43。
- 机匣：包住 CBC 原车轴的机匣体与顶盖；前部转子轴承 + 转子法兰；顶部右侧驱动电机 → 齿轮箱 → 轴承；电缆从电机沿右侧进右耳轴（电从炮座来）；顶部左侧敞口供弹槽（可见 6 发左右在走）进供弹口；下方抛壳口；解卡拨杆 + 警示灯（卡壳/强制冷却时动作）。
- 弹鼓：八角筒 + **收锥尾**（为了 60° 仰角时不碰 CBC 转台底板，见下）+ 后端装弹门；顶部输弹罩把弹链引到机匣；左侧余弹表；**左下进弹口**接地面弹链。
- 炮管：6 根方截面炮管（0.2 格），每节前端一道六角箍；炮口前端六角箍，管口画暗膛。
- **击发位置**：炮口焰和弹的出发点在**正下方那根炮管口**（炮轴下 0.27 格），转管转过它时击发，不是转管中心；`modular_layout.json` 的 `fire_point` 给出炮口方块内坐标，接入时射线起点和焰都用它。
- **地面弹药箱**（新方块 `rotary_ammo_box`，满格）：外观就是一个方块，按整体位置显示细节（见下方“弹药箱返修”）。**多方块**：相邻的箱子自动连成一个大箱——贴在一起的面无缝，框只出现在外露棱边上，整组只有一块显示顶部出弹口（带导轮），弹链从这里出去。游戏格式用原版 multipart：方块状态有 6 个 `north/south/east/west/up/down`（是否连着）加 `port`，共 54 个部件。`game_json/` 里是现成的 blockstate、模型和 16×16 贴图，箱体面带 cullface，相邻面会被剔除。
- **弹链**：一节 = 一发弹 + 链节（`belt_link.obj`，局部 X = 弹轴/弹链宽度，Z = 前进方向）。弹在 11-17 加大：弹壳长 0.26、粗 0.10 格，节距 0.13 格；机匣供弹槽和弹鼓输弹罩相应加宽。游戏里由渲染器按炮当前姿态算曲线：从箱口竖直出来、垂成弧线、迎着进弹口方向接进弹鼓，每 0.1 格放一节，射击时整条往炮那边走（两端跳回点分别藏在箱口和进弹口里）。直连会穿过炮座或炮身时，改从炮座侧面一个绕行点走（8 方向 × 两档半径 × 两档高度，取最短的不穿模路线）。
- 专用弹药物品：三发弹链（`ammo_belt_item.obj`）。

## 阴影返修（用户 11-17“感觉少了点阴影”）
按共用建模卡“贴图的阴影与材质”重画：
- 各面分开着色：顶面底色偏亮，带一圈凹缝（远边暗、近边亮）和角部螺栓；侧面上缘 1–2 px 亮唇，下缘是暗回边加 1 px 接触暗带，左亮右暗；底面整体压暗。
- 大块铸件和装甲侧面加凹面板：上沿最暗、下沿受光，角部螺栓。
- 弹鼓画周向焊缝，电机画散热槽，箍带画螺栓排，炮管加深两侧暗带。
- 不烘方向性大阴影。网格面的贴图 v 一律朝下坡，所以斜面同样是上缘亮、下缘暗。
- 预览改用 MC 原版面光照（顶 1.0、南北 0.8、东西 0.6、底 0.5），旧版的柔和平光会把层次洗掉。
- 改前样图放在 `before_shading/`。`lit_vs_unlit.png` 对照有光照和无光照，用来看贴图本身有没有层次。是否到位仍待用户评价。

## 弹药箱返修（用户 11-17，定为方向 J）
- 历程：军绿罐体 → 每格重复花纹 → 去暗线 → 军绿版 → A/B/C 与现成参考 → D 整体式 → E 极简 → F/G/H 只改边框 → I（E 去黄线）/J（D 去黄线）→ **用户选 J**，并指出“边角这里的亮线”不喜欢。
- **J = D 去掉所有黄线 + 去掉框条亮珠边**：
  - 箱面：橄榄木板缝；顶盖：两道筋；
  - 外框只在外露棱边；四角护角只在外角；底座边只在最下层；
  - 出弹口口沿为绿色；
  - 框条外沿与箱面同色，棱上只剩一道暗缝。护角保持原样。
- 对照：`ammo_box_j_corner_before_after.png`。实测竖棱处的亮线：亮度 76 → 43，与箱面相同。
- 部件 54 个；方块状态仍是 6 个连接布尔加 `port`，JSON 在 `game_json/`。
- 旧方向的图（`ammo_box_option_d/e.png`、`ammo_box_options*.png`）保留作对照。

## 动画分组（游戏里由渲染器每帧画，Blockbench 里是演示片段）
`rotor_*` 各模块转管同转；`round_XX` 槽内每发逐发前进、在罩里跳回；`clear_lever` 解卡；`lamp_glow` 警示灯（自发光遮罩 `rotary_cannon_emissive.png`）；`gauge_needle` 余弹表。片段：`aim`、`spin_up`、`fire`、`jam_clear`、`demonstration`（10 s：瞄准→预转→射击发热→卡壳停转/亮灯/拨杆→复位，首尾闭合）。

## 检查（`validation.json`）
- 42 处指定连接接实。
- 全宽 ±0.499 格：CBC 支臂在 |x| 0.5–0.625，随俯仰转的部件不能越过这条线。
- 用棱边采样判定：俯仰 −30°～+60° 都不碰 CBC 支臂和转台。弹鼓尾端 1.32 格是试出来的上限，1.40 时 50° 就会碰。
- 炮管接缝在整段演示中错位为 0；槽内弹链全程留在槽里或罩里；所有循环片段首尾一致；6 节炮管版另有一份检查（`validation_6_segments.json`）。
- 弹链部分按预览摆放（左后方一组 5 块弹药箱，出弹口在离炮最近的那块）检查：方位每 15° × 俯仰 −30/0/30/60，共 96 个姿态，弹链长约 1.8–5.1 格。路线绕行后只有 1 个姿态仍穿模（方位 135°），交给运行时再处理。

## 文件
- 图集：`rotary_cannon.png`（512²，约 16 px/格）、`_heat_warm/_heat_hot.png`（只有炮管与管口换色）、`_emissive.png`（警示灯）。
- 工程：`rotary_cannon.bbmodel`（耳轴块局部坐标）、`rotary_cannon_mounted.bbmodel`（含 CBC 参照）、`rotary_cannon_demo.bbmodel`（加炮口焰/曳光演示）、各模块 `*_module.bbmodel`、`ammo_box/belt_link/ammo_belt_item.bbmodel`。
- 游戏网格（OBJ，方块局部坐标，枢轴 (0.5,0.5,0.5) = 炮轴）：每模块 `*_static.obj`（不动部分）+ 活动件（`receiver_rotor_receiver/feed_belt/clear_lever/lamp_glow`、`drum_gauge_needle`、`barrel_rotor_segment_0`、`muzzle_rotor_muzzle`）+ `*_full.obj`（物品用）。坐标换算与枢轴见 `modular_layout.json`。
- 预览：`preview.png`、`preview_ammo_box.png`、`ammo_box_multiblock.png`、`ammo_box_before_after.png`、`shading_before_after.png`、`multiview.png`、`textured_vs_grey.png`、`lit_vs_unlit.png`、`receiver_detail.png`、`heat_states.png`、`ammo_item_and_box.png`、`belt_follow.png`、`modular_comparison.png`、`animation.gif` + `animation_contact_sheet.png`。

## 没做 / 待验
- Blockbench 图形界面往返、Minecraft 实机渲染（光照、光影、远处可读性）都还没看。
- 炮口焰、曳光、烟、弹壳、发热：离线预览里只是示意；容器真游戏展示（`realgame_showcase.mp4`、`realgame_showcase_frames.png`，做法见 `tools/ai/rotary/realgame/README.md`）里已有一版游戏内画法，用户还没确认。第二版之后修了穿模（炮座支臂跟炮同向、抛壳落到炮座前方、贴片不切进炮身），见 `tools/ai/rotary/realgame/README.md`。
- 弹链曲线和绕行在游戏里由渲染器实现，这里是同一套规则的离线演示。
- 弹药箱组的规则（提案：组内任一块离炮座 3 格内就自动连最近的一门，一组只连一门炮，组容量 = 块数 × 单块容量）、出弹口选哪一块（提案：离炮最近、顶面外露的那块）、配方都还没定。
