# 物资托盘 · 第一版

原创像素风野战补给托盘：木质底托与叉车插孔、四只板条货箱、金属包角、提手、货物标签、两道收紧绑带和半覆盖篷布。占地约 2.4 × 2 格，高约 1.9 格。

- `models/supply_pallet/model.bbmodel`：可编辑 Blockbench Free 网格工程，内嵌像素贴图。
- `models/supply_pallet/model.glb`：独立模型；另提供 glTF/bin 和 palette.png。
- `models/empty_pallet/model.glb` / `model.bbmodel`：独立纯托盘，600 三角面、3 网格；底托完整保留，无货箱、绑带或篷布。预览使用 `?variant=empty`。
- `build.py`：原创几何与像素色板生成器，依赖 NumPy/Pillow，复用相邻 wrecks/exporter.py。
- `preview/index.html`：旋转预览，可切换视角、隐藏篷布或货物，检查空托盘。

运行 `python prepare_preview.py`，访问 <http://127.0.0.1:8782/preview/>。首次启动会获取 Three.js 0.169.0。

3,298 三角面、7 个分组。已在本地浏览器加载模型并检查整体、背面和底托；未接入游戏、未打包部署；随吊机美术交付分支保存。本稿没有动画。
