# N036“松鼠”机鼻 AESA 外观 · V1.1

2026-12-03。按用户要求“阵面加高一点，后面不用改”，在 V1.0 基线上做局部比例调整。已获用户视觉确认，并授权上传 GitHub、合入整合线。

## 本次改动

- 阵面竖向加高 8%，同步调整金色边缘与银灰外壳前缘；外壳后缘渐变回原尺寸，保留原来的连接位置。
- 仅 `aesa_front_plate`、`gold_perimeter`、`array_silver_shell` 三个部件的 Y 坐标发生变化。其余 80 个部件的数据完全一致，包括后部机盒、支架、线束、接口、后盖和底座。
- 全部 X/Z 坐标、贴图 PNG 字节及三角形对应 UV 坐标保持原样。外壳产生的非平面四边形按原有三角剖分显式拆面，未新增三角形。
- 整体长 1.500、宽 0.938、高 0.960 格；83 部件、1448 三角形，256×256 图集。这里是模型包围盒，不是游戏碰撞箱。

## 查看与编辑

`N036-Byelka方块尺度参照.html`：拖动旋转、缩放、前后侧面/俯视、灰模；原版草方块 1×1×1 格，与雷达底面齐平。

`N036-Byelka模型预览.html`：单体展示。自动旋转只转动展示视角，不是雷达扫描动画。

`height-comparison.png`：同一镜头、相同尺度下的 V1.0 / V1.1 正面对照。`N036-Byelka-views.png`：实际模型前侧、后侧、侧视与灰模。`scale-reference.png`：方块尺度对照。均为离线渲染，不是游戏截图。

`N036-Byelka.bbmodel` 为可编辑 Blockbench Free Mesh；`N036-Byelka.glb` 内嵌同一图集。草方块和地面只用于预览，未混入模型导出文件。

## 来源与边界

原始外观参考 [Allocer 的 MAKS 2009 NIIP 机鼻 AESA 展品照片](https://commons.wikimedia.org/wiki/File:PAK_FA_AESA_maks2009.jpg)。本版基于已交付的 V1.0 模型做游戏美术比例修改，没有新增照片纹理或现实工程数据；参考照片不收入资源包。

`baseline-model-v1.0.json` 是完整的原始模型与内嵌贴图数据，供独立重建和回归核对，不依赖其他目录。`base-material-edit.json` 保留 V1.0 的贴图烘焙记录；本版沿用那份贴图，没有重新烘焙后部材质。

本轮按用户授权归档至 `art/byelka/v1.1/`，上传美术分支并合入整合线。仅美术资源；未注册游戏方块、调整碰撞或雷达机制。

## 验证

`revision-validation.json` 记录实际高度比例、三个修改部件、80 个完整保留部件、UV 对照及贴图 SHA256。还执行了闭合/朝向/退化面/平面/共面检查、BBMODEL 与 GLB 顶点和 UV 对照、内嵌贴图检查、预览数据/语法校验、草方块尺寸检查和 ZIP 清单校验。

作者已查看实际前后侧视、灰模、同尺度对照及方块参照。未执行 Blockbench 往返导入、浏览器交互自动实测、独立审查或 Minecraft 实机。

## 重建

需要 Python 3、Pillow、numpy 和 Node.js。

```text
python build_model.py
python render_model.py
python check_model.py
python build_scale_preview.py --minecraft-jar "本地 Minecraft 客户端.jar"
python render_comparison.py
python finalize_assets.py
```

方块预览支持环境变量 `MINECRAFT_CLIENT_JAR`，字体可用 `BYELKA_PREVIEW_FONT` 指定。当前机器运行时使用 `OPENBLAS_NUM_THREADS=1`、`OMP_NUM_THREADS=1`，避免数值库创建过多工作线程。
