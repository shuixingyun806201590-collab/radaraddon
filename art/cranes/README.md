# 塔吊 / 龙门吊美术套件 · 第一版

对应 `docs/ai/tasks/2026-10-21-crane-art-gpt.md`。原创 Minecraft Java 方块模型，黄漆、灰色机构、黑黄警示条和白框不透明蓝玻璃；没有下载或挪用第三方网格。

## 交付

- `blockbench/`：15 个独立 `.bbmodel`，格式 **Java Block**，可继续编辑。
- `assets/radaraddon/models/block/`：15 个 Java JSON。
- `assets/radaraddon/textures/block/`：每个部件的主体 PNG、共享材质，以及可平铺 `crane_cable.png`。均为 16×16、全不透明。
- `mount_contract.json`：原点、原始朝向、挂接面、挂接点和拼装方向。
- `preview/tower-hero.png` / `gantry-hero.png`：约 20 格塔身与 24 格吊臂、约 16 格跨度与 12 格高度的两种整机组合。
- 三种功能部件分别有 `*-hero.png`、`*-back.png`、`*-bottom.png`，可在网页里继续旋转。

功能件：`crane_trolley_drive`、`crane_hoist`、`crane_hook`。

结构件：`crane_lattice`、`crane_lattice_tip`、`crane_counterweight`、`crane_cab`、`crane_girder`、`crane_leg`、`crane_rail`。

集装箱：`cargo_container_side`、`cargo_container_door`、`cargo_container_corner`、`cargo_container_roof`、`cargo_container_floor`。均为单格面板，可旋转拼接不同尺寸的外壳；门板是装饰件，没有开门逻辑。

## 朝向与接入边界

模型使用 16px = 1 格，方块旋转中心 `(8,8,8)`。驱动顶部白箭头朝北（−Z），驱动和卷扬原始挂接面朝下，视觉出绳口在 `(8,0,8)`。吊钩上方接点 `(8,16,8)`，钩子朝下，底部略超出本格但在任务卡允许范围内。

当前功能代码从方块中心画钢索，视觉口在下边界：钢索可从壳体内部接到出绳口，**不能为对齐美术改变行走方向或原有结构位移语义**。方块状态、注册和真实钢索渲染仍由接入方处理，本目录没有改动 `src/main`。

格构件默认 Y 轴；主梁和轨道默认 X 轴；支腿 Y 轴；臂端默认向南（+Z）收尖。集装箱侧/门/角面板贴近格子的南侧边界，装饰面朝北。具体旋转由 `mount_contract.json` 定义，接入方核对后写方块状态。

整机图仅是套件布局示例，未代替实际 `ordinance_tel` 回转机构或实现运动。钢索位置用于效果图；不能据此认定服务器多级平移、碰撞、抓货已验收。

## 预览与重建

`python prepare_preview.py` 后访问 <http://127.0.0.1:8783/preview/>。从左侧切换塔吊、龙门吊和各个部件。

`python build.py` 重新生成资源，依赖 NumPy / Pillow。预览直接读取导出的同一 Java JSON；Three.js 只负责显示，不提供替代几何。首次启动自动获取固定版本 Three.js 0.169.0。

## 实际检查

`validation.json`：15 个模型、176 个正体积元素，六面 UV、纹理引用、不透明度、16px 尺寸、合法 Java 旋转和 −16..32 坐标范围检查。

`preview/blockbench-check.json`：15 个工程实际导入 Blockbench Java Block，并再次导出 JSON；元素数量、位置与 UV 对照无差异。`preview/browser-check.json`：整机与三个部件视图加载记录。

以上为美术自检。独立审查、实际游戏朝向/拼装检查仍待 Claude 接入时进行。本次不构建 jar、不部署整合包。
