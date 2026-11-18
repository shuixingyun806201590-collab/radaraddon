# VART-1 多方块载具美术资产（T-72B3 类 + BMPT 类）

- 状态：第 1 批已交（离线校验过，运行待验）
- 来源：用户 11-18 需求（整合会话 session_01SwoeVDMmcxhb1tnsJRg9fP 转派）
- 执行：Claude（本会话 VART-1）；审查：用户 11-18 省 token 约束，不开审查
- 基线：`card/vehicle-art@1d68577` ｜ 分支 `feat/vehicle-art`
- 部署：不部署；不改 Registry ID / NBT 键 / SavedData；不新增注册；不碰 main
- 相关技术卡：TK-022（座圈/耳轴）、TK-010（TAOV 坦克）、lessons/copycat-shapes.md、lessons/tracks.md

## 1 目标
用**已注册**方块拼两台写实外形的多方块坦克，作为新一类美术资产：玩家可一键放置；以后可选导出给战役/TAOV 刷出。参考图（`docs/ai/assets/vehicle-art/`）只取风格比例，按真车外形自己设计。

## 2 已证事实
- 现有程序生成链：`tools/ai/ground_blueprint.py`（`gb.encode` 写原版结构 NBT + gv 元数据，`t72.nbt`）、`tools/ai/ifv_blueprint.py`（copycat + `taov_schematic()` 导出 TAOV 蓝图）。
- copycat：Copycats+（`copycats:copycat_*`），方块实体必须写同材质 `Item`，否则空 X 框（lessons/copycat-shapes.md）。
- 出图：`tools/ai/mc-render/mc_render.py`（真实方块模型，WebGL 离线）。
- 炮塔：`radaraddon:turret_ring` 上方**胶粘**结构激活成部件；`turret_trunnion` 装真 CBC 炮（TK-022）。

## 3 设计（默认方案）
- **资产形式**：原版结构模板 `data/radaraddon/structures/vehicle_art/<名>.nbt`，`/place template radaraddon:vehicle_art/t72b3 ~ ~ ~` 或结构方块放置；静态展示可直接用，VS 物理化由玩家照常组装。战役刷出（TAOV 蓝图导出）放第二步，见题 4。
- **生成器**：新脚本 `tools/ai/vehicle_art.py`（复用 `ground_blueprint` 编码与 `copycat_shapes`），`gen` 写 NBT，`render` 出预览到 `docs/ai/previews/vart1/`。不手工逐块写。
- **比例**：约 1 格 ≈ 0.6 m（真车 ×1.6）。T-72B3 类：车体 11×6（含履带 7 宽）×3 高，炮塔 6×5×2，炮管伸出 6，总长约 17。BMPT 类：同车体，矮平炮塔 + 双 30 mm + 两侧 2 联导弹筒。
- **方块清单**（只用已注册 ID）：
  - 主体装甲：`radaraddon:rolledhomogeneousarmourlightgreen`、`compositearmourlightgreen`、`spacedarmourlightgreen`
  - 爆反/附加：`neralightgreen`（楔形炮塔、车首、侧裙挂块）；车尾格栅：`fencearmourlightgreen` / `fencearmourtoplightgreen`
  - 伪装：`forestcamo`（网）/`forestcamoblock`，沙漠涂装换 `sand*`
  - 外形细节：Copycats+ `copycat_slope/slope_layer/layer/beam/slab`（材质见题 2）
  - 灯/观瞄：`frontlightlvse`、`backlightlvse`、`tankperiscope_1..3`、`periscope`
  - 武器挂件：`heavymachinegunstandlow`（顶置机枪）、`multiplesmokelauncherfuhe`/`smokelaunchersanxing`（烟幕）、`antitankmissilelaunchersixing`（BMPT 导弹筒）、`sandbag_*`（可选车顶杂物）
  - 履带：`radaraddon:track_heavy_interleave` 或 `track_heavy`（每侧一排 7–9 格），端轮 `track_big_sprocket` / `track_big_idler`
  - 炮：CBC 大炮钢管 + 炮闩（T-72）；CBC 机炮管 ×2（BMPT）
- **可动部件接法**：履带 = 本模组履带格直接成排（同 t72.nbt 朝向/属性）；炮塔 = 车体顶 `turret_ring`，其上炮塔方块**在结构里预置强力胶实体**（激活即转）；炮 = 炮塔前 `turret_trunnion` + CBC 炮。只放方块，不改任何 Java。
- **明确不做**：新方块/贴图、改履带/座圈代码、AI 驾驶接入、部署。

## 4 验收
- `vehicle_art.py check`：两份 NBT 存在；所有方块 ID 在本模组 blockstates / 已知外部模组白名单内；copycat 都带同材质 `Item`；尺寸符合第 3 段。
- 每台 1–2 张离线预览图（iso + 侧视）入 `docs/ai/previews/vart1/`。
- 游戏内（交整合，运行待验）：`/place template` 放出不缺块、无 X 框；激活座圈炮塔可转。

## 5 待用户拍板（每题带默认）
1. **比例**：默认 1 格 ≈ 0.6 m（总长约 17 格）；可选 1:1（约 10 格，细节少）或 ≈0.4 m（约 25 格，更精细）。
2. **copycat 主材质**：默认本模组 `rolledhomogeneousarmourlightgreen`（与装甲同色）；可选 Steam 'n' Rails 绿色机车钢。
3. **涂装**：默认森林绿 + `forestcamo` 网；可另出沙漠版。
4. **用途**：默认先只做可放置结构模板（展示/玩家组装）；要不要同时导出 TAOV 蓝图供战役刷出（只外形，不接 AI 驾驶）？
5. **可动程度**：默认装座圈 + 耳轴 + 真 CBC 炮且预置胶（能转能打）；可选纯静态（全装饰方块，最省事）。

## 6 结果
- 用户 11-18 拍板：“先做模型 不加入AI” → 题 4 = 只做结构模板、不导出 TAOV；其余按默认。
- v1（`effceee7`）用户评“一坨”。v2 返修：
  - 履带改回本模组 `track_heavy` 原样（用户：“履带系统我们mod有”），`skirt=true` 用自带侧裙，不再自拼假侧裙；
  - 挡泥板上一排储物箱 / 油箱盖住车体侧壁；T-72B3 侧裙前段外挂一排浅灰爆反块；
  - 炮塔：一层本体 + 两侧 45° 斜面收窄，前缘竖直楔块 + 12 px 顶板（炮从炮塔里伸出），烟幕弹 / 机枪 / 瞄准镜 / 天线；
  - 装甲换纹理更素的 `highhardnessarmourlightgreen`；去掉车尾两层格栅墙、炮塔尾部格栅笼。
- v2 用户评“还是不行”，选定问题：方块格子感太重、炮塔 / 车体形状不像。v3：大面积改纯色材质（车体 / copycat 材质 `minecraft:green_terracotta`，楔块 `lime_terracotta`，储物箱 `green_concrete`，推土铲 `gray_concrete`），本模组 / 面包方块只留爆反块、格栅、伪装网、武器挂件；炮塔前缘楔块俯视呈 V 形。
- v3 用户评“还是不行，再细看差在哪”。对照参考图逐项改（v4）：①关掉履带自带沙色短侧裙（仍用 `track_heavy` 的负重轮 / 环带），外挂车体同色侧裙到上段履带，B3 前段浅灰爆反块、BMPT 前端深色爆反；②T-72B3 炮塔：楔块前脸竖直、顶面成比炮塔顶高的眉沿，炮从两楔之间凹槽伸出，顶层降到 12 px，指挥塔 / 瞄准镜垫高；③车尾斜坡改竖板；④BMPT 武器站缩成 3×4 底座 + 炮架，两侧导弹筒上下两层，车长瞄准镜上高杆。
- v4 用户：“你看不出来和图片的差别吗”→ 同意 v5 重做（“写”）。实测参考图：负重轮 ≈ 0.7 格，参考车约 0.8–1 m/格，好看在于细节都在半格以下。v5：
  - 比例改 1 格 ≈ 0.85 m（**推翻题 1 默认的 0.6 m**）：每侧 8 格履带 = 诱导轮 + 6 负重轮 + 主动轮，同真 T-72；
  - 主炮改装饰炮：`create:shaft`（4 px 细杆）+ copycat 细梁抽烟器 / 防盾；**不再有耳轴与 CBC 炮（推翻题 5 的“能打”）**，座圈仍可转；BMPT 双 30 mm = 两根 4 px copycat 细条；
  - 细节用 copycat 薄板 / 细条 / 斜面在格内拼；挡泥板储物箱、侧裙 6 px 条、发动机格栅（铁活板门）、浅色楔块、8 px 瞄准镜箱；
  - 胶框按炮塔件外包盒自动算（不再强制以座圈对称）。
- v5 用户“还是不够”→ 选“堆细节”。v5.1：侧裙爆反块高低错落分块、车尾附加油桶 + 自救木、尾舱储物筐 + 伪装网、炮塔两侧烟幕弹、炮长舱盖、BMPT 舱盖 + 前视观瞄。硬约束：0.85 m/格下整车外表约 250–300 格，单格只能放一块，细节密度到此为止的大头靠格内 copycat 形状。
- v6（学 createmod BMPT“终结者”展示图：1848 块、154 种状态，靠多材质面板 + 高低错落打碎大面）：挡泥板箱三材质 × 三高度轮换、炮塔顶带框凸起面板、前大灯；结论见第 7 段——参考图更像 Blockbench 模型 + 光影，方块拼法到不了。
- v7（用户“好了点但整体模型就不像”）：查轮廓——车体顶离地 ≈ 2.1 m（真车 1.5）、炮轴 ≈ 2.5 m（真车 1.7），整车高一格像高箱子。改：座圈下沉到 u=0，车体顶只剩 u=1 底部 4 px 甲板，炮塔 / 炮整体压低一格；挡泥板箱降到半格；油桶 / 自救木贴车尾。
- v8（用户“炮塔总做得像无炮塔坦歼”）：炮塔改成独立坐在车体上的圆顶（每格下 12 px 竖直 + 上 4 px 斜收），前脸楔块高墙、炮从防盾伸出，整体后移一格露出前甲板；挡泥板箱压矮。限制：0.85 m/格下炮塔只有 3×4×1 格，圆顶读不出来——要像样的炮塔须放大比例（轮子会变小变密），待用户定。
- v9（用户“炮塔嵌在车体里”）：去掉甲板板与挡泥板储物箱，车体顶一片平，炮塔整个露在上面。
- v10（用户同意放大重做，“那你做吧”）：1 格 ≈ 0.45 m（**再次改比例**）。车体 15–17 格长、3 层高（顶离地 ≈ 1.5 m），首上装甲 3 格长缓坡；履带每侧 14 格（负重轮变小变密）；T-72B3 炮塔 5 宽 × 7 长 × 2 层独立圆顶（底下 2 px 座圈缝、侧面竖直 + 斜收），前缘 V 形楔块，炮塔前留一格平车顶再接首上装甲；125 mm 炮用 8 px 细梁。BMPT 武器站 3 × 6 方箱 + 双 30 mm（间距 1 格）+ 两侧上下两层导弹筒。方块数 430 / 417。
- v11–v12（用户“首上太别扭”→“就是因为连续斜面才别扭”）：去掉悬空的挡泥板翘片 / 推土铲；车顶平铺到车头（前两格爆反砖），车鼻 = 短陡首上 45° + 往后收的下首 45°（侧面尖鼻），挡泥板列同样收鼻。
- v13（用户 11-18 给 99A 类方块车参考图 2 张：“copycat 不够就自己做个类似的伪装方块，形状更细”——授权新增注册）：
  - 新方块 `radaraddon:fine_shape`（精细伪装块）+ 方块实体 `radaraddon:fine_shape`：NBT `Material`（方块状态）、`Parts`（int 数组，每零件 7 个数 `[kind,x0,y0,z0,x1,y1,z1]`，0..16 px；kind 0 长方体、1..12 沿 x/y/z 拉伸的直角三角楔、去掉 4 角之一，任意角度斜面），≤ 64 零件。类：`art/FineShapeParts`（纯几何）、`FineShapeBlock`（碰撞 = 零件外包盒并、`dynamicShape`、手持完整方块右键换材质）、`FineShapeBlockEntity`、`FineShapeSnapshot`、`client/FineShapeModel`（IDynamicBakedModel，按材质各面贴图烘焙、按快照缓存）；`ClientSetup.onModifyBaking` 包模型。不改已有 ID / NBT / 通道。
  - 车：炮管 8 px 热护套 + 抽烟器 + 防盾；炮塔俯视 45° V 形楔块、两侧内倾、后角俯视倒角、圆顶顶面；侧裙 3 px 薄板 + 下沿倒角，B3 爆反 5 px 盒前后留缝；BMPT 双 30 mm 同格两管。脚本 `fpart()`（车体局部 px → 方块内，含 r 轴镜像）+ `fine_faces()`（与 Java 同算法，预览用）。
- 预览：copycat 按 `copycat_shapes` 真斜面画（OBJ）；履带 = 方块静态模型 + `geo/track_heavy.geo.json` 的负重轮 / 诱导轮 / 主动轮 / 履带板静止姿态。
- 文件：`structures/vehicle_art/mbt_t72b3.nbt`（159 块，7×5×12）、`bmpt_terminator.nbt`（160 块）；预览 `docs/ai/previews/vart1/*-{iso,side}.png`。
- 离线已验：`vehicle_art.py check` 10 项 PASS。未编译 / 未部署；运行待验同上（放置、座圈激活、耳轴组炮）。

## 7 风险与未知
- 用户参考图精度高于 createmod 上最好的方块拼车（细炮管、薄楔板、曲面、真圆负重轮），判断为模型渲染；达到需模型资产或并入面包 B2 坦克零件（新增注册，待用户定）。
- 强力胶实体随 `/place` 旋转：v5 胶框不再对称（炮管伸到车首外），带旋转放置时胶框位置未实机确认。
- v5 炮是装饰件（不能开火）；要能开火须回到粗 CBC 炮管 + 耳轴。
- `create:shaft` 放在炮塔构件里应只当外形；未实机验。
- 履带板在方块底下约 8 px：放置时脚下要留一格（`/place template … ~ ~1 ~`）或组装成 VS 船。
- copycat 材质用带 facing 的本模组装甲块（`Material` 只写方块名 = 默认朝向），Copycats+ 是否接受未实机验。
