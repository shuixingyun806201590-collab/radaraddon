# 无源相控阵雷达 N011M Bars · V1.0

2026-12-03。按用户指定制作的原创 Minecraft × Create 风格外观资产，用户已确认外观与尺寸，并授权上传 GitHub、合入整合线。

## 外观与尺度

- 浅色圆形分面阵面，原创像素阵列；前部独立白色 T 形小部件、浅层侧缘、后圈和外部支架。
- 青蓝驱动外壳、银灰高低错落设备盒、简化线束和少量暖色安装垫；底架和设备接触处保留克制的像素阴影。
- 长 1.500、宽 0.932、高 0.950 格；16 模型单位 = 1 格，前向 -Z、上向 +Y。这是美术包围盒，尚未定义游戏碰撞箱。
- 134 个可编辑部件、2068 个三角形，256×256 原创图集；阵面局部使用 64×64 像素区域。
- 全部为游戏外观简化，不提供现实雷达内部工程或性能复刻。

## 外形来源

主要参考：[伊尔库特公司公开的 Bars 展品照片](https://commons.wikimedia.org/wiki/File:N011-Bars-irkut-com.jpg)。该文件说明标注为 Bars 系统，没有细分生产批次；本版按用户指定的 N011M 外观方向创作。

补充参考：[Air Power Australia 的 N011M Bars 照片](https://www.ausairpower.net/Other/Irkut-Su-30MKI-BARS-1.jpg)，用于观察装机状态下阵面的侧缘与支承关系。

参考图只用于外部轮廓和色彩判断，未裁图进贴图，下载原照不收入交付包。机械细节与后部设备布置做了游戏美术简化。

## 文件

`N011M-Bars.bbmodel` 为 Blockbench Free Mesh 可编辑模型；`N011M-Bars.glb` 内嵌同一原创贴图。二者都不包含预览用草方块和地面。

`N011M-Bars方块尺度参照.html` 可拖动旋转、缩放、切换前后侧面/俯视/灰模。原版草方块为 1×1×1 格，并与雷达底面齐平。`N011M-Bars模型预览.html` 是单体预览。

`N011M-Bars-views.png` 是实际网格的四视图，`scale-reference.png` 是方块对照，均为离线模型渲染而非游戏截图。方块纹理从用户本地客户端读取，仅进入预览图集；客户端 jar 不收入交付包。

## 检查范围

已执行坐标、退化面、独立部件闭合、面朝向、UV 范围、同向共面、BBMODEL 引用、GLB 结构与内嵌图集、跨格式顶点/UV 一致性、预览内嵌数据和脚本语法、草方块尺度及同底面校验。作者已查看前后侧视、灰模和尺寸对照。

未执行 Blockbench 往返导入、浏览器交互自动实测、独立审查与 Minecraft 实机。浏览器自动访问本地文件曾受限，故不把离线渲染和脚本语法检查称为浏览器实测。

本轮仅做外观资源，未注册方块、定义碰撞、制作游戏扫描动画或接入雷达探测逻辑。本轮按用户授权将已确认资源归档至 `art/bars/v1.0/`，上传美术分支并合入整合线。

## 重建

依赖 Python 3、Pillow、numpy；预览脚本检查需要 Node.js。

```text
python build_model.py
python render_model.py
python build_scale_preview.py --minecraft-jar "本地 Minecraft 客户端.jar"
python check_model.py
python finalize_assets.py
```

方块预览也支持环境变量 `MINECRAFT_CLIENT_JAR`；字体可由 `BARS_PREVIEW_FONT` 指定。全部生成源文件独立，不依赖其他雷达目录。
