# Kh-35U · 原模组挂架配套模型

![挂载组合](mount/previews/overview.jpg)

本次补齐 radaraddon **原有挂架的空架与带弹组合**。挂架直接读取仓库 `gua_jia_.json` 的 21 个方块元素及原贴图，保留尺寸、旋转与 UV；没有重画一个近似挂架。Kh-35U 两个挂点已调整至原挂架下导轨位置。

## 配套文件

- `mount/kh35u_mounted.bbmodel`、`.blend`、`.glb`、`.obj/.mtl`：带弹组合，75 个网格、1,690 个三角面；Blockbench 与 GLB 已实际导入。
- `mount/mod_rack_empty.bbmodel`、`.glb`、`.obj/.mtl`：同一原挂架的空载状态，21 个网格、252 个三角面。
- `mount/gua_jia_.png`：原模组 64×64 贴图，逐字节保留；弹体继续使用独立 256×256 贴图。
- `mount/mount_contract.json`：方块原点、挂载高度、四个朝向的模型坐标及后续渲染接入注意点。
- `mount/source/`：本次使用的原挂架资源与坐标相关 Java 文件快照，仅作建模依据。

组合 GLB 使用 Minecraft X/Y/Z，原点是方块角点；默认弹头朝北（-Z）。组合 Blockbench 使用每方块 16 单位，已包含半方块定位，导入后不要再次加偏移。弹身中心高度为 0.3215；原挂架导轨底面为 0.5625；弹身到导轨间隙 0.025，顶部浅整流条间隙 0.0085。两个接触挂点各有 0.004 的有意嵌入，几何检查没有检测到其他表面相交。四向变换与 `FleetLaunchGeometry` 的方向约定一致。

**这是配套美术资产交付。仓库尚未注册 Kh-35U 对应的 FleetRound/FleetLauncherKind；本轮没有实现游戏渲染接入或进行 Minecraft 运行验证。** 组合文件是对位和编辑用通用 mesh，不能直接替换原版方块 JSON。

生成顺序：`python make_texture.py` → `blender -b -t 6 -P build.py` → `blender -b -t 6 -P build_mount.py`。组合的几何、碰撞、贴图一致性检查见 `mount/mount_validation.json`，实际应用导入记录见 `mount/browser_validation.json`。原挂架包含共面交叠方块；摄影棚中关闭挂架投射阴影以避免 Cycles 自阴影黑三角，导出网格保持原样。

## 弹体

第一版为空射外观、展开翼面、灰白弹身与深灰头罩。为 radaraddon 制作的低多边形 / 少色像素贴图美术资产，全部网格从手工形状参数生成；未使用第三方模型网格。

## 打开与编辑

- `kh35u.bbmodel`：Blockbench **Free Model**，贴图已内嵌。实际在 Blockbench Web 导入成功。
- `kh35u.blend`：Blender 4.3.2 源文件，含独立网格分组、贴图及摄影棚。`STUDIO_*` 对象只用于预览。
- `kh35u.glb`：通用静态模型，贴图内嵌，已用 Three.js GLTFLoader 实际加载。
- `kh35u.obj`、`kh35u.mtl`、`kh35u_atlas.png`：通用交换格式；三者放在同一目录。
- 运行 `python serve.py`，打开 <http://localhost:8782/preview.html> 可切换挂载组合、原模组空挂架与弹体，以及五个视角、线框和自动转台。ZIP 已包含离线依赖；从 GitHub 单独下载源码时首次运行会下载固定版本的 Three.js。

## 资产规格

54 个网格，6 个分组，844 个顶点，1,438 个三角面，一张 256×256 RGBA 不透明贴图。分组为弹身、头罩、主翼、尾翼、进气口与尾部；各翼面为独立网格。

Blender 使用 -X 指向弹头、+Z 向上；GLB / Blockbench 使用 -X 指向弹头、+Y 向上。Blockbench 每游戏单位使用 16 编辑单位。长度采用 3.9 游戏单位的美术标尺，**不是核准的实物尺寸或工程图**。

建模内容：分面短钝头罩、十字展开主翼与尾翼、顶部浅整流条和挂点、腹部浅进气口、尾部暗色喷口、克制的接缝与识别标记。无内部机构、制导、气动、伤害或发射逻辑。没有发射或折翼动画。

这是通用 mesh 资产；不能直接当作 Minecraft Java `ModelPart` 或原版方块模型使用。游戏接入时需要单独确认渲染路径、坐标与挂载变换。没有修改现有游戏代码、构建 jar 或部署运行包。

## 参考与外形边界

已目视查看以下两张展品照片，只参考轮廓，不作为贴图；照片不随模型包分发。

1. [Kh-35UE — MAKS 2015，Vitaly V. Kuzmin](https://commons.wikimedia.org/wiki/File:Kh-35UE_-_MAKS2015part7-46.jpg)：主参考，检查翼面、弹身分段与背部外观。Commons 页面注明 CC BY-SA 4.0；本轮实际读取图像为 Plymouth 的同图转载。
2. [MVMS 2011，A. Klochkov 照片](https://missilery.info/gallery/raketnaya-tehnika-na-mvms-2011-gsankt-peterburg)：侧面轮廓及深色头罩配色参考。照片中的附加尾部段未纳入本空射外观版本。

两张主要照片标注的是 **Kh-35UE** 展品；当前文件按用户目标命名 Kh-35U，但不声称国内 U 型逐项精确复刻。腹部开口、不可见细节、挂点、标记和全部尺寸为简化美术解释。没有沿用图片搜索自动图注来认定型号。

## 生成与验证

生成贴图：`python make_texture.py`（Pillow）。生成模型与渲染：`blender -b -t 6 -P build.py`。Python / Blender 文件为源文件，可继续修改。

`validation.json` 记录有限坐标、非零面面积、UV 范围、正缩放检查；`browser_validation.json` 记录 GLB 实际加载和 Blockbench 应用实际导入。已人工查看透视、侧面、俯视、后视、腹部与编辑器画面。独立审查、Minecraft 运行验证未执行。

初次渲染因环境不含 OpenImageDenoise 失败，随后关闭降噪完成；未将失败记录计为通过。摄影棚图可能有轻微采样噪点，交互预览不受影响。

Three.js r170 用于本地查看，MIT 许可见 `THIRD_PARTY_LICENSE.txt`。没有发布网站。
