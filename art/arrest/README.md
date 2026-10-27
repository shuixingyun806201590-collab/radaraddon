# 舰载阻拦索（AG-1）美术资产

阻拦索滑轮座（= 阻拦机）、尾钩座 + 钩臂 / 钩头（partial）、菲涅尔着舰透镜，原创几何与像素贴图。
钢索、弓形支架、透镜亮灯由 Java 渲染器按同一贴图画（`ArrestQuads`）。任务卡：`docs/ai/tasks/2026-10-27-arresting-gear.md`。

## 参考的公开资料（只取结构与数量级，不取任何图像）
- 阻拦索：甲板上 3–4 根、间距约 12 m，钢索被弓形弹簧支架托离甲板几英寸，两端经导缆滑轮进甲板下的阻拦机；
  Mk 7 液压阻拦机约 104 m 内拦停 50 000 lb / 130 节；福特级 AAG 用水涡轮 + 感应电机闭环控制
  （[Military History Wiki](https://military-history.fandom.com/wiki/Arresting_gear)、[NAVAIR](https://www.navair.navy.mil/node/11346)、
  [Wikipedia AAG](https://en.wikipedia.org/wiki/Advanced_Arresting_Gear)）。
- 尾钩：机腹铰接的钩臂，钩头喉口朝前，钢索沿臂下滑进喉口；钩头会在甲板上弹跳（hook skip）。
- 菲涅尔透镜：竖排光格，琥珀色光球对一排绿色基准灯，最下面偏红 = 太低；两侧红色复飞灯
  （[Air & Space "The Meatball"](https://www.airspacemag.com/how-things-work/the-meatball-8421491/)）。
- 画法按 [TK-ART-001](../../工作经验/tech/TK-ART-001-minecraft-pixel-materials.md)。

## 目录
| 路径 | 内容 |
|---|---|
| `texture.py` | 128×64 像素贴图（8×4 格，每格 16×16，全不透明，确定性） |
| `build.py` | 唯一几何源 → 下面全部文件；`--check` 只核对（与仓库逐字节一致 + 几何校验） |
| `assets/radaraddon/models/block/arrest_sheave.json` | 滑轮座（整块，顶面 y 16 = 甲板；北面顶上导缆器：侧板 + 辊子 + 压板，钢索出口 (8, 17.6, 0)） |
| `assets/radaraddon/models/block/tailhook.json` | 尾钩铰座（只有铰链：贴机腹的安装板 y 15–16 + 两片带加强筋的耳片 + 铰销，铰点 (8, 13, 4)；装在机腹下面一格） |
| `assets/radaraddon/models/block/tailhook_root.json`、`tailhook_arm.json`、`tailhook_head.json` | partial：根部铰接眼、钩臂 1 m 一段（轴沿 +Z 过 (8, 8)）、J 形钩头（钩跟后下棱 = 钩尖 (8, 5.6, 2.4)） |
| `assets/radaraddon/models/item/tailhook.json` | 物品图标：铰座 + 放下 45° 的 1 m 钩臂 |
| `assets/radaraddon/models/block/landing_lens_0.json` … `landing_lens_10.json` | 多方块透镜（7 宽 × 3 高）的 11 个部件格：从同一份结构几何（底座、灯箱 + 9 格光球灯座、两侧灯臂 + 绿色基准灯座、红色复飞灯座）按格切出，切面不出面；部件格与灯位 = `LensLayout.java` |
| `assets/radaraddon/models/item/landing_lens.json` | 透镜物品图标：整座透镜缩到 1/4 |
| `assets/…/blockstates/`、`models/item/`、`data/…/loot_tables/` | 阻拦机 / 尾钩 4 朝向，透镜 4 朝向 × 11 部件；物品模型；掉落表（透镜只认根格 `part=0`） |
| `validation.json` | 校验结果 |
| `preview/index.html` | 自包含 3D 演示（Three.js r128）：设备模型（放尾钩、着舰演示：钩住 → 停住回拉 → 自动脱钩收钩 → 钢索收回；透镜）+ 拦阻回放（速度 / 尾钩载荷曲线） |
| `preview/template.html`、`preview/replays.json` | 模板与回放数据（`python tools/ai/test_arrest_sim.py --dump art/arrest/preview/replays.json`） |

## 约定（改模型必须遵守）
- Java 方块模型空间 0..16 px = 1 格；方块状态按 FACING 转 y。滑轮座北 = 钢索伸出方向，尾钩北 = 机头，透镜北 = 灯面。
- 钢索中心在甲板上 `WIRE_HEIGHT`（= `ArrestTuning.WIRE_HEIGHT`），出口在北面中心（= `ArrestWireGeom.endA`）。
- 铰点 = `TailhookGeom.pivot`（底面上 `PIVOT_Y`、向机头 `PIVOT_FWD`）；钩尖 = 臂端沿臂 `HEAD_EXT`、垂直臂向下 `HEAD_DROP`，
  `build.py` 在臂角 0..`HOOK_MAX_DEG` 逐度核对钩头 + 臂端没有任何角点低于钩尖（贴甲板、回弹、判钩与画面同一点），
  钩臂摆动全程不碰安装板、耳片不碰铰接眼；Java 选择框 `TailhookBlock.SHAPE_N` 要罩住铰座模型（资源测试核对）。
- 透镜：部件格 `LENS_CELLS_RU`、灯位常量与 Java `LensLayout` 同值，各格模型包围盒 = `LensLayout.SHAPES`（选择框），布局左右对称（镜像换对称部件）；
  `tools/ai/test_arrest_assets.py` 逐项核对。灯座面就是渲染器画灯的那一层。
- 贴图格 `cable` / `support` / `light` 被 Java 直接引用（`ArrestQuads.TILE_*`），改号同步改 Java；`tools/ai/test_arrest_assets.py` 核对。
