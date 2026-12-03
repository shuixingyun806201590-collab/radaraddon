# 基础现代火控雷达 N001 · V1.0

2026-12-03。原创 Minecraft × Create 风格外观资产，用户已确认外观、尺寸，并授权推送 GitHub。

## 本版

- 裸露天线外观：有厚度的分面圆盘、上缘真实开口、偏上方的小型外部头部、环形支架。
- 银灰设备框架与灰绿设备盒，短安装脚、简化线束与局部像素接触阴影。
- 长 1.500 格，宽 0.938 格，高 0.944 格。模型单位 16 = 1 格，前向 -Z、上向 +Y。
- 78 个独立可编辑部件、1552 个三角形，256×256 原创像素图集。
- 属于游戏外观简化，未恢复真实内部结构或性能参数。尺寸指美术包围盒，未定义游戏碰撞箱。

## 查看与编辑

打开 `N001方块尺度参照.html` 可拖动旋转、缩放、切换前后侧面与灰模，旁边是 1×1×1 格的原版草方块。`N001模型预览.html` 是单体预览。

`N001.bbmodel` 是 Blockbench Free Mesh 可编辑资产，`N001.glb` 是内嵌同一贴图的通用模型；都不包含预览草方块或地面。`N001-views.png` 为实际网格的四视图，`scale-reference.png` 为尺寸对照。截图是离线模型渲染，非游戏截图。

## 外形来源与取舍

- [Air Power Australia 的 N001 展品照片](https://www.ausairpower.net/VVS/NIIP-N001-Radar-01S.jpg)：观察外部环架与后方设备的整体关系。
- [DCS 官方 Su-27 雷达外观图](https://www.digitalcombatsimulator.com/images/products/flanker_fc/Su-27-radar.jpg)：观察裸露圆盘、上缘开口和前后支承。它是游戏外观参考，不是实物工程证据。
- [型号区分参考](https://www.ausairpower.net/APA-Flanker-Radars.html)：本版以基础 N001 为题，不使用 N011 或 Pero 改型的阵面外形。

没有把来源照片裁入贴图；发行文件不包含下载参考照片。背部设备布局、配色和小细节为游戏美术简化。预览草方块纹理来自用户本地 Minecraft 客户端，仅用于尺度比较，不混入雷达贴图或模型。

## 检查范围

已执行：坐标有限、退化三角形、独立网格闭合、朝向、平面性、UV 越界、同向共面重叠、BBMODEL 引用、GLB 缓冲区与内嵌纹理、两种预览脚本语法、导出尺寸一致、草方块 16 单位及同底面校验。作者已查看实际网格的前后、侧面、灰模与方块对照。

未执行：Blockbench 往返导入、浏览器交互实测、Minecraft 实机、独立审查。浏览器对本地文件的自动访问受限；HTML 已做脚本语法和内嵌数据检查。不以此宣称交互实测通过。

本轮只交付模型与预览，未注册方块、制作游戏碰撞、接入雷达逻辑或部署游戏。用户确认的资源归档在 `art/n001/v1.0/`，本轮按授权上传美术分支并合入整合线。

## 重建

Python 3 + Pillow + numpy；预览脚本语法检查需要 Node.js。

```text
python build_model.py
python render_model.py
python build_scale_preview.py --minecraft-jar "本地 Minecraft 客户端.jar"
python check_model.py
python finalize_assets.py
```

`build_scale_preview.py` 也支持环境变量 `MINECRAFT_CLIENT_JAR`。本地客户端不会被复制进资源包。渲染文字字体可用 `N001_PREVIEW_FONT` 指定，否则依次尝试 Windows 微软雅黑、Linux Noto CJK 与 Pillow 默认字体。生成器与导出器均为独立源文件，不依赖蓝宝石-23 目录。
