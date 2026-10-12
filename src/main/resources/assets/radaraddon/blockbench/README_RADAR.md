# 雷达模型 — Blockbench

## 馈源 `radar_feed`（喇叭，给机械锅）

游戏加载的是 **Minecraft Java 方块 JSON**（不是 GeckoLib）：

| 用途 | 路径 |
|------|------|
| **Blockbench 工程** | 仓库根 `D:\5\radar_feed.bbmodel`（也可拷到本目录 `radar_feed.bbmodel`） |
| 游戏加载 | `assets/radaraddon/models/block/radar_feed.json` |
| 方块朝向 | `assets/radaraddon/blockstates/radar_feed.json` |
| 物品 | `assets/radaraddon/models/item/radar_feed.json` |

打开：Blockbench → File → Open → 选 `radar_feed.bbmodel`（Java Block/Item）。  
喇叭口在模型 **北面 / -Z**（可伸出方块外），对应方块 `facing`。

改完把 `.bbmodel` 放到 `D:\5\radar_feed.bbmodel` 说一声即可；或自己 File → Export → Block/Item Model 覆盖 `models/block/radar_feed.json` 再打 jar。

## 有源相控阵 `aesa_array`（机载）

游戏加载 **GeckoLib**（与车钟同一套）：

| 资源 | 路径 |
|------|------|
| 模型 | `geo/aesa_array.geo.json` |
| 动画 | `animations/aesa_array.animation.json` |
| 贴图 | `textures/block/aesa_array.png` |
| 工程 | 用 Blockbench + GeckoLib 插件 Import Bedrock/`geo.json` |

**必须保留骨骼名**（代码转角）：

- `root` / `base` — 底座/整流罩（可改形状）
- **`array1`** — 阵面组。搜索时方位来回 + 俯仰分条扫空域（约 ±20°/±14°）；STT 盯目标。不要改这个名字。

导出：File → Export → GeckoLib Model → 覆盖 `geo/aesa_array.geo.json`。
