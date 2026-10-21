# 起重模块 · 用户缩减版

2026-10-21 用户明确只需要单个方块，当前交付范围以此目录为准：

- `crane_track_3`：宽 1 / 高 1 / 长 3 格，沿 Z 延伸，模型坐标 X/Y=0..16、Z=-16..32。可绕方块中心 X=180° 翻转安装。
- `crane_slider`：滑索暂解释为沿轨道滑动的吊挂小车，四个滚轮、抱架和负载挂接销。逻辑锚点为一个方块，上部滚轮进入相邻轨道空间。
- `crane_motor`：独立电机，底座、减速箱、散热筋、接线盒、风罩和输出轴，主体在一个方块内。

原来的整机与 15 件套只是旧草稿，不属于这次需要接入的范围。三个新文件名是美术资产名，**不是要求改动已有注册 ID**。

## 文件与预览

- `blockbench/`：Java Block 格式 BBmodel。
- `assets/radaraddon/models/block/`：Java JSON。
- `assets/radaraddon/textures/block/`：16px 原绘不透明贴图，按用户最新要求使用棕色外壳、中性灰金属和棕灰标识条。
- `mount_contract.json`：尺寸、接口和正倒安装旋转。
- [单件预览](http://127.0.0.1:8783/modules/preview/)：只展示三个部件，可翻转与查看多角度。

从仓库根执行 `python art/cranes/build_modules.py` 重建资产，`python art/cranes/prepare_modules_preview.py` 重建页面；`python art/cranes/prepare_preview.py` 启动预览服务。

## 接入约定

轨道逻辑锚点位于三格长度的中间格。小车锚点比轨道锚点低一格，四轮踩在工字轨的下翼缘上。沿 Z 移动；整体翻转时需要同时变换轨道、小车及挂接点，不能只翻转轨道而保留小车原位置。电机输出轴朝北，接口中心为 [8,7,0] 像素。

本轮只做模型，不新增方块注册、碰撞、三格占地检测或驱动逻辑。安装状态、游戏碰撞及小车运动由接入方实现。没有编译或部署 jar，没有游戏实测。

验证：正体积、六面 UV、贴图格式、Blockbench 实际导入/Java 重导和浏览器渲染。`preview/assembly-check.json` 检查约定安装位置上的部件几何间隙，不代表游戏碰撞实现。
