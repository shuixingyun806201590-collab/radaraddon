# GAN-A 龙门吊美术：小车座、行走座、重轨

- 状态：第一版已做（用户 11-05："关于美术 你先基于目前的吊机的经验来先自己搞"，改由 Opus 照扁平吊机美术做；GPT 之后可按本卡第 2 段再出正式版替换）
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
- 预览：`tools/ai/build_gantry_preview.py`（three.js 按模组自己的模型和贴图搭一台龙门吊），截图 `docs/ai/previews/gantry/gantry-overview.png`、`gantry-blocks.png`、`gantry-blocks-side.png`。
- 实机待验：贴图在游戏光照下的明暗、物品栏图标、挂梁下小车的翻转是否自然。
