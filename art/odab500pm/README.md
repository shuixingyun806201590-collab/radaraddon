# ODAB-500PM / Fuel-Air Bomb 视觉资源包

按用户指定的《World in Conflict》演出节奏制作：**空中投放 → 降落伞展开缓降 → 大范围白灰气雾 → 短暂停留 → 橙白闪光与快速膨胀火球 → 暗红冷却、扬尘、黑灰烟柱与残烟**。

弹体按同型 ODAB-500PM 展品照片制作外观；弹体与降落伞分离。**用户后续明确要求复用 Mod 资源的是爆炸部分**，因此模型保留独立外观贴图，爆炸则实际加载仓库原有的火球、烟雾、气雾、扬尘贴图，冲击波采用项目当前 V4 透明折射实现。没有提取《冲突世界》的模型或纹理。

![阶段预览](previews/overview.jpg)

[观看完整演出视频（22 秒）](previews/full-sequence.mp4)

## 打开预览

运行 `python serve.py`，浏览器打开 **http://localhost:8791/preview.html**。Three.js 模块、原 Mod 贴图、着色器与模型全部随包提供。

- 选择完整演出，或单独预览弹体、伞降、气雾、火球、冲击波、烟柱、扬尘。
- 拖动时间轴可前进、倒退和重播；随机细节使用固定种子，姿态不依赖前一帧。
- 阶段面板可改开始时间、时长、气雾停留、尺寸、密度和强度。调整气雾停留会同步移动后续引燃时间。
- Bloom、热扭曲、镜头震动独立可调；图层可独立开关；支持 JSON 导出/载入。
- 默认 56 步体积采样；流畅档 32 步，精细档 72 步。实际帧率取决于显卡和分辨率。
- 预览场景的建筑、人物和方块仅作比例及光照参照，不属于弹体资产。

## 模型和动画

| 前缀 | 内容 | 格式 |
| --- | --- | --- |
| `odab500pm` | 独立弹体，22 网格 / 2616 三角形 | BBModel、GLB、OBJ/MTL |
| `parachute_open` | 独立展开伞，含 24 条绳 | BBModel、GLB、OBJ/MTL |
| `parachute_packed` | 独立收拢伞 | BBModel、GLB、OBJ/MTL |
| `odab500pm_rig` | 弹体与伞具组合，71 网格 / 4056 三角形 | BBModel、GLB、OBJ/MTL、Blend |
| `parachute_deploy.glb` | `parachute_deploy` 动画：展开与轻微摇摆 | GLB / Blend 工程内动画 |
| `airdrop.glb` | `airdrop` 动画：完整投放与伞降，展开和减速一致 | GLB、`airdrop.blend` |

Blender 原生 +Z 向上、鼻部 -Z；GLB / BBModel 为 +Y 向上、鼻部 -Y。BBModel 使用每模型单位 16 BB 单位。独立伞具原点就是下端连接结；组合中 `PARACHUTE_ATTACHMENT` 位于弹体局部 `(0,1.16,0)`（GLB）。`NOSE_MARKER` 和 `DROP_RIG` 一并保留。

伞面、缝带和绳均含 `deploy` 形态键。原点固定，绳端与伞面使用相同展开变换；晃动作用于共同根。BBModel 是静态 Free Mesh 工程，动画以 GLB / Blender / `motion_curves.json` 交付。**BBModel 不是可直接放进 Minecraft 的方块 JSON；体积特效也不是 GLB 动画。**

## 爆炸资源复用

原文件位于 `mod_resources/`，逐字节保持仓库版本。来源、Git blob 哈希和具体用途记录在 `source_manifest.json`。新版冲击波与 `feat/conventional-shockwave@299cfd14` 核对一致。

| 原资源 | 复用方式 |
| --- | --- |
| `explosionlarge_atlas.png` | 原 123 帧火球横向图集；动态火焰贴片、体积火云颜色与细节 |
| `new_smoke1.png` | 原 67 帧烟雾；上升残烟粒子与体积细节 |
| `gassmoke1.png` | 原 35 帧气雾；取透明轮廓并在着色器中显示为白灰色，不使用原绿色 |
| `dust.png` | 原 12 帧扬尘；向外扩散的地面粒子 |
| `ConventionalShockwaveMesh` + `shockwave_refraction` | 新版 V4 压力壳与真实背景折射；已移除旧环贴图 |

新增的是阶段控制、空间运动、三维体积噪声、颜色/透明度控制和后处理组合。体积渲染使用真实 3D 采样及场景深度截断；热扭曲采样独立完成的场景颜色目标；Bloom 使用明亮像素提取和两次模糊；火球点光源影响场景表面。烟火均为美术演出，没有伤害、真实爆炸参数或游戏世界破坏。

`textures/` 是从本效果烘焙的可移植 RGBA 序列，包含气雾、火球、烟柱与扬尘。扬尘直接重排原图并施加渐隐，体积序列使用同一实时着色器及上述原贴图。提供网格图集、纵向序列和 `.mcmeta`；详细帧数、排列和透明度见 `flipbooks.json`。这些序列是固定视角的降级资源，不能替代三维体积渲染的视角变化。新版冲击波依赖背景折射，独立源码为 `fx/shockwave_v4.js`，原生产着色器与网格源码在 `mod_resources/new_shockwave/`；不使用旧贴图环，也不以普通 RGBA 序列冒充折射。

## 后续接入 Minecraft

见 [接入说明](minecraft/INTEGRATION.md) 和 `minecraft/particle_bindings.json`。本轮仅交付美术、演出和客户端渲染移植资源，**未新增 Java 注册、网络包、伤害或破坏入口；未构建 jar，未部署或进入 Minecraft 实测**。无需重启或入库操作。

## 重建与验证

1. `python make_texture.py`
2. `blender -b -t 6 -P build_models.py`
3. 启动 `python serve.py`，运行 `python check_browser.py`（同时输出 `motion_curves.json`）。
4. `blender -b -t 6 -P build_airdrop.py`
5. `python bake_flipbooks.py`、`python check_blockbench.py`、`python check_airdrop_shock.py`、`python record_demo.py`。

Python 工具需要 Pillow 与 Playwright；本次使用 Blender 4.3 和 Chromium。验证记录在 `model_validation.json`、`browser_validation.json`、`blockbench_validation.json`、`airdrop_validation.json`、`video_validation.json` 与 `package_validation.json`。仅记录实际执行的检查，不把网页或导入检查当作游戏验收。

## 外观和演出参考

- [Vitaly V. Kuzmin：MAKS-2009 ODAB-500PM 展品照片](https://commons.wikimedia.org/wiki/File:%D0%9E%D0%94%D0%90%D0%91-500%D0%9F%D0%9C_-_%D0%9C%D0%90%D0%9A%D0%A1-2009_01.jpg)：弹体外观参考。照片未作为纹理输入，不随包分发。
- [World in Conflict 游戏手册](https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/21760/manuals/manual_english.pdf)：游戏支援类型背景。
- [公开 Fuel-Air Bomb 视频索引](https://www.youtube.com/watch?v=9k670n5YfJ4)及[公开宣传片片段](https://makeagif.com/gif/game-world-in-conflict-soviet-assault-fuel-air-bomb-tfy5K2)：演出方向参考；具体流程以用户描述为准，未声称逐帧复制。

伞具织物分片和局部连接为外观动画所需的美术拟合，未宣称实物测绘。所有时序、缩放、下坠与烟火运动均为可调美术值。

仓库基线：`build/latest-package-20261020@a7415bd3f957b26e330e34e875d99f036bd0231d`；交付分支：`art/odab500pm-fx-20261023`。Three.js 许可见 `THIRD_PARTY_LICENSE.txt`；既有 Mod 资源保留项目原有权利归属。
