# GAN-A 龙门吊美术：小车座、行走座、重轨

- 状态：第二版已做（用户 11-05："关于美术 你先基于目前的吊机的经验来先自己搞"，改由 Opus 照扁平吊机美术做；11-06 "龙门吊的相关模型你重置一下 一堆bug 还很丑" 重做；GPT 之后可按本卡第 2 段再出正式版替换）
- 来源：[PL-015](../plans/PL-015-gantry-crane-20261105.md) 第 6 段 GAN-A；用户 10-21 定"美术资源给 GPT 做"，11-05 选"专用重轨方块"。方块已用现有贴图拼了临时模型（GAN-1 / GAN-2），本卡只换模型和贴图。
- 执行：GPT（美术）；只交美术，不改 `src/main/java`，不构建游戏包，不碰三包
- 审查：Claude Opus 5.5（接入时核对朝向、尺寸、贴图、方块状态）
- 交付分支：`art/gantry-20261105`，目录 `art/gantry/`，参照 `art/vikhr` 的结构（README、预览图、校验 json）；接入由 Opus 把模型 / 贴图拷进 `src/main/resources/assets/radaraddon/`
- 玩法：[GAN-1 小车座](2026-11-05-gan1-trolley.md)、[GAN-2 行走座 + 重轨](2026-11-05-gan2-gantry-base.md)、[GAN-4 抬吊](2026-11-05-gan4-tandem-lift.md)
- 不许碰：方块 ID 与方块状态（下表已定，模型按约定朝向出）；现有吊机方块（回转座、伸缩钢臂、吊臂头、吊钩、滑轮）的模型

## 1 风格
和现有扁平吊机一套：Create 安山合金 / 黄铜机械风，黄色（RAL 1003）警示件配灰色钢结构、黑黄警示条。Minecraft 像素风，每格 16 px，不透明。和临时模型（`create:block/andesite_casing`、`bearing_top`、`gearbox`）放在一起不突兀。

## 2 方块（必须：Blockbench Java Block 模型 + 贴图；元素坐标 0..16，碰撞是整格，模型别超出整格）
| ID | 作用 | 方块状态 | 原始朝向约定（按这个方向出，其余由方块状态旋转） |
|---|---|---|---|
| `crane_trolley` | 龙门吊小车：在主梁上前后走，下挂吊臂头和吊钩 | `facing`（n/e/s/w，正转往这边走）× `vertical_direction`（down = 骑在主梁上，up = 挂在主梁下） | 原始模型：骑在主梁上（主梁在下方，down），行走方向朝北。4 个轮子贴底面、前后成对，轮轴沿东西；顶面是挂吊臂头的平台。挂主梁下用 x=180 + y 旋转得到（已在 `blockstates/crane_trolley.json`），所以模型上下要说得通：轮子翻到顶上抱住主梁 |
| `crane_gantry_base` | 龙门吊行走座：放在重轨一端，门架从它正面接出去 | `facing`（n/e/s/w，门架方向 = 行进方向）× `powered` | 原始模型：正面朝北（门架在北边）。正面画一个能看出"连接门架"的法兰 / 箭头；后面（南）是 Create 轴的接口面（会画一根转动的半轴，留中心 4×4 孔位）；左右（东、西）也是读轴的面（同样留孔位）；顶面一盏红石灯：`powered=false` 灭、`true` 亮（两个模型，同 `crane_base` / `crane_base_powered`） |
| `crane_rail` | 龙门吊重轨：门腿和人踩在上面 | `axis`（x / z） | 原始模型：轴向 z（南北）。整格：台身 + 顶上一条工字钢轨（轨顶可以高出台身 1–2 px，但不超出整格），两侧可加压板 / 螺栓；铺成一排时首尾接得上 |

物品模型用方块模型。另交三张 16×16 物品栏预览图。

## 3 交付清单
- `art/gantry/models/block/*.json`（`crane_trolley`、`crane_gantry_base`、`crane_gantry_base_powered`、`crane_rail`），贴图 `art/gantry/textures/block/*.png`，命名 `radaraddon:block/<名字>`。
- `art/gantry/README.md`：每个模型的朝向说明；`contract.json`：模型文件 → 方块 ID / 方块状态的对应。
- 预览：每个方块四个朝向的截图（Blockbench 截图即可）；小车两种挂法各一张。

## 4 验收（Opus 接入时核对）
1. 方块状态不改（`blockstates/*.json` 只换 `model` 路径或不换）；模型按第 2 段原始朝向，放进游戏后：小车正面 = 正转方向、挂主梁下时轮子在上；行走座正面朝门架、后面对着轴；重轨沿 `axis`。
2. 没有半透明贴图；元素坐标在 0..16 内；贴图尺寸 16 的倍数。
3. 与临时模型同尺寸的碰撞（整格），不影响 GAN-1 / GAN-2 的逻辑（只是外观）。

## 5 结果
- 第一版（Claude Opus 5.5，11-05）：`tools/ai/gen_gantry_art.py` 生成 9 张贴图（`crane_trolley_frame / wheel / tread`、`crane_gantry_port / flange`、`crane_rail_bed / plate / head / web`）和 4 个模型（`crane_trolley`、`crane_gantry_base`、`crane_gantry_base_powered`、`crane_rail`）。配色、画法照伸缩钢臂（`gen_telescopic_boom_art.py`：暗钢 + 黄铜 + 黄黑警示，平色加阴影色、不加噪点），并复用它的钢板 / 铰座板 / 卷筒 / 吊钩警示贴图，多元素 cutout 模型，元素间没有共面（RIG-8 闪烁教训）。方块状态、ID、碰撞都没改。
  - 小车：四个轮子（侧面是带轮毂的圆盘）、两侧带铆钉的边梁、黄黑警示端梁、顶板、顶板上一个起升卷筒（两侧挡板）；挂梁下时方块状态整个翻过来，轮子抱住主梁、卷筒朝下。
  - 行走座：正面黄黑警示边框里一个八颗螺栓的黄铜法兰盘（门架接这面）；后 / 左 / 右是带黄铜轴套的轴口（Create 半轴从中间出来）；顶板上红石灯（灭 / 亮两个模型，用原版红石灯贴图）。
  - 重轨：混凝土底座、两块垫板、钢轨（轨底 / 轨腰 / 亮色轨头），轨头齐方块顶面，腿和人站在轨头上。
- 第二版（Claude Opus 5.5，11-06，用户："龙门吊的相关模型你重置一下 一堆bug 还很丑"）：三个模型、生成器重写，第一版的问题逐条改掉：
  - bug：重轨不是整格却按整格遮挡，贴着它的方块面被剔掉、能看穿世界 → `CraneRailBlock` 加 `.noOcclusion()`，碰撞 / 选框改成模型形状（12 px 台身 + 轨，两轴各一套）；只有台身的底面和四个侧面对整格邻居剔面，台身顶面和钢轨从不剔。
  - bug：行走座外壳是实心的，Create 的半轴（`CraneBaseRenderer`）画在方块中心被整个盖住 → 外壳改成四面墙 + 底板 + 顶板的空壳，后 / 左 / 右墙的轴口贴图中心是透明孔（半径 3 px，外圈暗钢、黄铜轴套），能看到里面转的半轴；正面（门架面）封死、画黄铜法兰。墙角对缝，没有缺口。
  - bug：第一版有几处同向共面（内底板与底板顶面等）→ 全部去掉；新测试逐对检查元素同向共面重叠，轮子十字的宽盒比高盒窄 0.05 px（侧面藏进高盒，按 zfight 经验），两盒同一处映射同一像素；`test_model_zfight.py` 不再报这几个模型。
  - 丑：小车改成黄色（RAL 1003）车身 + 黑黄警示端梁，四个轮子用"高盒 + 宽盒"十字拼成近圆形，轮毂贴图；顶上起升卷筒（两侧挡板）+ 驱动电机 + 联轴器；轮子之间留空，从下面能看到边梁和主梁。行走座四角包黑黄警示边，顶上红石灯底座。重轨换成浅色混凝土台身、两块垫板、工字钢轨（轨底 / 轨腰 / 亮色轨头），轨头齐方块顶面。
  - 贴图（`crane_trolley_paint / stripe / wheel / tread / motor`、`crane_gantry_shell / port / flange`、`crane_rail_bed / plate / head / web`），删掉 `crane_trolley_frame.png`；所有面写明 UV、cutout、`ambientocclusion: false`。方块状态、ID、物品模型不变。
  - 测试：`tools/ai/test_gantry_art.py`（34 项：贴图存在、元素在格内、无同向共面、轮子十字同像素、轴口在方块中心透明、正面封死、重轨不遮挡 / 形状 = 模型 / 剔面规则、小车方块状态没动）。
- 第三版（Claude Opus 5.5，11-06，用户："这轮子都没建模好啊"，附码头门座吊 / 龙门吊参考图）：
  - 新方块 `crane_gantry_bogie` 龙门吊行走台车（`CraneBogieBlock`，顶层类，`HORIZONTAL_AXIS`，放在重轨上自动顺轨；`noOcclusion`、形状 = 模型；无方块实体、无逻辑，只是门腿的脚，粘进门架跟着走；能走多远仍由行走座那条重轨决定）。模型：两只 7 px 双轮缘车轮（踏面 x 6..10 = 轨头，y 0 = 轨顶，轮缘伸到轨头两侧下方 0.5 px）、小号黄铜轴箱和吊杆、黄色端梁（两端警示条）、一侧行走减速电机、立柱和门腿座板。新 ID 只追加（方块 + 物品），配方 / 掉落 / 中英文名与提示。
  - 小车轮子改成 6 px 圆轮（三层嵌套盒拼像素圆），上部整体抬 2 px。
  - 轮子侧面贴图改成"一个模型像素一个贴图像素"的轮面图集（`crane_trolley_wheel.png`：7 px、6 px 轮面和 2 px 轴箱盖），暗轮辋 + 亮轮辐 + 黄铜轮毂，远看能认出是圆轮；嵌套盒每层窄 0.05 px，同一点同一像素。
  - 演示页：`tools/ai/build_gantry_demo.py`（three.js，可开大车 / 小车 / 起升，速度、限位、碰到方块停、拆开瞬间回原位都照游戏规则；轮子不转，游戏里也是静态模型）。截图 `gantry-demo-overview.png`、`gantry-bogie.png`、`gantry-trolley-wheels.png`。
  - 测试：`test_gantry_art.py` 55 项（加：轮子一模型像素一贴图像素、台车踏面在轨头上、轮缘在轨头两侧、台车注册 / 方块状态 / 形状 = 模型 / 放在轨上顺轨）。
- 预览：`tools/ai/build_gantry_preview.py`（three.js 按模组自己的模型和贴图搭一台龙门吊），截图 `docs/ai/previews/gantry/gantry-overview.png`、`gantry-blocks.png`、`gantry-blocks-side.png`、`gantry-trolley.png`（第二版）。
- 编译待验：`CraneRailBlock` 的 `noOcclusion` / `getShape`；第三版 `CraneBogieBlock` 与注册。实机待验：行走台车放在重轨上的朝向、轮缘与轨头的贴合、粘进门架后跟着走；贴图在游戏光照下的明暗、物品栏图标、挂梁下小车的翻转、轴口里半轴是否看得见、重轨旁方块不再透视。
