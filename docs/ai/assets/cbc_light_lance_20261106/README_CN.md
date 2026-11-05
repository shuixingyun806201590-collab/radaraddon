# CBC 方镜筒光矛 · 工业机械重构版

最新方向：一战/二战工业机械风格、CBC 式方块与像素表现；保留全方体、厚机匣、长直镜筒与冷灰配色。本轮按用户明确的“机匣与炮管之间的散热段”返修，将该段改成一格长的可重复模块，机匣、散热节、直管、炮口分开导出；追加散热片变红及面包原白烟贴图演示。当前仍待用户视觉评价，未接入游戏。

## 结构与风格

窄机匣接到 CBC 原横轴，后部机箱加厚；前方炮管保持统一方截面，镜片收进炮口内部。撤回原来固定的八片横向大散热片；新散热节有连续方内芯、下托梁、纵向鳍片、接实全部鳍片的中部导热桥及两条顶部管路。每节只保留后端一圈连接箍，避免叠放时双箍加厚。方表、拨杆、方框风扇及镜片上下矩形充能条保留。

默认 1 节散热 + 1 节直管，新几何 90 件，全部为 cube。待机炮身实际宽 1.64、长 5.25、高 1.23 格；这是几何尺寸，不是已实现的碰撞/多方块占地。与原底座装配时最高点约 3.21 格；转向与俯仰有更大包络。

## 可拼接资产

- `receiver_module.bbmodel/.obj/.mtl/.png`：机匣及后部机构，51 件；仍围绕 CBC 原转轴。它本身大于一格，不能直接套单方块碰撞。
- `radiator_module.*`：一格长散热节，19 件，局部包络 X=0.01–0.99、Y=0–0.99、Z=0–1。
- `guide_module.*`：一格长方形直管，3 件，与散热节数量独立。
- `muzzle_module.*`：末端镜筒/炮口，17 件，保留内镜与充能动画；前框突出 0.04 格，准星高出模块顶部约 0.01 格。

重复节局部后接口在 Z=1，前接口在 Z=0，沿 -Z 接长。相邻内芯、下托梁及管路端面连续；只平移复制，不缩放几何或拉长 UV。机匣、CBC 原底座和转轴不随数量改变，炮口及演示光束按总模块数同步前移。`modular_layout.json` 记录坐标换算、包络与组合公式。

`modular_comparison.png` 以同一比例展示 1/4/8 节散热，长度分别为 5.25/8.25/12.25 格；这三个数只是样例，不是游戏长度上限。`guide_variants.png` 展示相同两节散热分别配 0/3 节直管。`radiator_detail.png` 展示单节与双节接缝。对应 `assembly_*coolers_*guides.bbmodel` 是带 CBC 参照的装配工程，默认一节版仍是 `light_lance_mounted.bbmodel`。

`modular_animation.gif` 和 `assembly_4coolers_demo.bbmodel` 为四节版转向、调焦、发射和复位演示。各模块统一随炮轴运动；静态重复还检查了 16 节，未声称无限长度或全部俯仰范围已经可用。游戏拼装、热量计算、碰撞和长模型剔除尚未实现。

## 红热与白烟

`thermal_animation.gif` 为四节散热版完整演示，`thermal_preview.png` 对照发射和停火后的状态，`thermal_contact_sheet.png` 展示六个阶段。散热片从冷灰到暗红再到较亮的红热色，停火后逐渐褪回冷灰；机匣、内芯、连接箍和承托梁不跟着变红。只有鳍片的 UV 区域换色，保留像素色阶；前部蓝白光束与后部散热状态分开。

白烟实际读取 `D:/5/libs/mianbaos-modernwarfare-2.4.0b-forge-1.20.1.jar` 的 `mianbaos_modernwarfare:whitetrailsmoke_1`：30 帧、每帧 32×32，保留原 RGBA 纹理，以最近邻采样展示。用户早先 Downloads 中的 2.6.0 文件目前不存在，因此本轮不声称读过该版本。`thermal_fx.json` 记录原 JSON/PNG 路径及 SHA256；`bread_white_smoke_frames.png` 是原帧横向拼图，来源属于面包军火库。

每节顶部两个排气位置交替出烟；出生点随炮的方位/俯仰变换，生成后的烟在世界 +Y 方向上浮，不随炮继续转动。用户认为首轮烟太小、缺乏冲击感，现改为发射期间积起白烟柱，停火后追加两次更大的上冲烟团；四节演示最多同时显示 40 张烟片。普通烟片画布宽 1.2–2.8 格，停火烟片 1.65–3.25 格，寿命 2.3 秒；实际不透明轮廓还受原帧变化影响，不能把画布宽当成实心烟团直径。带模型深度遮挡，循环末尾完全消散。首轮小烟预览保存在 `thermal_small_smoke_before.png`。

`light_lance_heat_warm.png`、`light_lance_heat_hot.png` 和 `light_lance_heat_mask.png` 为独立炮身/部件的材质交接；四节版另有 `assembly_4coolers_heat_warm/hot.png`。`thermal_fx.json` 的升温曲线、烟寿命和频率仅用于视觉演示，不是游戏平衡数值。Blockbench 骨骼关键帧本身不实现热材质和世界空间粒子；接入时应引用面包资源，并实现热状态、颜色/发光和粒子数量预算。

## 用户指定原声

截图中的 `laser_fire_01.wav` 已在本地 `Downloads/laser-sfx-reference/Forts-extracted/laser-verified/` 找到；`laser/`、`laser-checked/`、`laser-verified/` 三份同名文件 SHA256 相同。原文件为 48 kHz、16 bit、双声道，时长约 8.059 秒。未根据截图猜造声音，也未改速、改调或截掉原声。

`light_lance_sound_demo.mp4` 为约 14.979 秒的有声演示：0–3.3 秒瞄准/充能，3.3–11.359 秒播放完整原音频并持续发射，随后停火喷烟/冷却。原 8 秒无声动画保留；有声版延长发射动作，适配原音频。`assembly_4coolers_sound_demo.bbmodel` 为对应延长关键帧的展示工程。

`laser_fire_01.wav` 保留原声；`lance_sound_timeline.wav` 只在原 PCM 前后补静音，MP4 音轨使用 AAC。`sound_timeline.json` 记录来源、哈希、时间点和编解码检查。此轮未另加充能或泄压音源；不能将画面时间对齐/文件可解码称为听感已验收。用户试听待定，游戏声音注册及播放逻辑未实现。

图集 512×512，原创面以约 16 像素/格绘制，方形仪表局部 10×10 像素。铆钉、检修缝和阴影走贴图，方镜框共用投影端面纹理；镜片保持阶梯反光，删除中央圆形亮点。发射态另有方截面粗光柱。

### CBC 风格学习的实际证据

读取普通钢炮管、铸铁炮管、加强钢炮管及其几何父模型与贴图。前两者均为单个 12×16×12 方柱，加强型是 14×16×14 方柱；所读 side/end 贴图均为 16×16。侧面通过纵向深边、中央亮面、有限色阶和块状色差表达金属体积，端面用分层像素表达管口；没有用大量圆柱分面做这些示例。

`cbc_style_reference.png` 为原资源最近邻放大对照，`cbc_style_reference.json` 记录实际几何、路径、尺寸和源文件哈希。新镜筒采用方柱轮廓、原创离散明暗条带和低密度块状色差；方镜框四段共用投影纹理，不给每段单独画一整圈粗亮边。保留散热片几何，是因为其轮廓和真实间隙对当前模型的识别有用。没有将“三个样本的做法”推论为 CBC 全部资源规范。

## CBC 参照与坐标

实际读取 `D:/5/libs/createbigcannons-5.8.3edited.jar` 的 cannon_mount、rotating_mount、carriage_axle JSON 和所用贴图；车轴贴图从 `create-1.20.1-0.5.1.j.jar` 读取。引用资产及每个源文件 SHA256 见 `cbc_reference.json`。这些原 mod 部件用于装配参照，不归本项目原创；后续运行时应继续由 CBC 渲染，不能重复画一套。

通过当前 CBC 类字节码核对：正装 rotating_mount 在底座上移 1 格，车轴上移 2 格；装配方块在底座上方 2 格，炮轴位于该方块中心。这里只展示正装，不涵盖倒挂底座；额外动力传动轴未在美术参照中复建。

- `light_lance_mounted.bbmodel`：含 15 件 CBC 原底座/支架/横轴参照。原点位于底座底面中心，炮轴 `(0,2.5,0)`，前向 `-Z`。
- `light_lance.bbmodel`：仅新炮身，转换成安装方块局部坐标；俯仰中心 `(8,8,8)` 模型单位，即 `(0.5,0.5,0.5)` 格。安装方块应位于底座上方两格。转换是整体平移 `(0.5,-2,0.5)` 格，所有骨骼原点同步；相对动画位移不变。
- `light_lance.obj/.mtl`：同一安装方块局部坐标的静态网格，所有面正确三角化；不是运行时动画实现。
- `light_lance.png`、`light_lance_emissive.png`：色彩图集与能量区域遮罩。发光材质尚须渲染器接入。
- `light_lance_demo.bbmodel/.png`：带演示光束的独立展示工程；光束不进入主炮身模型。
- `light_lance_demo_emissive.png`、`fx_preview_material.json`：演示发光区域及交接参数。`render_lance.py` 在离线预览中对 `demo_` 网格使用全亮和像素化光晕；不是已经实现的 Minecraft 材质，普通 Blockbench 默认视图不自动显示该光晕。

CBC 安装功能仍需注册武器方块、contraption/provider 或对应项目装配适配、渲染及包围盒/交互等。模型几何与轴心适配不等于空手右键已经能够组装；本轮没有添加任何注册、伤害或能量消耗逻辑。

## 动画与预览

`aim`：6 秒循环水平转向/俯仰；`charge`：1.8 秒拨杆调焦与内镜前移 0.08 格，外炮管固定；`fire`：0.6 秒边缘亮条；`cool`：2.6 秒风扇转动与调焦复位；`demonstration`：8 秒完整循环。未发光/收敛状态由关键帧控制。方形梁状光柱常态宽 0.6 格，峰值宽 0.66 格，主模型不含光束。

`preview.png`、`multiview.png`、`weapon_only.png`、`animation.gif` 都直接使用交付模型、贴图和关键帧渲染。`animation_contact_sheet.png` 为 6 个动作阶段；`firing_preview.png` 展示粗光柱。按用户前次要求，演示光柱直径从首版 0.05 格改为 0.6 格（短闪峰值 0.66 格），白芯蓝边、发射时出画，不是实体炮管。未调整游戏伤害，未实现游戏光束渲染。

历史预览保留：`v1_color_rejected.png`（暖色花哨）、`v1_beam_rejected.png`（光束过细）、`v2_scifi_rejected.png`（仍过于科幻）、`v4_telescope_rejected.png`（像望远镜）、`v3_round_rejected.png`（圆镜筒），以及 `v5_fixed_cooler_before.png`（本轮修改前的固定散热段，用户仅否定中段，不能标成整炮被否定）。

## 检查与重建

依次运行 `art/cbc_light_lance_20261106/` 下的 `build_lance.py`、`build_modular.py`、`thermal_preview.py`，再运行 `check_lance.py` 与 `check_modular.py`；命令前缀为 `python -X utf8`。依赖 numpy、Pillow、仓库 compact_laser/phalanx 通用工具及上述 CBC/Create/面包三个明确命名的本地依赖 jar。有声版另运行 `sound_preview.py`，依赖 `imageio_ffmpeg` 和上述本地 WAV。

205 个采样姿态检查原底座固定、循环首尾一致、横轴/机匣、拨杆轴/方座及风扇叶/方轮毂的连接。新炮身对底座/支架、拨杆对散热器、风扇叶对方框进行指定间隙检查；详见 `validation.json`。新资产仅 cube、无中央圆形亮点、UV 范围及局部导出动画一致性均有检查；演示特效另采样 97 姿态。演示俯仰为 0–20°，不能外推至 CBC 全俯仰范围；不是全模型连续扫掠碰撞或受力验证。

`modular_validation.json` 还检查六种组合的接口、鳍片支撑、重复几何/UV、不变的原底座和机匣、独立部件导出、炮口/光束平移，以及 1/4/8 节各 41 个瞄准姿态（共 123 个）。`thermal_fx.json` 记录 80 帧效果检查：循环末端恢复冷态/烟消散，非鳍片材质区域保持不变。

Blockbench GUI、游戏装配、实机渲染尚未验证；未构建或替换 jar。
