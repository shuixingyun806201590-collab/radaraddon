# 龙卷风 BM-30 / 9A52-2 模型与动画

2026-10-26。原创 Minecraft 风格美术资产；本次包含八轮发射车、十二管发射架和配套展示动画。运载车采用发射车本身的底盘，未另外制作带起重机的补给装填车。

## 打开哪个文件

- `smerch_complete.bbmodel`：完整车辆，车体、轮组、炮架和管口盖均可编辑。
- `carrier.bbmodel`：独立八轮运载底盘，含驾驶室、乘员舱、转向及车轮动作。
- `launcher.bbmodel`：独立十二管炮组，含座圈、俯仰架和伸缩支撑；坐标已移到组件自身附近。
- `smerch_launch_animated.bbmodel`：完整车辆加十二枚展示火箭、尾焰与烟尘效果。打开后进入 Blockbench 的动画模式，选择 `fire_01` 或 `launch_salvo` 播放。
- `smerch_destruction.bbmodel`：被摧毁的独立动画工程，包含完整外观切换、爆炸闪光、炮架变形、部件脱落、持续燃烧和熄火状态。
- `smerch_wreck.bbmodel` / `smerch_wreck.obj`：已经变形、烧黑的静态残骸，脱落轮胎、顶盖和后视镜落在地面附近。
- `smerch.png`：四个工程共用的 512×512 像素图集，同时已嵌入每个 bbmodel，不依赖参考照片。
- 同名 OBJ 和 `smerch_deployed.obj`：静态通用模型；导入时将 `smerch.mtl` 与 PNG 放在同目录。OBJ 不含骨骼动画，透明部件使用 PNG 的 alpha 通道。

## 动画内容

- `deploy` / `stow`：炮组抬升、收回，两个支撑杆同步转动和伸缩。
- `aim`：抬升后的炮组左右转动。
- `showcase`：抬升、转向、收回的连续展示。
- `wheel_roll` / `steering`：八个车轮转动、前两轴转向。
- `remove_transport_covers`：运输盖移出并隐藏的美术过渡。它是拆盖状态的简化展示，不表示实车有自动缩盖机构。
- `fire_01` 至 `fire_12`：各管独立出弹；未选中的火箭保持原位。
- `launch_salvo`：十二管依次发射的展示顺序。
- `reload_visual_reset`：恢复火箭与运输盖的显示状态，不是装填机构动画。

发射片段从已经抬升、移除运输盖的状态开始。预览顺序、速度和火箭位移用于美术展示；没有模拟真实弹道。尾焰和烟尘采用交叉像素片，方便检查动作时序。后续游戏接入时可关闭 `flame_XX` / `exhaust_XX`，在相应发射事件触发模组现有粒子。

不要同时叠加 `showcase`、`aim` 与某个发射片段，它们都控制炮架姿态。单独查看动作时仅启用目标片段。

## 被摧毁与残骸

打开 `smerch_destruction.bbmodel`，在动画模式选择：

- `destroy`：6 秒的一次性受击过程。完好车切换为烧黑车体，出现闪光；炮架和驾驶室变形，轮胎、顶盖和后视镜脱落，随后起火冒烟。
- `wreck_burning`：残骸燃烧与烟团上升循环。
- `wreck_cold`：保持变形残骸，关闭火焰和烟尘。
- `reset_intact`：恢复完整车辆展示，方便重新预览。

这些状态应互斥播放。动画文件在编辑模式默认显示损毁材质；播放 `destroy` 的起始帧才会显示完好车。两套外观分别放在 `intact` / `wreck` 根组，闪光、火焰、烟尘单独分组，便于游戏端替换成现有粒子系统。此文件包含 1048 个 cuboid，是展示切换工程；独立静态残骸仍为 498 个 cuboid，后续游戏接入不需要同时绘制两套车体。

损毁工程使用独立的 `smerch_destruction.png`（1024×1024）：左上保留原贴图，右上为烧黑材质，下方为特效区域；不会改动正常车辆贴图。图集变大不改变车体像素密度。新材质的玻璃裂纹、焦黑斑块使用固定像素色块。

脱落件在展示结束时最低点位于地面上方 0.02 格；静态残骸的姿态从动画结果烘焙，并逐顶点对照。这里只提供美术状态，没有实现游戏中的受伤判定、爆炸伤害、物理碎片或自动熄火计时。

## 美术与连接约定

采用项目 2026-10-25 更新的风格：大轮廓使用方块与明显棱面，八面轮胎和发射管；面板缝、百叶、胎纹和束带放进像素贴图。模型主体约 16 像素/格，像素颜色不使用照片噪声或 PBR。当前图集含 21 种不透明颜色，包含展示特效颜色；alpha 只有 0/255。

十二管布局来自后方照片核对：顶排中间四管，中、下排各为左二加右二，中央留出框架空间。驾驶室位于车头左侧，后方为更高的乘员舱；八轮按四根车轴分组。驾驶室风挡有实际斜面，前轮上方留出轮拱空间。

16 模型单位 = 1 格。车头为 -Z，车体左侧为 +X，向上为 +Y。完整模型宽度含后视镜约 3.67 格，长度约 12.33 格，收拢时天线最高约 4.52 格。这是游戏美术比例。

主要层级：

```
carrier
  chassis / bodywork / driver_cab / engine_cover / crew_cabin
  wheels
    steer_1_left ... steer_4_right
      wheel_1_left ... wheel_4_right
mount_base
turntable
  elevation
    tube_01 ... tube_12
      cover_01 ... cover_12
      rocket_01 ... rocket_12        [仅发射工程]
        flame_01 ... flame_12       [仅展示特效]
      exhaust_01 ... exhaust_12     [仅展示特效]
  ram_left / ram_right
    ram_rod_left / ram_rod_right
```

主体 498 个 cuboid、54 个组。移动炮架时保留层级关系；支撑杆的转动与伸缩由端点位置计算，不能只移动炮管而丢掉支撑轨道。Blockbench 文件采用 4.10 通用格式，位置动画数值以模型单位计。

## 验证范围

已从保存后的 bbmodel 重新读取并渲染贴图、灰模和多视图；检查了 UUID/层级、逐面 UV 边界与像素密度、十二管和八轮数量、底盘在炮架动画中保持不动、单管发射不会带走其他火箭、完整出管距离，以及支撑杆在关键帧之间的接点误差。结果见 `validation.json`。

预览为资产离线渲染，尚未进行 Blockbench GUI 往返保存验证或 Minecraft 实机验证。本次未增加游戏注册、载具控制、弹药伤害或发射网络同步，未构建或替换 jar。

## 预览

- `preview_transport.png` / `preview_deployed.png`：收拢与抬升外观。
- `preview_rear.png`：后部与十二管布局。
- `orthographic.png` / `preview_grey.png`：多视图与灰模。
- `articulation.gif`：抬升、转向、收回。
- `launch_single.gif` / `launch_salvo.gif`：单管与连续发射。
- `launch_storyboard.png`：发射过程定格。
- `destruction.gif` / `destruction_storyboard.png`：被摧毁的动画与过程定格。
- `preview_wreck.png` / `preview_destroyed_burning.png`：熄火残骸与燃烧状态。

## 参考与来源

仅参考公开照片的外部轮廓与部件位置。照片没有打入资源包，也没有作为贴图使用。

- [Vitaly V. Kuzmin，Army2016demo-064，正侧面](https://commons.wikimedia.org/wiki/File:Army2016demo-064.jpg)，CC BY-SA 4.0。
- [Vitaly V. Kuzmin，Army2016demo-066，后侧面](https://commons.wikimedia.org/wiki/File:Army2016demo-066.jpg)，CC BY-SA 4.0。
- [ARMY-2018，抬升姿态参考](https://commons.wikimedia.org/wiki/File:BM-30_Smerch_ARMY-2018.jpg)。图中的独立装填车没有并入本模型。

## 再生成

源码在项目 `art/smerch/`；交付 ZIP 的 `source/` 也包含同样的脚本。需要 Python、NumPy、Pillow。运行 `python source/build.py` 生成到解压目录的 `rebuilt_assets/`；加 `--still` 只生成模型、静态预览与验证结果。随后运行 `python source/build_destruction.py` 生成损毁工程、残骸和预览。它们不修改游戏目录。
