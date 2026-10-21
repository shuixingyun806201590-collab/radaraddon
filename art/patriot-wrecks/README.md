# 爱国者发射架与配套雷达：摧毁后模型

基于用户仓库现有 Blockbench 原稿制作的三件静态残骸，保留原来的比例、坐标原点和主要轮廓。三件分别是 **PAC-2 四联装、PAC-3 MSE 十二联装、AN/MPQ-65 外观的爱国者雷达**。

本次交付为模型资产；没有修改生命值、掉落、雷达功能、发射逻辑或游戏内正常/摧毁状态切换。未构建、安装或运行 Minecraft jar。

![完整模型与残骸对照](previews/comparison.jpg)

## 造型

| 装备 | 保留 | 残骸变化 |
| --- | --- | --- |
| PAC-2 | 原拖车、四筒布局、底盘与支腿 | 筒壁大面积撕裂，筒组错位、缩短和折弯，起竖支架塌落，轮胎损坏及散落筒壁 |
| PAC-3 MSE | 原拖车、十二筒密集排列及适配架 | 多筒参差断裂、面板剥离、筒组倾斜，断裂支撑与碎片 |
| 配套雷达 | 高设备舱、双轴拖车、前平台和部分主阵面轮廓 | 阵面歪斜及透空破洞，缺失上部面板，设备舱开裂、顶板翘起，露出框架与烧毁设备的美术示意 |

破损是游戏美术设计，不是现实装备弱点或损伤机理复原。雷达舱内新增框架与设备托盘仅为虚构外观。

## 文件与使用

每件提供 `*_destroyed.bbmodel`、`*_destroyed.blend`、`*_destroyed.glb`、`*_destroyed.obj/.mtl`。`*_intact.glb` 是从原稿导出的完整状态，用于同尺度对照，不覆盖原模型。原始输入在下载包 `source/`，来源与 Git blob 哈希见 `source_manifest.json`。

- **Blockbench**：打开 `.bbmodel`，Free Mesh 格式，贴图内嵌，按筒位、舱体、破损阵面和碎片分组。不能当作 vanilla Minecraft 方块 JSON 直接加载。
- **Blender**：打开 `.blend`。模型部件按组整合，附演示灯光和相机，贴图已打包。
- **GLB / OBJ**：静态网格，GLB 嵌入贴图；OBJ 要与 `.mtl` 和贴图一起使用。
- **离线预览**：运行 `python serve.py`，打开 http://localhost:8785/preview.html 。可以切换三件装备，查看原模型、残骸或并排对照，旋转、缩放、查看线框。

完整 ZIP 附带 Three.js r170。只下载 GitHub 资产目录且缺少 `viewer/` 时，启动器会下载依赖；许可见 `THIRD_PARTY_LICENSE.txt`。

GLB/Blender 在保留的原材质上追加了暗化乘色；Blockbench 保留原贴图本色并使用同一张新增烧蚀图集表现破损区域。不同软件的灯光与材质结果会有差别，几何与 UV 一致。

## 与原模型配合

`asset_contract.json` 提供完整状态和残骸的对应关系。保留原始 BB 坐标原点；BB 的 16 单位对应模型空间 1 单位。Blender 使用 `(BB.x, -BB.z, BB.y) / 16`，GLB 为 +Y 向上。未对残骸按包围盒重新居中，便于后续在同一实体或方块锚点替换。

碎片包含在残骸网格内，并没有生成独立物理实体；没有透明烟片、无限粒子、持续燃烧、碰撞箱或掉落配置。后续接入须由现有游戏代码决定状态和碰撞，不应把残骸误注册为可发射/可扫描装备。

## 重建与验证

1. 运行 `python prepare_sources.py`，核对原始文件哈希。完整 ZIP 已带输入；在仓库中则从 `docs/ai/assets/sam-source/` 和 `docs/ai/assets/fixed_array/patriot_radar/` 复制指定原稿到工作目录。
2. 运行 `python make_texture.py`（Pillow），生成原创烧蚀像素图集。
3. 运行 `blender -b -t 6 -P build.py`（本次 Blender 4.3.2）。
4. 启动预览后运行 `python check_browser.py`（Playwright / Chromium）；`python check_blockbench.py` 还需访问 Blockbench Web。

验证记录：`validation.json` 检查有限顶点、UV、有效面、正缩放、移除完整弹体以及地面边界；`browser_validation.json` 是六个 GLB 的实际加载与三种查看模式；`blockbench_validation.json` 是三件残骸工程的实际导入结果。源文件哈希用于防止误改原稿。自查不等于独立审查或游戏实测。

源基线：`build/latest-package-20261020 @ a7415bd3f957b26e330e34e875d99f036bd0231d`。
资产分支：`art/patriot-wrecks-20261021`。原作者的分组、尺寸及贴图沿用仓库原稿；破损几何、新增碎片和烧蚀图集为本次派生制作。
