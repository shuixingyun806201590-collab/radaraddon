# PC-5 战斗机减速伞：VS 飞机着陆减速

- 状态：代码已推 `feat/parachute`；编译待验、实机待验；未部署
- 来源：
  - 用户 11-12 "那就正好做一下飞机用的减速伞"（直接需求，无策划卡）。
  - 用户 11-12 "主要是看战斗机的"：参考从航天飞机换成战斗机，伞型改为两种（单圆伞 / 双十字伞）。
  - 用户 11-12 "贴图不要做的太脏"：伞衣、伞舱贴图全部改成纯色，只画结构线（带条缝、加强带、面板线）。
  - r2：用户 11-12 "感觉减速的时间太长了？ 或者说减速的效果不太明显"：拉力加倍，40 m/s 以下改为线性衰减（见 §0 力）。
  - r3：用户 11-12 "可能还要快一点"：每顶伞 1.2 g，60 m/s 以下线性衰减。
  - r4：用户 11-12 "感觉伞的物理动画还需要精进 主要是感觉帧数低"：
    - 原因：渲染直接用服务端每 tick 同步一次的方向、速度、地面高度，转弯、下垂、贴地时伞按 20 Hz 一档一档跳；伞在尾流里几乎不动，显得僵；
    - 修法：客户端每帧把这三样平滑过渡（`DragCanopyEntity.easeDrawn`，指数平滑，和帧率无关）；整顶伞绕挂点慢慢画圈摆动、在尾流里抖（`DragChuteMath.sway`，几度，随速度增减，静止时为零）、伞衣快速鼓动（`pulse`）；十字伞伞片上有往后传的波纹、自由边拍动（`CrossShape.RIPPLE/FLAP`）；
    - 演示页：同上，另加刹车时机头下点、按帧耗时自动降分辨率、跑道标线合成一个网格；
    - 验证：演示页逐帧取样，tick 内部与跨 tick 的每帧移动量相同（没有 20 Hz 跳变）。
  - r5：用户 11-12 "然后是给它开个快捷键给机载雷达hud使用"（分支 `feat/drag-chute-hud`，从 integrate-20261014@21f8c8df5 拉出：integrate 上主通道 SetAirborneMode 码 13 已是 WPN、协议 377，弹射器通道协议 2 被旧测试锁定）：
    - 按键 `HUD_CHUTE`（默认 Backspace，与 `=` `\` `'` `` ` `` `-` 同一排着陆键；全模组无其他默认 Backspace），机载雷达 HUD 里按：本机有伞开着 → 全部抛掉；否则拉出全部装好的伞（含双伞舱；不管是否待命，同红石脉冲）；都用过 → 提示；没有伞舱 → 提示（动作栏）。
    - 新独立通道 `radaraddon:drag_chute` 协议 1，唯一的包 `DragChuteHudPacket`（C2S，雷达坐标）；雷达查找与"人在旁边"判定同弹射器 HUD 动作；不动主通道、不动弹射器通道。
    - 服务端 `DragChuteHud`：只读飞机 shipyard 包围盒内**已加载**区块的方块实体（先 `hasChunk`，最多 64 区块），按 `DragChuteMath.hudAction` 决定，再对每个伞舱发一次"脉冲"（同红石）。
    - 改到的共享文件：`RadarAddonMod`（注册通道一行）、`KeyBindings`、`HeadTrackRenderer`（读键 / 其他视角时清键）、`HudGearClient`、`LessonUiKit`、lang。
- 执行：Claude Opus 5.5（代码 + 离线测试 + 演示页）；编译 / 实机：Grok 4.7｜审查：按 REVIEW.md（VS 施力只走 `VsPhysics`，不碰物理线程 5 类）
- 基线：`feat/parachute`@b1e54d2b0（PC-4 r5 之上）｜分支：`feat/parachute`（r1–r4）；r5 在 `feat/drag-chute-hud`（integrate-20261014@21f8c8df5 之上）
- 不许碰：VS 物理线程类、`CraneLiftOps`、`ordinance_tel/*`、`wingman/*`、主通道（不加包）、PC-1~4 的伞的行为与测试
- 演示页（私有 artifact，独立一页"战斗机减速伞"）：https://claude.ai/artifact/QcHFzagHbJ1EYJrBZW1HBa ；本地生成 `python tools/ai/build_drag_chute_demo.py --out <file>`

## 0 参考资料与结论
- **照片**（Wikimedia Commons 各分类，只在本地看，没有进仓库）：
  - 苏-27：`2019 RIAT 1P4A6693 / 20190718181132`、`Sukhoi Su-27UB of the Ukrainian Air Force`、乌克兰空军苏-27 训练（29531870888）；
  - 苏-30：`Su-30MKI (4)`；米格-29：孟加拉 36506 开伞 / 已开伞、波兰 105；
  - 歼-10：`China - Air Force Chengdu J-10A`（珠海）；
  - F-16：`ROCAF F-16A 6640 Landing Down Opened Drogue parachute`、`F-16 packed drogue parachute`；
  - 台风：`A Typhoon F2 ... deploys a brake parachute MOD 45147965`；F-2：`JASDF F-2A Drogue parachute left rear view`。
- **两大类**：
  1. **单圆伞（歼-10 / F-16 / 台风 / F-2）**：带条（ringslot）圆伞；伞舱在垂尾根部、尾喷口上方；一根长吊带（约 5.4 m）先到汇合点，再散成伞绳（约 5.5 m）；伞径约 4.6 m，伞深约 3 m；歼-10 白底、伞顶和伞边是黑色宽带；伞顶后面拖一个橙红色小引导伞。
  2. **双十字伞（苏-27 / 苏-30 / 歼-11）**：两顶十字形伞，伞绳直接从尾锥拉出（约 6.5 m），没有长吊带；每顶约 5 m；橙色伞顶、米白带条网格伞片、橙色伞边；四个角之间有开缝；两顶并排、左右各张开约 16°，比尾锥高，伞绳往后上方斜。米格-29 是单顶十字伞（本作未单做）。
- **过程**：主轮着地后马上开伞（机头还抬着）；先引导伞、再伞包、伞绳拉直、伞顶先鼓；伞稳定地跟在后面；慢到滑行速度后抛伞，伞落在跑道上。
- **力**：真实战斗机单伞约 0.2 g、苏-27 双伞约 0.45 g，其余靠轮刹，带伞滑跑约 600 m。VS 飞机没有轮刹：
  - r1 每顶伞 0.4 g（30 t、60 m/s），纯速度平方，单伞要 1260 m、49 s，双伞 790 m、33 s，后半段只靠轮子摩擦慢慢蹭，用户嫌太慢；
  - r2 每顶伞 0.8 g，且 40 m/s 以下拉力只随速度一次方下降（伞代替轮刹把飞机收住）：单伞约 630 m、22 s，双伞约 370 m、13 s。
  - r3 每顶伞 1.2 g（30 t、60 m/s），60 m/s 以下线性：单伞约 380 m、13 s，双伞约 230 m、7.5 s；单伞峰值约 1.4 g，双伞约 2.3 g（每顶仍在 2 g 上限内）。

## 1 实现
- `DragChuteMath`（纯）：每顶伞 `K·max(v, 60)·v`，K 让 30 t 的飞机在 60 m/s 得到 12 m/s²；单顶上限 2 g，每 tick 最多减掉一半速度；开伞进度同 RoundShape（8→26 tick）；
  - 超过 90 m/s 开伞会被撕断；
  - 自动开伞：主轮着地 10 tick，速度 15–90 m/s；
  - 低于 6 m/s 持续 10 tick 抛伞；
  - `trail`：低于 12 m/s 下垂、变瘪；
  - `overFloor`：不让伞钻地，保留横向方向；
  - `torque = r × f`：拉力在重心后方，会把机尾拉回航迹。
- `CrossShape`（纯）：十字伞几何。
  - 尺寸：伞顶方块半边 1.05 m，臂长 2.3 m，伞绳 6.4 m。
  - 张开形状：伞顶微拱；四片伞片外鼓、横向弧形，自由边内卷，角上留开缝。
  - 开伞过程：先出伞包，再拉成细长条，然后伞顶先鼓。
  - 引导伞挂在 1.8 m 的连绳上。
- `DragCanopyEntity`：一顶伞一个实体，`ROUND` / `CROSS`，`side` -1/0/+1。
  - 服务端每 tick 先 `VsPhysics.wake`，再 `applyForce` / `applyTorque`。
  - 每 4 tick 向下探一次伞下方的地面（跳过本机），结果同步为 `FLOOR`。
  - `stream()` 由服务端和客户端共用：抛伞时从画面上的位置出发，不会跳。
  - 自由飞行时保持左右张开的方向，双伞并排落地；不存盘。
- `DragChuteBlock(twin)` + `DragChuteBlockEntity`（新 NBT 键：`Deployed` / `Canopies` / `Color`）：
  - 单伞舱用物资空投伞重新装伞，双伞舱用重型空投伞；
  - 红石上升沿：未开伞时开伞，已开伞时抛伞；
  - 状态提示和物品说明用方块自己的 description id。
- 客户端：
  - `DragCanopyRenderer`：按 VsPhysics 渲染变换跟着船画。圆伞是 RoundShape 横向 ×0.64、纵向 ×1.1，配长吊带；十字伞用 `CrossCanopyDraw`。两种都拖引导伞。落地后压扁，抬高 0.4 m。
  - `CrossCanopyDraw`：画十字伞和引导伞。
- 资源：`gen_drag_chute_art.py` 生成：
  - 伞衣贴图 `drag_canopy` / `drag_canopy_cross`，镂空带条缝；
  - 伞舱模型（单 / 双 × 收起 / 用过）和 8 变体的 blockstate；
  - 外壳、舱门、边框、空舱贴图，都是纯色。
  - 语言、配方、掉落表另外写入。
- 新注册 ID：方块 / 物品 `drag_chute`、`twin_drag_chute`，方块实体 `drag_chute`，实体 `drag_canopy`。不加网络包。

## 2 验证
- `python tools/ai/test_drag_chute.py`：93/93，22 个变异全部抓到（r4 加摆动、鼓动、平滑过渡和伞衣波纹；r5 加 HUD 键、通道、扫描范围、手柄判定）。
- r5 同时跑：test_arrest_assets 95/95、test_gal_tutorials 变异 24/24；test_emals_assets 主通道 376 断言与 test_replay_screen_input（缺本地 joml 缓存）在 integrate 基线上本来就失败，与本改动无关。
  - 着陆滑跑（r3）：30 t、72 m/s，单伞约 380 m / 13 s，双伞约 230 m / 7.5 s，不刹车。
  - 开伞、撕断、抛伞的门槛；尾流下垂和防钻地；十字伞形状。
  - JS 演示移植与 Java 逐数对比。
  - 源码检查：只走 VsPhysics、先查活世界、顶层类、生成数据、注册。
  - 资源检查：贴图颜色数上限（不脏）。
- `test_parachute.py` 123/123、`test_retro_chute.py` 124/124（演示页导出了 RS 的时间常数）。
- 演示页截图看过：单伞、双伞、开伞过程、低速下垂（不钻地）、抛伞、落地并排。
- **待验**：
  - `compileJava`（本环境无离线 Gradle；只对改动类做过 javac 语法检查）；
  - 实机：VS 飞机自动开伞、拉力和转矩方向、低速下垂、抛伞落地、重进存档后伞舱显示"用过"。

## 3 r6 伞舱模型（用户 11-16 "radaraddon:twin_drag_chute 模型贴图有问题"，截图）
- 分支 `fix/twin-drag-chute-model`（自 integrate@1e7c42864）；只改生成器、模型、贴图和测试，无 Java 改动。
- 现象：截图里只有一个灰盒和旁边一块孤立的灰板，中间透出后面的世界。
- 根因（已用游戏同样的渲染方式复现：单面、按方向固定明暗）：
  - 机身没有前（北）面，默认由前盖挡住；但前盖四边各小 1 像素，留下一圈 1 像素的缝。
  - 方块面只画正面，从缝里看进中空机身，远侧的面是背面、不画，所以只剩"一块板"。
  - 单舱 `drag_chute` 同样有这个问题。
  - 以前的预览用双面渲染，把缝盖住了，没看出来。
- 另外三处：
  - 机身面的 UV 正好裁掉贴图边框线，整面纯灰，像没贴图。
  - 双舱的门只有 5.2×7.6，却套了整张 16×16 门贴图，被压扁。
  - 打开的门板上下面 UV 超出 0..16，会采到图集里的相邻贴图；门板前缘还是空的。
- 改法（`gen_drag_chute_art.py`）：
  - 机身补前面，围住前盖。
  - 大面（两边都 ≥3 像素）整张贴面板图，边框线和一圈铆钉露出来；薄面用一块无铆钉的纯色。
  - 外壳贴图加铆钉，仍是 4 色。
  - 双舱新增 `drag_chute_door_twin.png`，门画成 6×8，接近 1:1。
  - 门板外侧是涂装，内侧是钢板，六个面齐全，UV 全部在 0..16 内。
  - 方块形状、注册名、方块状态、NBT 都没动。
- 验证：
  - 新增 `tools/ai/test_drag_chute_model.py` 51/51，内容：UV 范围；封闭检查（每个省略的面都要被别的元素盖住）；面板框；门的比例；门板朝向；zfight；贴图。改动前的旧模型能被这些检查判失败。
  - 7 个变异全部抓到。
  - `test_drag_chute.py` 93/93。
  - 对比图：`docs/ai/previews/parachute/twin-drag-chute-v1-v2.png`。
- **待验**：实机看双舱、单舱的收起和用过两种状态（只改了资源，不需要编译 Java；进游戏前要重新打包）。
