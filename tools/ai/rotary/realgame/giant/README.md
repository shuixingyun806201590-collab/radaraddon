# ROT-2a 巨型转管机炮：容器真游戏录像（TK-017）

**只是美术展示，不是武器实现。** 把 `art/cbc_rotary_cannon_20261117/build_giant_kit.py` 的示例 B 放进真 Forge 1.20.1 客户端，用游戏自己的渲染（光照、AO、block atlas）看效果：
- 像玩家一样一块块放下去；
- 成型；
- 预转、射击、停转。

录像为 `docs/ai/assets/cbc_rotary_cannon_20261117/giant/realgame_showcase.mp4`。

## 测试模组里有什么（`stubs/*.java.txt`，不进 src）
| 类 | 作用 |
|---|---|
| `GiantShowMod` | `@Mod("radaraddon")`，注册方块：<br>• `giant_casing`：机匣外壳，带 `port` 时是动力输入；<br>• `giant_part`：主轴 / 管箍 / CBCMS 炮管替身 / 供弹器 / 耳轴座，按 `kind` 区分；<br>• `rotary_ammo_box`：弹药库，即普通版弹药箱；<br>• `giant_showcase`：隐形展示方块，带 BE |
| `CasingBlock` | 真多方块拼接：6 个连接布尔 + `port`；`assets.py.txt` 按“每个面 × 外露边”生成 112 个 multipart 部件，和 `casing_scene` 的规则一致 |
| `PartBlock` / `GiantKind` | 未成型时的单块外观，用 kit OBJ |
| `GiantShowDriver` | 服务端按时间表摆方块：<br>• 1–5.7 s：36 块机匣外壳，后层四角带轴口；<br>• 6–11 s：5 节主轴 + 8 管；<br>• 之后：耳轴座、供弹器；<br>• 12.2–14.2 s：23 块弹药库。<br>14.6 s 成型：拆掉外壳和零件方块，在原点放展示方块（弹药库留着，是真方块）。客户端按分镜头摆相机 |
| `GiantRenderer` | 成型后的炮，按示例 B 的美术 OBJ 画：<br>• 固定件；<br>• 转子按时间线转角；<br>• 8 列闭锁机按 `0.5·cos(角 − 供弹角)` 前后走；<br>• 标准炮弹只在“供弹位 → 击发位”那半圈出现；<br>• 4 个小齿轮反向 4 倍转 |
| `GiantShowTimeline` | 14.6 成型，15.4–17.4 预转，17.6–29 射击（360°/s，8 发/s），29–31 停转，共 38 s |
| `GiantShowFx` | 底部炮管炮口：星形火焰 + 火舌 + 辉光、每发一条曳光（90 格/s）、炮口烟。沿用 ROT-1 的特效贴图，尺寸放大。**没有弹壳**（标准炮弹不退壳） |

## 跑
```
export RG=<TK-017 工作目录> REPO=<仓库> CBCMS_JAR=... CBC_JAR=... CREATE_JAR=...
bash tools/ai/rotary/realgame/giant/build.sh.txt   # 编译 + assets.py.txt 从美术生成器导出 OBJ/贴图/multipart + FART
bash tools/ai/rotary/realgame/giant/run.sh.txt     # Xvfb :97 + ffmpeg 录制，按日志裁剪并压中文字幕 → $RG/giant_showcase.mp4
```
测试 jar 里带 CBCMS 炮管和标准炮弹的贴图（从 `CBCMS_JAR` 读），只在容器里用，不进仓库、不发布。

## 边界
- 软件 GL（llvmpipe），帧率低；没有光影，没有声音。
- 没有接入 CBCMS（容器里没有 1.20.1 版的 CBCMS）：炮管是用 CBCMS 模型和贴图做的替身方块，炮弹是渲染出来的。
- 没有炮座，炮身不转向；成型是直接换成渲染，没有组装动画。
- 时间线是确定的，和实际射速、装填逻辑无关。
