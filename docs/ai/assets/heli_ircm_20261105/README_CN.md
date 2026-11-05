# 两款直升机红外对抗吊舱 · 第四轮

按用户本轮纠正，俄式款改为**安装在两侧机翼端部、像副油箱的长吊舱**；第一款改为**方正的上方主舱，下面恢复原球头**。早期短八面窗鼓方案已撤回，仅保留在 Git 历史 `5e3f343d`，不混入当前包。

![同尺度实模预览](comparison.png)

## 当前两型

| 类型 | 外形与挂载 | 展示动作与覆盖意图 |
|---|---|---|
| 方舱球头型 `heli_ircm` | 1.92 格长，窄长方正舱身、短倒角，保留球头圆窗；双顶部吊耳 | 独立方位/俯仰，能朝正下方；下半球 |
| 俄式翼尖长舱 `heli_ircm_lateral` | 约 2.62 格长，中央饱满、首尾收窄；外侧窗、内侧短连接座 | 固定外壳；每舱朝外侧、上下留盲区；两侧成对安装 |

用户澄清“太圆”指的是上方主舱；上一轮改方头属于理解偏差，已恢复 `5e3f343d` 的球头、镜框、支架与转轴。主舱采用平直长侧面、宽平端面，首尾仅留 0.04 格短倒角，不再做长段圆润收尖。第二款采用类似副油箱的八面长舱轮廓，不再保留圆柱灯塔、顶部吊耳或窗鼓旋转。

![上方主舱改前改后](shape_before_after.png)

## 文件与查看

| 文件前缀 | 内容 |
|---|---|
| `heli_ircm` | 方舱球头吊舱，BB/GLB |
| `heli_ircm_mounted` | 同一吊舱与示意挂梁，BB/GLB |
| `heli_ircm_lateral` | 左侧翼尖长舱，外窗朝 −X、接口朝 +X，BB/GLB |
| `heli_ircm_lateral_right` | 右侧翼尖长舱，外窗朝 +X、接口朝 −X，BB/GLB |
| `heli_ircm_lateral_mounted` | 左侧长舱与短机翼示意，BB/GLB |
| `heli_ircm_lateral_pair` | 左右长舱与中性灰机翼示意，BB/GLB；不是完整直升机模型 |

- 两张独立 256² 图集：`heli_ircm.png`、`heli_ircm_lateral.png`，已嵌入各自工程。
- `comparison.png` / `preview.png` / `comparison_scene.blend`：同一 Blender 场景、同尺度实际 GLB。
- `shape_before_after.png`：第一款原主舱/方正主舱，同相机和尺度；两图均为原球头。
- `wing_pair.png` / `wing_pair_webgl.png`：两侧挂载；`wing_pair_coverage.png`：左右各向外的覆盖示意。
- 两型各有 `multiview`、`material_comparison`、`texture_sheet`、`mounted` 图；第二款文件加 `lateral_` 前缀。
- `head_sweep.mp4` / `.gif`：第一款真实骨架转头；`lateral_orbit.mp4` / `.gif`：围绕第二款的**相机环绕**，装置本身固定。
- `preview/index.html`：六工程、三材质、转头动作、覆盖开关与自动相机环绕。静态长舱禁用部件动画按钮。
- `manifest.json` / `validation.json` / `browser_validation.json`：坐标/覆盖意图、几何导出检查、浏览器结果。
- `heli_ircm_pod.zip`：完整可编辑包。Three.js 与 MIT 许可证随包，不依赖外部 CDN。

本目录运行 `python -m http.server 8000`，打开 `http://localhost:8000/preview/`。BB 为通用 mesh 工程，不是可直接放进 Minecraft 的方块 JSON。

## 坐标和连接

+Y 上、−Z 前；BB 16 单位/格，GLB 1 单位/格，无负缩放。第一款的吊耳孔位置与前版一致：Z=±0.28，孔底/顶 Y=0.62/0.695，孔轴 X；改变的是上方舱身；原球头几何已恢复，吊耳接口保持。

第一款两轴：`head_yaw` 原点 (0,0.19,−0.52)，`head_pitch` 原点 (0,−0.065,−0.52)。六秒方位 0→360°、俯仰 0→−90→0°，固定壳体/吊耳不跟转。静态整体宽 0.538、高 0.97054、长 1.92 格；运动包络见检查记录。

翼尖款主体宽约 0.64、高 0.56、长 2.58 格；计入外窗、内侧接口和端窗后，单侧包络约 **宽 0.864 × 高 0.56 × 长 2.616 格**。左右模型只改变外窗/接口的左右方向，首尾方向保持一致。成对示意两舱中心 X=±1.8，连接座与短机翼端面接触；机翼是安装位置示意，不表示已适配现有直升机挂点或实现整机。

主面从约 16 px/格规划，小窗/薄面板约 32；安静灰绿金属、暗端盖、局部接缝和像素高光，不加随机噪点，不给每个分面重复描亮框。

## 覆盖意图（尚未实现功能）

- 第一款：下半球，方位一周、仰角 −90～0°。
- 单侧翼尖款：朝外的 180° 侧向区域，暂用仰角 −40～+40°，顶部与底部留空。左右两件组成侧向覆盖带；近处几何和机身遮挡尚未计算。
- ±40°、单侧 180° 与图示半径 1.25 格均为本会话表达用户需求的**游戏示意参数**，不是现实性能、有效距离或已实现判定。
- 覆盖网格仅在查看器中，未烘焙进 BB/GLB。尚未接入探测、干扰算法、距离、概率、机身遮挡、注册或部署。

## 参考与本轮纠正

第一款为原创通用光电吊舱，曾借鉴 [mini-MUSIC 公开外观](https://www.elbitsystems.com/air-space/airborne-self-protection/dircm-systems/mini-music) 的壳体/光电头分离，现在只将主舱方形化，下方原球头保留。

第二款核对了 [Mi-28 翼尖装置照片](https://theaviationist.com/wp-content/uploads/2020/07/Vitebks_PresidentS_3.jpg)、[外观介绍](https://theaviationist.com/2020/07/08/lets-talk-about-the-vitebsk-l370-the-russian-new-generation-directional-ir-countermeasure-dircm-system/) 和 [UV-26M 翼尖舱近照所在图册（第 8 页）](https://ppt-online.org/665147)，提取长椭圆舱、首尾端盖与侧面设备区的轮廓。参考翼尖舱含传感器/热焰弹装置，不能称为腹部球形 DIRCM；本次将该外形用于用户指定的游戏红外对抗角色，侧窗为原创设计。

网络图片搜索曾将 Mi-35 照片描述成 Mi-28；实际打开后没有把它作为本轮翼尖舱依据。上一版 Mi-8 家族球头照片与本次翼尖长舱不匹配，已从当前清单撤下。照片不入包，纹理和几何原创。

## 检查与待验

- 六套 BB/GLB 通过有效面/UV、唯一层级、内嵌图集与独立 GLB 点云比较。
- 第一款两工程各采样 121 姿态，固定舱身/挂点、循环、头与支架包络间隙通过；横桥最小约 0.0220、侧臂 0.033 格。每工程另取五时刻比较 BB/GLB，共十次，误差 <1e-6 格。
- 下方原球头/镜框/支架几何与 `5e3f343d` 一致。四个俄式翼尖 BB/GLB 与其 PNG 对比 `631bcbd5` 逐字节相同。
- 四个翼尖工程无部件动画；检查左右手镜像点云、外窗朝外、接口朝内、机翼连接端面接触、成对模型与独立原件一致。不是全网格碰撞或受力验证。
- Chromium 查看六工程，两型普通/原色/灰模，转头播放/暂停/复位；静态长舱的相机环绕；检查单侧和成对覆盖方向。Blender 导入实际两型 GLB 做并排图。
- 生产 `src/` 未改，未编译/部署游戏 jar。**Blockbench GUI 往返、用户定稿、Minecraft 接入/实机和独立审查均待验。**

## 重建

仓库基线 `integrate-20261014@0ed15eb659c14dcc7d244876af31e40fe4d3685a`；本轮起点 `art/heli-ircm-pod-20261105@631bcbd5`。依赖 Python numpy/Pillow、Blender、Node Playwright/Chromium、ffmpeg 和 Noto CJK 字体；浏览器脚本需从产物目录启动 8779 本地静态服务器。

```sh
python art/heli_ircm_20261105/make_model.py
python art/heli_ircm_20261105/make_side_model.py
python art/heli_ircm_20261105/validate.py
blender -b -t 6 --python art/heli_ircm_20261105/render_blender.py -- pair /tmp/heli-ircm-pair.png
node art/heli_ircm_20261105/check_preview.cjs
python art/heli_ircm_20261105/package_art.py
```
