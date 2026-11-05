# 直升机红外对抗吊舱

按“紧凑外挂定向红外对抗吊舱”的默认方向制作的原创 MC 美术样稿。军绿倒角舱身、两只顶部吊耳，下方带可独立转向与俯仰的深灰光电头；有真正的吊耳孔和镜框内凹，不用随机斑点铺满表面。

![实模预览](preview.png)

## 下载内容

| 文件 | 用途 |
|---|---|
| `heli_ircm.bbmodel` / `.glb` | 吊舱单体，包含 6 秒光电头转动展示 |
| `heli_ircm_mounted.bbmodel` / `.glb` | 同一吊舱加紧凑示意挂梁，横销穿过吊耳孔 |
| `heli_ircm.png` | 256×256 共享像素色图，已内嵌到 BB/GLB |
| `preview.png` / `multiview.png` / `mounted.png` | Blender 实模主图、四视图、挂载示意 |
| `material_comparison.png` / `texture_sheet.png` | 普通光照、原色、灰模和最近邻图集 |
| `head_sweep.mp4` / `.gif` | 从实际 GLB 录制的完整转头展示 |
| `preview/index.html` | 本地可旋转、缩放、切换两模型与材质、播放/拖动动画的查看器 |
| `preview_scene.blend` | 主图的静态 Blender 灯光场景；动作在 BB/GLB 内 |
| `manifest.json` / `validation.json` / `browser_validation.json` | 坐标/挂点/出处、几何与动作检查、WebGL 加载记录 |

本目录运行 `python -m http.server 8000`，再打开 `http://localhost:8000/preview/`。Three.js 及许可证随包，不依赖外部 CDN。BB 是通用 mesh 工程，可以编辑；它不能直接冒充 Minecraft 方块 JSON 使用。

## 造型与挂载

- 主舱长 **1.92 格**、宽 **0.50 格**，有连续斜面和收尖头尾。包括侧窗、吊耳、光电头的完整静态包络约 **宽 0.538 × 高 0.971 × 长 1.92 格**。这是美术尺度，不是实物尺寸测量。
- 顶部两个吊耳中心位于 Z=−0.28 / +0.28，孔沿 X；孔底/顶 Y=0.62 / 0.695，耳顶 Y=0.73。示意梁仅用于展示安装关系，不表示与全部现有挂架已经适配。
- 原始坐标 +Y 上、−Z 前；BB 每格 16 单位，GLB 每格 1 单位。没有负缩放或在动画中缩小部件。
- `pod_fixed` 固定舱壳/吊耳/侧窗；`head_yaw` 带转环与支架；`head_pitch` 带头部、镜框、红外窗。两轴原点在 manifest 中给出。
- 6 秒展示循环，方位 0→60→−60→0°，俯仰 0→−30→18→0°；属于查看模型的动作，不表示现实机构范围或游戏干扰性能。
- 外壳以安静军绿大面、少量检修缝和单侧后部散热纹理表达。普通曲面/结构从约 16 px/格开始；较浅的侧面板和小光学窗用约 32 px/格，避免一像素粗边占据半张面板。色图只有离散色阶，无照片噪声/PBR 图。

## 来源和范围

用户未指定现实型号，本稿采用开工时说明的定向红外对抗方向，外观待确认。仅参考 [Elbit mini-MUSIC 公开外观页面](https://www.elbitsystems.com/air-space/airborne-self-protection/dircm-systems/mini-music) 及其 [公开图片资料](https://elbitsystems.com/sites/default/files/2025-02/mini_music_2024_0.pdf) 中光学头与电子壳体的区分；组合成适合本项目的吊舱造型，**不是 mini-MUSIC 的精确复刻**。参考照片和 PDF 未打入本模型包，纹理与几何由本会话制作。

仓库 `models/custom/ew_pod.json`、laser_pod 和已有吊挂美术用于确认比例/风格，未替换或修改。此次不含红外制导/干扰算法、反导概率、伤害、消耗、物品注册或运行包部署；没有制作可见红色射线来代表实际红外效果。挂梁是美术示意，不含锁扣/装载游戏逻辑。

## 验证边界

- 两套 BB/GLB 通过几何、层级、UV、图集一致性检查；主模型 31 个元素、548 三角形，示意版 38 个元素、632 三角形。主吊舱在两个工程中的几何和 UV 相同。
- 各采样 121 个姿态，固定舱身/挂点、循环首尾一致；头部与支架横桥垂直包络最小间隔约 0.022 格、与侧臂横向包络间隔约 0.033 格。横销保持在吊耳真实开孔内；这些是指定范围检查，不是全网格扫掠碰撞或受力计算。
- 5 个时刻独立解码 GLB 与 BB 点云比较，最大误差小于 0.000001 格；生产 `src/` 与基线相同。
- 浏览器实际加载两套 GLB，查看正常光照/原色/灰模及动作，录制 91 帧；Blender 导入同一主 GLB 渲染。实模查看后修正支架横桥/立臂共面重叠，并改用光学窗自身平面 UV，避免菱形宝石状高光。
- **Blockbench GUI 往返、Minecraft 接入与实机、用户视觉定稿、独立审查均待验。** 这是美术交付，没有游戏编译或部署结论。

## 重建

基线 `integrate-20261014@0ed15eb659c14dcc7d244876af31e40fe4d3685a`；分支 `art/heli-ircm-pod-20261105`。脚本目录 `art/heli_ircm_20261105/`，复用仓库已有通用几何/动画/栅格渲染工具，不复用近防炮几何。

```sh
python -m pip install numpy Pillow
python art/heli_ircm_20261105/make_model.py
python art/heli_ircm_20261105/validate.py
blender -b -t 6 --python art/heli_ircm_20261105/render_blender.py -- heli_ircm /tmp/heli-ircm-hero.png
# 从产物目录启动静态服务器（127.0.0.1:8779），并安装 Node Playwright / Chromium 后：
node art/heli_ircm_20261105/check_preview.cjs
python art/heli_ircm_20261105/package_art.py
```

打包视频需要 ffmpeg；静态预览需要支持 CJK 的 Noto 字体。`preview_scene.blend` 是静态展示姿态，完整骨架动作请打开 BB/GLB。
