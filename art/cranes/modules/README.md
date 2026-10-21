# 起重模块 · 用户缩减版

2026-10-21 用户明确只需要单个方块，当前交付范围以此目录为准：

- `crane_track_1`：占一个逻辑方块的薄型轨道，两根平行工字钢配两根木枕梁，实物仅 6/16 格高（木梁 2px、工字钢 4px）。沿 Z 连续铺设，可倒装。
- `crane_bogie`：龙门吊走行轮组，六轮三轴，上窄下宽的梯形承载座和收坡底架。支柱、轴承移至车轮内侧，保留 0.3px 侧向间隙；轮面不再被支柱贯穿。轮组与轨道共用下层空间，**装配后总尺寸宽 1 / 高 2 / 长 3 格**。中心方块是上层中间格；上层碰撞范围宽 1 / 高 1 / 长 3 格。
- `crane_motor`：独立电机，底座、减速箱、散热筋、接线盒、风罩和输出轴，主体在一个方块内。

用户已纠正之前的三格轨道和吊挂小车解释；旧 `crane_track_3` / `crane_slider` 从当前交付目录移除，可从 Git 历史找回。整机与 15 件套也是旧草稿。三个新文件名是美术资产名，**不是要求改动已有注册 ID**。

## 文件与预览

- `blockbench/`：轨道与电机是 Java Block；走行轮组改为 **Free 格式**，两个梯形体为真实平面网格，每体 6 个四边形面，没有阶梯层。
- `assets/radaraddon/models/block/`：轨道、电机仍为 Java JSON；轮组为 **Forge OBJ 加载 JSON + crane_bogie.obj + crane_bogie.mtl**，三件文件必须一同接入。不能再把轮组工程导出为仅方块元素的 Java 模型，否则会丢失斜面。
- `assets/radaraddon/textures/block/`：16px 原绘不透明贴图，按用户最新要求使用棕色外壳、中性灰金属和棕灰标识条。
- `mount_contract.json`：尺寸、接口和正倒安装旋转。
- [单件预览](http://127.0.0.1:8783/modules/preview/?rev=flat-slope-6)：三个部件、多角度和翻转方向。轮组可勾选“显示中心块与碰撞范围”和“查看轮组与轨道配合”。

从仓库根执行 `python art/cranes/build_modules.py` 重建资产，`python art/cranes/prepare_modules_preview.py` 重建页面；`python art/cranes/prepare_preview.py` 启动预览服务。

## 接入约定

坐标以锚点方块的角为 [0,0,0]、中心为 [8,8,8] 像素。轮组单件范围 [0,-10,-16] 至 [16,16,32]，装上轨道后的总范围 [0,-16,-16] 至 [16,16,32]。中心块范围 [0,0,0] 至 [16,16,16]，上层碰撞箱 [0,0,-16] 至 [16,16,32]。

每段轨道占一格；配合视图中三段轨道相对轮组锚点分别放在 [0,-1,-1]、[0,-1,0]、[0,-1,1] 格。轨道底部 Y=-16，钢轨顶部与轮底均为 Y=-10。车轮半径 4px，圆形像素截面按比例缩小。沿 Z 运行；倒装时将整个配合关系绕锚点旋转。电机输出轴朝北，接口中心为 [8,7,0] 像素。

本轮只做模型，不新增方块注册、碰撞、三格占地检测或驱动逻辑。安装状态、游戏碰撞及小车运动由接入方实现。没有编译或部署 jar，没有游戏实测。

验证：正体积、六面 UV、贴图格式、Blockbench 实际导入/Java 重导和浏览器渲染。`preview/assembly-check.json` 检查约定安装位置上的部件几何间隙，不代表游戏碰撞实现。

轮组本轮采用平面网格，不再执行 Java 元素重导检查；检查 Free 导入的网格顶点、面和 UV，并校验 OBJ 平面度与资源对应。`smooth_bogie.py` 使用同一套顶点生成预览、OBJ 和 Free 工程，避免只在预览里补斜面。加载字段依据 [Forge 1.20.x ObjLoader](https://github.com/MinecraftForge/MinecraftForge/blob/1.20.x/src/main/java/net/minecraftforge/client/model/obj/ObjLoader.java)；该资源尚未在游戏内验证。

`preview/wheel-clearance-check.json` 单独检查支柱、轴承、弹簧和底架与车轮轮面/轮毂的体积相交；车轴进入轮毂属于正常机械连接，不列为穿模。轮子是静态像素轮廓，未实现游戏滚动动画。
