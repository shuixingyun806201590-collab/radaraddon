# 涡流导弹与六联装发射系统

原创建模的 9M127 Vikhr 外观游戏资产：浅灰白弹体、金色尾段、橄榄绿发射筒，以及与 radaraddon 原挂架衔接的适配件。包含可播放的发射动画和螺旋飞行演示。

**交付状态：模型 / 动画 / 浏览器演示已完成；Minecraft 武器注册、服务端发射与飞行逻辑尚未实现，未构建或部署游戏 jar。** 本目录不能直接替换为 Minecraft 方块模型 JSON。Blockbench 文件是 Free Mesh 格式。

![模型总览](previews/overview.jpg)

## 翼面修订（第二版）

修正第一版前后翼共用窄根平板轮廓的问题：前翼为较小的后掠片状轮廓；尾翼为宽翼根、带弧度及外缘切角的曲面。尾翼沿弹身周向收拢，前翼单独使用自己的收展轴。GLB、Blend、四种静态模型及浏览器程序姿态一并更新。

前后翼外观主要交叉核对 DCS 官方侧视、前部和尾部展示图；这是有参考的游戏美术修正，仍不称为实物测绘模型。

![翼面修订对比](previews/wing_revision.jpg)

## 文件

| 文件 | 用途 |
| --- | --- |
| `vikhr_system.blend` | 完整编辑源；含层级、材质和两组 NLA 动画，默认启用 single |
| `vikhr_launch.glb` | 完整挂载组合及 single / salvo 两段真实动画剪辑 |
| `apu6_loaded.*` | 六筒满装组合，含原模组挂架 |
| `apu6_empty.*` | 六筒空架，前后盖打开 |
| `vikhr_folded.*` / `vikhr_deployed.*` | 收翼 / 展翼单弹 |
| `.bbmodel` / `.obj` / 静态 `.glb` | 上述四种静态姿态；BBModel 不含动画 |
| `previews/launch_demo.mp4` | 单发慢动作及六发序列演示视频 |
| `preview.html` / `viewer_app.js` | 可旋转、慢放、逐帧拖动、跟随弹体的离线预览 |
| `motion.js` | 浏览器艺术动画采样器，含可调方向的示意飞行 |
| `mount_contract.json` | 槽位、坐标、原挂架变换和动画节点约定 |
| `build.py` / `make_texture.py` | Blender 生成脚本及原创像素材质生成脚本 |
| `source/` | 前序资产基线里的原挂架模型、贴图及姿态相关源码快照；非待安装文件 |

## 打开预览

解压完整目录后运行 `python serve.py`，打开 http://localhost:8784/preview.html 。需要 Python 3；完整下载包附带 Three.js r170，无需联网。只下载 GitHub 本目录且缺少 viewer 文件时，启动器会补下载依赖。

选择单发或六发序列，点击播放。进度条可回看任意阶段；“重新装填”重置演示。勾选“调整飞行方向”后，横向 / 纵向滑杆改变示意轨迹，仍保留弹体自转和轨迹螺旋。方向变化经过平滑处理，不代表现实制导计算。

GLB 在支持 glTF 动画的软件内可直接选择 `single` 或 `salvo`。Blender 时间轴默认 0–138 帧播放单发；切换六发时，需将各运动节点的 NLA `single` 静音、`salvo` 取消静音，并将结束帧设为 243。不要同时混合两条序列。

## 动画约定

- 单发：3 号筒，4.6 秒；六发：3 → 6 → 1 → 2 → 4 → 5，8.1 秒。均为游戏演出时序。
- 顺序为前后盖打开、弹体移出、弹尾离筒、翼片展开、弹体自转及小幅螺旋飞行。
- `MISSILE_1..6` 控制各弹平移；`ROLL_1..6` 控制自转。
- `TAIL_HINGE_*` / `CANARD_HINGE_*` 固定在翼根；其子节点 `*_FOLD_*` 负责收展，不移动翼根。尾翼绕 Blender 局部 X 轴，前翼绕局部 Z 轴，具体角度见 `mount_contract.json`。
- `CAP_front_*` / `CAP_rear_*` 独立控制十二个筒盖。筒盖保持打开直到演示重置。
- Blender：弹头朝 -X，+Z 向上；GLB / 预览：弹头朝 -X，+Y 向上。BBModel 坐标乘以 16。
- 六筒布局为上二下四的本项目游戏适配版本；不是 APU-6 实物布局或安装尺寸的精确复刻。铰链开盖同样是本次演出设计。
- 原 `gua_jia_` 21 个构件及其 UV/贴图保留；新增适配舌接在原挂架下表面。尺度只用于模型空间配合，不是制造尺寸。

## 验证与边界

已验证 Blender 导出、两段 GLB 实际播放、四个 BBModel 在 Blockbench Web 导入、纹理 UV、正缩放、非零面面积、收翼状态与筒内空间、出筒后再开翼。满装组合 205 个网格、9,732 个三角形；单弹 20 个网格。具体结果见 `validation.json`、`browser_validation.json`、`blockbench_validation.json`。

`node test_motion.js` 检查 9,156 个采样状态：数值有限、筒位只消耗一次、单发隔离、开盖先于移动、弹尾出筒先于开翼、六发顺序唯一以及显式重置。弹数掩码只是预览状态；不能当作游戏服务端权威弹药管理。

浏览器尾焰和轨迹线是预览效果，未烘焙进 GLB。螺旋、自转、开翼时序、路径弯曲均为艺术化表现，不包含实际武器性能或现实制导实现。游戏内若接入，应复用现有服务端发射链，在生成实体成功后提交弹药掩码，由客户端渲染盖、翼、尾迹；本次未修改该链路。

复建：先运行 `python make_texture.py`（需要 Pillow），再运行 `blender -b -t 6 -P build.py`（本次 Blender 4.3.2）。浏览器验证使用 Chromium + Playwright；`check_browser.py` 默认连接本机 8784 端口，`check_blockbench.py` 需访问 Blockbench Web。

## 外观参考与来源

- [RecoMonkey：9M127 Vikhr 实物照片](https://www.recomonkey.com/Ammunition/Missiles-Rockets/Air-to-Surface/9M127-Vikhr)：筒装与运输状态参考，不作为翼面轮廓依据。
- [Missilery：Vikhr 图文](https://missilery.info/missile/vichr)：绿色筒式挂载的外观参考，未据此认定为精确 APU-6 六筒布局。
- [DCS 官方侧视图](https://www.digitalcombatsimulator.com/upload/iblock/ffe/ATGM_9M127_Vikhr_01-1920.jpg)及[前部视图](https://www.digitalcombatsimulator.com/upload/iblock/cac/ATGM_9M127_Vikhr_02-1920.jpg)：核对前后翼轮廓、朝向和相对位置。
- [DCS 官方展示图](https://www.digitalcombatsimulator.com/upload/iblock/60a/ATGM_9M127_Vikhr_03-1920.jpg)：作为二级游戏美术参考，辅助翼片轮廓与尾段配色，非实物尺寸依据。

网格、UV 和新贴图由本目录脚本原创生成，没有提取或复制 DCS 模型/贴图。参考照片不随包分发。原挂架来自用户 radaraddon 仓库。Three.js 的 MIT 许可见 `THIRD_PARTY_LICENSE.txt`。

源码基线：`a903abd377c2696fc0e14e9933447c8d240e0a08`（前序 Kh-32 白色版本）；资产分支：`art/vikhr-apu6-20261021`。
