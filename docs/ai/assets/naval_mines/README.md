# 二战球形触发水雷与 Mk 62 Quickstrike 美术套件

本套件为 Minecraft 可编辑外观资产。沿用项目立方体、实体模型 UV 与像素比例，未实现触发、伤害、布雷、浮力、系缆物理或空投行为。没有改动现有武器注册和已部署游戏包。

## 文件与外形

- `ww2_contact_mine`：二战风格通用球形接触水雷，八根触角独立分组，带顶部吊环、赤道接缝、螺栓及底部系缆连接件。不冒充某个国家或型号的精确复刻。
- `ww2_mine_anchor`：独立沉底锚展示件，带底板、滑条、加强筋和连接环。
- `ww2_mine_moored`：雷体、直系缆和锚组成的展示状态，三者分组可编辑；系缆长度为展示选择，不代表实际布设深度。
- `mk62_quickstrike`：传统 Quickstrike 外形近似，采用航弹式雷体、橄榄绿涂装、黄色识别带、两处挂耳、四组收纳状态尾部面板与尾翼。未附 JDAM/滑翔翼套件，不是 Mk 65。

各目录包含内嵌贴图的 `.bbmodel`、512×512 PNG、OBJ/MTL、Java 实体模型候选、预览及 `validation.json`。总览 `overview.png`，侧/俯/尾视图 `orthographic.png`。这些预览由真实几何和 UV 离线渲染，不是游戏截图。参考照片未重新打包发布。

## 尺寸与坐标

默认 16 模型单位 = 1 格，建议 1 格 = 1 米、实体显示缩放 1.0。以下均为本次美术尺寸，尤其球形水雷没有唯一对应的真实型号：

- 球形雷壳名义直径约 1.00 米；包含触角/吊环的模型外包围为 X 1.0313 × Y 1.2250 × Z 1.0313 米。单雷原点位于雷壳中心。
- 锚外包围 X 0.875 × Y 0.4125 × Z 0.825 米，底面为 Y=0。
- 完整锚系展示高约 3.0125 米，底面为 Y=0。进入游戏后不得直接把该固定展示缆当作已实现的动态系缆。
- Mk 62 模型长约 2.20 米，主体直径取约 0.273 米；含尾部和挂耳的横向包围约 0.320 × 0.351 米。公开材料中的 Mk 62 可有不同尾部配置，因此本尺寸和尾部细节属于美术近似，不称唯一官方尺寸。

Blockbench/OBJ 采用 +Y 向上，Mk 62 鼻端 +Y、中心在原点。Java 坐标已反射 Y，鼻端 -Y；不得再次对整个模型做负 Y 缩放。触角的斜向旋转在 BB、OBJ、Java 和预览中保持一致。

## 接入约定

Java 文件位于文档资产目录，尚未进入运行源码。后续接入须独立注册模型层、贴图和物品显示；物品栏缩放与实体尺寸分开设置。沿用项目已修正的实体材质和坐标方案，检查双面、光影及真实世界比例。各触角、挂耳、尾部面板都有真实厚度，避免零厚度面。

尾部面板、触角、系缆及锚的分组是编辑便利，不等于已实现动画、机械机构、碰撞或物理。没有复制真实内部机构和引爆参数。资产不需要入库或重启游戏；ZIP 不能作为 mod jar 安装。

## 公开参考与取舍

- [美国海军水雷资料](https://www.navy.mil/Resources/Fact-Files/Display-FactFiles/Article/2167942/us-navy-mines/us-navy-mines/)：用于确认 Mk 62 属于由 500 磅通用航弹改成的 Quickstrike 空投水雷系列。仅用于外形类别识别，不取工作参数。
- [美国空军 Mk 62 公开照片报道](https://www.af.mil/News/Article-Display/Article/485450/airmen-sailors-build-navy-mines-for-b-1-deployment/)及 [DVIDS Mk 62 公开照片页](https://www.dvidshub.net/image/6314921/96th-amu-airmen-load-navy-mines-part-training-exercise)：照片检索中存在橙色/惰性训练外形，本套采用橄榄绿美术涂装，不把训练标记当作全部实弹标准。
- [丹麦海军博物馆球形水雷照片](https://commons.wikimedia.org/wiki/File:Old_sea_mine,_Royal_Danish_Naval_Museum.JPG)：通用球形、凸出触角及分段外壳的外观参考。博物馆对象不作为二战精确型号或尺寸证明。

检索返回了照片页面和图像描述；本轮直接获取两张高清原图分别受 403/超时限制，未声称完成逐像素照相复刻。轮廓、触角数量、锚形、涂装和尾组件保留本项目 MC 美术取舍。

## 复现和验证

`python -X utf8 tools/ai/build_naval_mines.py`，依赖 Pillow/NumPy，复用项目几何及 UV 导出工具。脚本不改已有模型资产。

已通过：正体积、完整层级、唯一 UUID、UV 范围及不透明覆盖、贴图嵌入、OBJ 顶点匹配，以及 Java 量化后的三轴旋转/坐标反射逐顶点一致性。已人工查看概览与四视图。Blockbench GUI 导入、Java 游戏编译、Minecraft 实机和光影验证均未执行；独立审查未执行。各项数量与包围尺寸见 `manifest.json`。

当前游戏接入工作见 [舰载武器接入卡](../../tasks/2026-10-16-naval-weapons-integration.md)，分支 `feat/naval-weapons-integration`。下文原“仅美术”状态属于初始资产阶段；本轮完整游戏包另行封存，不使用原美术分支候选覆盖整合包。
