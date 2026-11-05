# 两款直升机红外对抗吊舱

用户指定两种方向：原细长球头款面向下半球；俄式款面向侧向一圈，在顶部与底部留盲区。本轮交付两种原创 MC 美术模型、挂载示例、贴图、动作和实模预览，**未接入游戏干扰逻辑**。

![同尺度实模预览](comparison.png)

| 类型 | 外形与动作 | 覆盖设计意图 |
|---|---|---|
| 球头型 `heli_ircm` | 保留首版军绿细长壳、真实吊耳孔和独立灰色球头；头部可以转向正下方 | 下半球 |
| 侧向窗带型 `heli_ircm_lateral` | 短粗八面窗带、灰绿上下护罩和短顶部挂点；窗带转动，护罩/挂点固定 | 水平周围一圈，上下留盲区 |

侧向款先采用上下护罩夹窗带的外观方案，待用户确认是否符合所指的 Mi-28 干扰器。参考的是俄式 Vitebsk 外观家族，不标成某一实物型号的精确复刻，也不将旧式 L166 和新式 Vitebsk 混为同一型号。

## 文件

- `heli_ircm.bbmodel` / `.glb`：原球头型；`heli_ircm_mounted` 同名后缀文件为示意挂梁版。
- `heli_ircm_lateral.bbmodel` / `.glb`：侧向款；`heli_ircm_lateral_mounted` 为示意挂梁版。
- `heli_ircm.png`、`heli_ircm_lateral.png`：两张独立 256² 图集，各自已嵌入 BB/GLB。
- `comparison.png` / `preview.png`：同一 Blender 场景、同尺度的两款实际 GLB；`comparison_scene.blend` 为该场景。
- `multiview.png` / `lateral_multiview.png`：各自四视图；`mounted.png` / `lateral_mounted.png`：挂点示例。
- `material_comparison.png` / `lateral_material_comparison.png`：普通光照、原色和灰模；`texture_sheet.png` / `lateral_texture_sheet.png` 为图集。
- `head_sweep.mp4` / `.gif`、`lateral_head_sweep.mp4` / `.gif`：从各自 GLB 录制的 6 秒部件动作。
- `coverage_comparison.png`：覆盖设计意图；`manifest.json` 保存可调整的示意角度。
- `preview/index.html`：四模型、三材质、部件动作、拖动旋转和覆盖图开关。附 Three.js 与 MIT 许可证，不依赖 CDN。
- `heli_ircm_pod.zip`：以上完整可编辑包；`validation.json` / `browser_validation.json` 是数据和浏览器检查记录。

从本目录运行 `python -m http.server 8000`，打开 `http://localhost:8000/preview/`。BB 为通用 mesh 工程，不能直接当 Minecraft 方块 JSON 使用。

## 尺度、挂点与层级

原始 +Y 上、−Z 前；BB 16 单位/格，GLB 1 单位/格。没有负缩放。两型吊耳接口一致，孔沿 X，Z=±0.28、孔底/顶 Y=0.62/0.695；横销穿过真实开孔。示意挂梁不代表已适配全部现有游戏挂架。

球头款主体长 1.92、宽 0.50 格；含头部/吊耳的静态包络 **宽 0.538 × 高 0.97054 × 长 1.92 格**。几何、UV、固定分组与首版 `c0345b1d` 保持一致，仅扩展展示动画。`pod_fixed` 固定舱身和吊耳，`head_yaw` 方位，`head_pitch` 俯仰；6 秒内方位 0→360°，俯仰 0→−90→0°，能朝正下方。

侧向款静态包络 **宽 0.6652 × 高 0.825 × 长 0.80 格**。`lateral_fixed` 含上下罩、中心连接轴、挂点；`lateral_window_drum` 带窗鼓，下面八个 `window_station_*` 保持窗片贴合八面主体。窗鼓 6 秒转一周。上下罩通过中心轴相连，吊耳底脚落在短脊梁上，非悬浮拼件。动画只用于游戏美术展示，不是实物机构复原。

两型均以安静涂漆金属大面、局部接触暗部、有限像素高光表达；主面约 16 px/格，较浅面板和小窗约 32。没有随机斑点、照片材质或可见红色攻击射线。

## 覆盖图的含义

![覆盖意图](coverage_comparison.png)

- 球头款：全方位、仰角 −90° 到 0°。
- 侧向款：全方位水平环带，暂用仰角 **−40° 到 +40°**，上下锥形区域为空。
- 上述角度是本会话为表达用户意图选的**游戏示意参数**，可继续调整；不是从参考照片推算的真实覆盖指标。
- 查看器中的 1.25 格半径只控制示意图大小，**不是游戏有效距离**。覆盖图独立于 GLB/BB，不烘焙进设备几何。
- 尚未实现目标探测、干扰概率/距离、机身遮挡或游戏覆盖判定。机体安装后的遮挡应由后续逻辑和实机验证处理。

## 外观参考

球头款沿用 [mini-MUSIC 公开页面](https://www.elbitsystems.com/air-space/airborne-self-protection/dircm-systems/mini-music) 中光电头与设备壳体的区分，并非精确复制。

俄式款参考 [Mi-28 / Vitebsk 外观介绍](https://theaviationist.com/2020/07/08/lets-talk-about-the-vitebsk-l370-the-russian-new-generation-directional-ir-countermeasure-dircm-system/) 和 [ARMY-2022 俄式干扰头近照](https://commons.wikimedia.org/wiki/File:Russian_DIRCM_jammer_head_at_ARMY-2022.jpg) 的金属上下盖、侧向光学罩轮廓。后者明确是在 **Mi-8** 上拍到的家族外观参考，不能写成 Mi-28 实物特写。另查看 Mi-28NM 标注图确认腹部装置位置；不据此复原内部器件或性能。

照片未打入包中，几何与像素图由本会话制作。没有修改生产 `src/`、注册 ID、协议、干扰玩法或其他会话作品；未编译/部署游戏。

## 验证和待验

- 四套 BB/GLB 检查层级唯一性、有效 UV/面、独立嵌图与导出几何。球头单体 31 元素/548 三角形，挂梁版 38/632；侧向单体 34/616，挂梁版 41/700。
- 各采样 121 姿态；固定壳/罩/挂点稳定、循环首尾一致。球头到横桥/侧臂包络最小间隔约 0.022/0.033 格；侧向窗鼓到上下罩各 0.016 格。检查中心轴连接、底脚落座和穿孔横销。**不是全网格扫掠或受力检查。**
- 每模型 5 个时刻 BB 与独立 GLB 解码点云比较，共 20 次，最大误差 <0.000001 格；原球头几何与首版逐项相同，生产源码与基线一致。
- Chromium 加载四模型；两款各三材质、播放/暂停/复位、覆盖开关；每款录制 91 帧。Blender 从实际 GLB 生成同尺度并排图。
- **Blockbench GUI 往返、Minecraft 接入/机身遮挡/实机、用户视觉定稿、独立审查待验。**

## 重建

基线 `integrate-20261014@0ed15eb659c14dcc7d244876af31e40fe4d3685a`；分支 `art/heli-ircm-pod-20261105`。需要 Python numpy/Pillow、Blender、Node Playwright/Chromium、ffmpeg、Noto CJK 字体。先启动产物目录的本地 8779 静态服务器。

```sh
python art/heli_ircm_20261105/make_model.py
python art/heli_ircm_20261105/make_side_model.py
python art/heli_ircm_20261105/validate.py
blender -b -t 6 --python art/heli_ircm_20261105/render_blender.py -- pair /tmp/heli-ircm-pair.png
node art/heli_ircm_20261105/check_preview.cjs
python art/heli_ircm_20261105/package_art.py
```

`preview_scene.blend` 为首版球头静态场景；新并排图请用 `comparison_scene.blend`，完整部件动画在 BB/GLB 内。通用几何/UV/导出工具复用仓库现有工具，没有复用近防炮几何。
