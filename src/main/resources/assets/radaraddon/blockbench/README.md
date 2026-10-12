# 车钟 / 舵机 — Blockbench & GeckoLib

游戏实际加载的是 GeckoLib 资源（与旋翼同一套）：

| 资源 | 车钟 | 舵机 |
|------|------|------|
| 模型 | `assets/radaraddon/geo/engine_telegraph.geo.json` | `geo/steering_gear.geo.json` |
| 动画 | `animations/engine_telegraph.animation.json` | `animations/steering_gear.animation.json` |
| 贴图 | `textures/block/engine_telegraph.png` | `textures/block/steering_gear.png` |
| 可编辑工程 | `blockbench/engine_telegraph.bbmodel` | `blockbench/steering_gear.bbmodel` |

## 怎么改外观

1. 装 Blockbench + **GeckoLib** 插件。
2. 打开对应 `.bbmodel`（或 File → Import → Bedrock Model 导入 `.geo.json`）。
3. 改形状 / 贴图均可，但**必须保留这些骨骼名**（代码靠名字转角）：

### 车钟 `engine_telegraph`
- `root` / `base` / `dial` — 底座与表盘（可随便改）
- **`handle`** — 车钟手柄，档位驱动绕 **Z** 旋转（全速前进 +60° … 停车 0° … 全速后退 −60°）
- **`pointer`** — 指针，与手柄同角

### 舵机 `steering_gear`
- `root` / `base` — 底座立柱
- **`wheel`** — 舵轮，舵角驱动绕 **Z** 旋转（满舵约 ±105°）

4. 导出 / 覆盖：
   - File → Export → GeckoLib Model → 覆盖 `geo/*.geo.json`
   - 动画可另存 `animations/*.animation.json`（`idle` / `click` 两个名字会用到）
   - 贴图放到 `textures/block/`

## 动画说明

- **档位/舵角**：客户端每 tick 平滑插值 → 渲染器写骨骼旋转（真正的“有动画”）。
- **`idle`**：占位循环，可加微动。
- **`click`**：换档瞬间短脉冲（表盘弹一下 / 底座顿一下）。

改完后重新 `gradlew reobfJar` 部署即可。
