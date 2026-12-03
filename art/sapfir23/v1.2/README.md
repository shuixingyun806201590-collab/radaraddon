# Sapfir-23／蓝宝石-23 · V1.2

用户已确认当前造型、V1.1 底架像素阴影，以及 V1.2 的尺寸。2026-12-03 明确要求资源推上 GitHub，再做下一个雷达。本目录为原创美术资产，尚未注册进游戏、未设置碰撞箱、没有探测或锁定机制。

## 已确认的尺寸与外观

- 长 **1.500000 格**、宽 **0.922658 格**、高 **0.940748 格**。16 模型单位对应一格，正面朝 −Z，Y 向上。
- 从已认可的 V1.1 统一缩放到 **58.1113801453%**，全部几何和轴心同倍率缩放；面拓扑、UV、法线方向与贴图字节保持不变。
- 91 个独立可编辑网格，1600 个三角形，256×256 图集。保留分面天线防护套、浅绿端面、银灰设备舱、青绿模块、线束和底架。
- 底面在 Y=0.464891 模型单位；实际接入游戏时可整体平移到所需安装基准，不应再改比例。
- 这组尺寸是外观包围盒，不是已实现的游戏碰撞箱。后续碰撞箱单独设计。

## 使用文件

- [Blockbench 可编辑工程](Sapfir-23.bbmodel)、[GLB](Sapfir-23.glb)、[原创像素贴图](sapfir23-atlas.png)。
- [旋转预览](蓝宝石23模型预览.html)、[原版草方块参照预览](蓝宝石23方块尺度参照.html)：下载后用浏览器打开，自包含，无网络依赖。
- [多视角图](Sapfir-23-views.png)、[缩小后方块参照](scale-reference.png)、[正面对比](scale-reference-front.png)。参照方块仍为 1×1×1 格，与雷达底面齐平，未加入 BBMODEL/GLB。
- [几何/UV/格式检查](validation.json)、[等比例与保留项检查](uniform-scale-validation.json)、[方块参照检查](scale-preview-validation.json)。
- `baseline-v1.1/` 只供保留项校验，不是当前交付尺寸。

## 生成与核验

需要 Python、Pillow、numpy；JavaScript 语法检查需 Node.js。在本目录执行：

```text
python build_model.py
python check_model.py
python render_model.py
python build_scale_preview.py --minecraft-jar /path/to/your/1.20.1-client.jar
python check_uniform_scale.py
```

也可用环境变量 `MINECRAFT_CLIENT_JAR` 提供自己的客户端路径。字体按 `SAPFIR_PREVIEW_FONT`、Windows 微软雅黑、Linux Noto CJK 的顺序查找，均缺失时使用 Pillow 默认字体；无中文字体时预览标签可能显示不完整。预制预览不受此限制。

`build_model.py` 先生成原生形状和 V1.1 局部像素阴影，再由 `resize_model.py` 修改真实顶点与轴心。不是只缩放预览画面。参考照片、客户端 jar、单独的 MC 原版贴图不在本目录分发；草方块只在尺寸参照渲染/自包含预览中出现，未混入模组贴图。

## 验证与边界

离线检查通过：有限坐标、退化面、封闭单部件、绕序、朝向、UV 范围、同向共面重叠（0）、BBMODEL 引用与内嵌贴图、GLB 缓冲区/贴图、HTML 语法、原版草方块实际 16 单位边长。等比例检查覆盖全部顶点/轴心，UV/纹理与 V1.1 逐项对比。

用户视觉和尺寸已确认。Blockbench 软件往返导入、浏览器自动交互、Minecraft 实机和独立审查未执行；不能把美术认可写成游戏集成通过。没有 Java/注册/协议变更，本次不构建或部署游戏 jar。原战车平台任务保持暂停。

## 外形来源与风格

外形参考为 VargaA 于 2009-09-26 拍摄的匈牙利 Szolnok 博物馆 Sapfir-23 展品：[前视](https://commons.wikimedia.org/wiki/File:Sapfir-23_Hu_Szolnok_1.jpg)、[后视](https://commons.wikimedia.org/wiki/File:Sapfir-23_Hu_Szolnok_3.jpg)。照片页面含 [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) 授权，照片本身未收入资产包。具体早期子型号未从照片确认，不声称复刻其内部工程结构。

几何与像素贴图为本会话原创；红色标记为原创图形。参照本项目 TK-ART-001/002 的明确棱面、块状明暗和局部迭代约定。后续雷达延续已经确认的美术语言，但具体造型和尺寸按新型号单独确认。
