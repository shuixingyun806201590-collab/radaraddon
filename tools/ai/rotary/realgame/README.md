# ROT-1 美术展示：容器真游戏录像（TK-017）

**只是美术展示，不是武器实现。** 把 `art/cbc_rotary_cannon_20261117/build_rotary.py` 导出的模型原样放进真 Forge 1.20.1 + CBC 5.8.2 客户端，用游戏自己的渲染（光照、AO、block atlas）看效果。录像为 `docs/ai/assets/cbc_rotary_cannon_20261117/realgame_showcase.mp4`。

## 测试模组里有什么（`stubs/*.java.txt`，不进 src）
| 类 | 作用 |
|---|---|
| `RotaryShowMod` | `@Mod("radaraddon")`，注册弹药箱方块 `rotary_ammo_box` 与隐形展示方块 `rotary_showcase`（带 BE） |
| `AmmoBoxBlock` | 真多方块：6 个连接布尔（邻块也是弹药箱）+ `port`，直接读美术导出的 multipart 方块状态（`game_json/`） |
| `ShowcaseRenderer` | 在 CBC 炮座的俯仰轴（炮座 + 2.5）下画各模块 OBJ：转管绕炮轴转、槽内弹链平移、解卡拨杆、警示灯（全亮）、炮管冷/温/热三套贴图；射击时炮口焰与曳光从**下方击发炮管**出；地面弹链从弹药箱出弹口按炮当前姿态画曲线接进弹鼓进弹口 |
| `RotaryShowFx` | 特效（用户 11-17“视觉效果不太行”：嫌炮口焰/曳光简陋、炮管发热像油漆、没有烟和弹壳）：像素炮口焰 4 帧星形 + 侧向火舌 + 淡辉光；橙色曳光（每 0.12 s 一发，70 格/s，离镜头 2.5 格内不画，免得糊满屏幕）；炮口烟（每 0.09 s 一团，2.2 s 消散）；卡壳冷却时炮管冒烟；弹壳从机匣下方抛出，受重力、弹地一次、带自转。时间线确定，不用随机状态 |
| `AlphaConsumer` | 给发热叠加层调透明度（同光矛 `LanceAlphaConsumer`） |
| `RotaryShowTimeline` | 12 s 循环：瞄准 → 预转 → 射击（发热）→ 卡壳（停转、亮灯、拨杆）→ 冷却 |
| `RotaryShowDriver` | 服务端搭场景（CBC 炮座、旁边一组 2×2+1 弹药箱当供弹、另摆单块/1×3/2×2×2/3×2×2），客户端每帧按分镜头绕圆弧拍（镜头间硬切，不穿模），44 s 后退出 |

## 特效怎么画（接入时照这个做）
- **炮口焰和曳光用 `entityTranslucentEmissive`（自发光 + 半透明混合），不用 `eyes`（叠加）**：叠加混合在亮天空前会变成白条，看不出橙色；半透明混合颜色稳定。只有外圈淡辉光用 `eyes`。
- 曳光贴图尾部用透明度淡出，不是用颜色压暗。
- 发热：冷/温/热三套贴图按节叠加，越靠炮口越热（`h = heat × ((k+1)/(n+1))^1.6`），热层满亮度（`0xF000F0`）画，所以是“自己发光”的红，不是涂上去的红漆。
- 贴图由 `fx_textures.py.txt` 生成（`flash_0..3`、`tongue`、`glow`、`tracer`、`casing`），烟复用本模组 `whitetrailsmoke_1_*`。

## 跑
```
export RG=<TK-017 工作目录> REPO=<仓库>
bash tools/ai/rotary/realgame/build.sh.txt     # 编译 + 从美术目录装配 OBJ/贴图/JSON + FART
bash tools/ai/rotary/realgame/run.sh.txt       # Xvfb :97 + ffmpeg 录制，按日志里场景搭好的时刻裁剪并压中文字幕 → $RG/rotary_showcase.mp4
```

## 边界
- 软件 GL（llvmpipe），帧率低；没有光影，没有声音。
- 炮没有经过 CBC 组装：CBC 炮座本身照常渲染，炮身由展示渲染器按时间线摆姿态。真接入时，炮身走 CBC contraption，活动件由各模块自己的渲染器画（同一套 OBJ 与枢轴，见 `modular_layout.json`）。
- 弹链曲线没有做绕行（场景摆放避开了穿模姿态）。
