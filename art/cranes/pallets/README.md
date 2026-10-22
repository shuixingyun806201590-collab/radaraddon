# 原版木托盘的一格拼接版

直接使用已确认的 `art/supply_pallet/build.py` 纯托盘构造段与 `models/empty_pallet/palette.png`，没有重画另一种托盘。保留七条木面板、九个支脚、三道底梁、三条横梁、28 个钉头和叉车插口。原资产不修改。

占地改为 1×1 格，保持扁平外形，高约 0.186 格；碰撞约定为 [0,0,0]–[16,3,16] 像素。相邻块端面贴合，横向连接时最外侧面板延伸到边界，不额外添加金属包边。木纹直接复用原 256×256 图集。

[打开交互预览](http://127.0.0.1:8783/pallets/preview/?style=pallet_original&layout=platform&rev=original-pallet-2)。可选单块、长条、2×3、L/T 形、回形；点击格子逐块添加或移除。

## 交付与复现

- 16 个 N/E/S/W 邻接状态的 Java Block 模型及可编辑 BBmodel。
- 一张原版图集、一份 blockstates 与 connection_contract.json。
- 从仓库根运行 `python art/cranes/build_pallets.py`、`python art/cranes/prepare_pallet_preview.py` 重建。
- `python art/cranes/prepare_preview.py --port 8783` 启动展示。
- 已撤下用户否定的三种新设计，历史版本保留在 Git。

## 验证与接入

16 个状态的原始构件数量、尺寸与 UV 检查通过；实际 Blockbench 导入 00/15 并重导 Java 模型一致；浏览器单块、平台、L 形、回形截图已检查，补中心、删中心和空布局通过。

目前是美术和状态资产，尚未接入游戏。需注册方块与 north/east/south/west 状态，在同高度兼容托盘放置、移除和加载时更新自身及四邻格；不连接对角或跨高度。N/E/S/W 位为 1/2/4/8。未打包、部署或游戏实测。
