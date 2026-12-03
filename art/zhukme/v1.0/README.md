# 先进机械扫描雷达 Zhuk-ME「甲虫」· V1.0

2026-12-03，用户指定平板缝隙阵版本。原创 Minecraft × Create 风格美术模型，用户已确认外观与尺寸，并明确要求推送 GitHub、合入整合线。

## 本版外观

- 金黄色切角平板阵面，以原创像素短缝表达缝隙阵；正面两排浅色小部件及分段浅色横杆。
- 银灰外环、机械支架、紧凑后部设备盒和短安装脚；保留局部四阶像素接触阴影。
- 长 1.500 格，宽约 0.930 格，高约 0.952 格。16 模型单位 = 1 格，前向 -Z，上向 +Y。尺寸为美术包围盒，不是游戏碰撞箱。
- 113 个可编辑部件、2088 个三角形，256×256 原创像素图集；阵面局部使用 64×64 像素区域以保留短缝辨识度。
- 外部比例和细节按游戏美术简化，不复刻真实雷达内部工程或性能。

## 参考

主要外形参考：[Simm 拍摄的 MAKS 2007 Zhuk-ME 缝隙阵展品](https://commons.wikimedia.org/wiki/File:MAKS-2007-Radar.jpg)。该原照标注 CC BY-SA 2.5；这里只观察外部轮廓、颜色和部件关系，未裁图制作贴图，照片不收入交付包。

整体形状采用参考照片的切角金黄色平板和外圈支架；后部未被照片充分展示的区域做简化设备舱。没有采用 Zhuk-AE 的点阵外观或 N001 的盘面造型。

## 文件与预览

`Zhuk-ME.bbmodel` 为 Blockbench Free Mesh 可编辑模型；`Zhuk-ME.glb` 为内嵌同一图集的通用模型。二者都不含预览方块和地面。

打开 `Zhuk-ME方块尺度参照.html` 可拖动旋转、缩放，切换前后侧视、俯视和灰模；旁边的原版草方块为 1×1×1 格。`Zhuk-ME模型预览.html` 为单体预览。`Zhuk-ME-views.png` 是前后/侧面/灰模四视图，`scale-reference.png` 为实际网格的离线尺寸对照，均非游戏截图。

预览方块纹理来自用户本地 Minecraft 客户端，只加入预览图集，不混入雷达本体模型或贴图；客户端 jar 不收入交付包。

## 验证边界

已执行坐标、退化面、独立部件闭合、面朝向、UV 越界、同向共面重叠、BBMODEL 引用、GLB 缓冲区及内嵌图集、跨格式顶点/UV 一致性、两种预览的内嵌数据和脚本语法、草方块 16 单位及同底面校验。作者查看实际网格多角度渲染及灰模。

Blockbench 往返导入、浏览器交互自动实测、独立审查和 Minecraft 实机未执行。浏览器自动访问本地文件曾受限，故不把离线预览/语法检查说成交互实测。

本轮只做外观资源，没有游戏注册、碰撞、扫描动画或探测功能。已按用户授权归档至 `art/zhukme/v1.0/`，本轮上传美术资源并合入整合线。

## 重建

依赖 Python 3、Pillow、numpy；脚本语法检查需要 Node.js。

```text
python build_model.py
python render_model.py
python build_scale_preview.py --minecraft-jar "本地 Minecraft 客户端.jar"
python check_model.py
python finalize_assets.py
```

方块预览也支持 `MINECRAFT_CLIENT_JAR` 环境变量。渲染字体可由 `ZHUKME_PREVIEW_FONT` 指定；不设置时尝试本地 Windows/Linux 中文字体。全部生成源文件独立，不依赖其他雷达目录。

## 同系列资源

- [蓝宝石-23 / Sapfir-23 V1.2](../../sapfir23/v1.2/README.md)
- [基础现代火控雷达 N001 V1.0](../../n001/v1.0/README.md)

以上均为已确认的外观资源；游戏接入状态分别见对应说明。
