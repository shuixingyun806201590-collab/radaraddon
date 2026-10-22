# 一格一块的拼接托板

三种原创样式：原木托板、金属包边木托板、钢格栅托板。沿用棕木板和中性灰机械件，每块占地 1×1 格，高 6/16 格。底部保留叉车插口和支撑脚。

相邻块在同一高度时连成平台；内部接缝不重复绘制包边，只有暴露的外沿保留包边。支持直条、L/T 形、矩形、带孔平台。拆除中间一块后，缺口四周恢复外沿。

[打开交互预览](http://127.0.0.1:8783/pallets/preview/?rev=pallet-tiles-1)。左侧可切换样式、选预设形状，或点击 5×5 格子逐块添加、移除。

## 资源

- `assets/radaraddon/models/block/`：3 种样式，每种 16 个邻接状态，共 48 个 Java 方块模型。
- `blockbench/`：对应可编辑 BBmodel，Java Block 格式。
- `assets/radaraddon/textures/block/`：16×16 不透明像素贴图。
- `assets/radaraddon/blockstates/`：三份邻接状态资源。
- `connection_contract.json`：连接方向、尺寸与接入约定。
- `preview/`：可逐格编辑的预览、各样式截图和验证记录。

从仓库根运行 `python art/cranes/build_pallets.py` 重建资产，`python art/cranes/prepare_pallet_preview.py` 重建页面；`python art/cranes/prepare_preview.py` 启动服务。

## 游戏接入范围

这些是美术和状态资源，**尚未注册游戏方块或实现邻居更新**。后续需为三个方块注册 north/east/south/west 四个布尔状态；按 N/E/S/W=1/2/4/8 选择资源，放置/拆除时更新自己与四邻格。只有同高度、兼容托板才连接；不连接对角和不同高度。三个样式可以互接，建议用统一方块标签判断兼容性。

约定碰撞箱为 [0,0,0]–[16,6,16] 像素；钢格栅孔洞是外观，不要求细分碰撞。没有传送带或移动行为，也没有借用铁轨的转弯/爬坡状态。

已检查 48 个状态的边沿显示、尺寸、UV、纹理；浏览器检查包括补中心块、删中心块和空布局。Blockbench 实际导入覆盖三种样式的单块和全连接状态。未构建 jar、未部署或游戏实测。
