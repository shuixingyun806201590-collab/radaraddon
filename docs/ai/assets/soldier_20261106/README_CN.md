# 灾厄村民士兵 R4 · 持枪动作与维尔巴

按用户 2026-11-06「从灾厄村民改」制作。保留灾厄村民的长脸、大鼻子、原版眉眼、灰皮、躯干和四肢比例，换上原创橄榄绿军装、钢盔、弹袋、背包和深色靴。没有修改原版灾厄村民实体。

![士兵全貌](lineup.png)

[同视角对照](face_compare.png)：左为 R2 军装版（脸/军装像素与当前相同，枪为旧稿），中央为用户否定的上一版，右为原版掠夺者。`before_face_revision/` 只保留返修证据，不是当前交付版本。

## R4 持枪与肩扛动作

AK-47、PKM、SVD 三名士兵新增上臂/前臂关节和侧身姿态，提供低姿端枪、举枪抵肩、换弹、持枪行走；左手在换弹时跟随弹匣。原版脸鼻像素、军装外表像素保持，原 4×12×4 袖子在肘部拆分；这套武装骨架已不是原版的整根刚性手臂，须按交付层级接入。

维尔巴包含独立发射筒、独立导弹外观和肩扛士兵。保留长筒、前下附件、握持组件、侧瞄具和肩托，用低面棱柱和原创像素材质表达；导弹为展开翼片的静态外观。

![维尔巴发射筒与导弹](verba.png)

[肩扛实模](verba_shoulder.png) · [人筒比例侧视](verba_profile.png) · [携行实模](verba_carry.png) · [独立正侧视](verba_side.png) · [灰模](verba_grey.png) · [参考来源](verba_references.json) · [维尔巴动作视频](verba_animations.mp4)

维尔巴提供携行待机、上肩与放下、携行行走三段动作。`aim` 总长 3.6 秒：前 1.2 秒上举、中间 1.2 秒保持、后 1.2 秒放下；三款枪采用同一时长。位移先侧移、再升高，避免长鼻子和筒体/枪托在过渡中相穿。没有制作发射、瞄准锁定或真实操作流程。

用户连续补充人枪比例照片后，撤回初拟的 AK 0.72 / PKM 0.70 / SVD 0.70，以及中途的 0.82/0.86/0.84。当前角色内比例为 AK 0.95 / PKM 0.92 / SVD 0.94；三款枪分别下调抵肩高度、分开掌心接触点。PKM 携行时左手托前部下方，举枪时沿侧方弧线移到参考照片的上方提把位置，另外两款在护木下方支撑。三枪独立资产和中立士兵的 BB/GLB/PNG 与 R3 字节不变，不能把持枪版说成未缩放。旧姿态归档 `before_pose_revision/`，本轮否定稿另存 `before_scale_revision/`。

用户随后给出维尔巴肩扛侧视照片，再次指出人筒比例不对。维尔巴取消原 0.85 缩小，肩扛版为独立模型的 1.0；全筒长 32.3 模型像素，约为带盔士兵静态高度 35.5 像素的 91%。保持后筒伸到肩后，重新调整握持和肩托位置；对照以 `verba_profile.png` 为准，不用透视视角掩盖比例。

[统一侧视尺寸对照](holding_side.png)（左至右 SVD / PKM / AK）与 [实际持枪照片记录](pose_references.json) 用来核对比例和接触点；这是适应 MC 大头、方块手的视觉比例，不是现实尺寸的 1:1 模拟。持枪视角有透视缩短，因此同时交付侧视图。

当前全长 / 带盔人物高约为 AK 57%、PKM 73%、SVD 81%、维尔巴 91%。保持枪托或肩托接触后，再调整手臂，不用改小枪来弥补姿态。用户所给照片中的跪姿、卧姿和动态背带不在本轮动画范围内。


## R3 枪模精修

按用户指定重做 AK-47、PKM、SVD。三款保留不同枪托、护木、弹匣/弹箱与瞄具轮廓，木件为少量连续像素色阶，枪托斜面、开孔与弯弹匣使用实际网格。**上中下依次 AK-47 / PKM / SVD**：

![三款枪](weapons.png)

[正侧视](weapons_side.png) · [灰模](weapons_grey.png) · [同相机旧枪](weapons_before.png) · [外观参考与未证项](weapon_references.json)。旧泛用枪存于 `before_weapon_revision/`。孔洞由几何形成；没有把孔涂黑，也没有复制参考照片纹理。

SVD 新增狙击手和独立姿态，避免瞄具碰灾厄村民长脸；这是第三人称美术展示，未验证第一人称准镜对眼。三枪暂不加枪声、开火、装弹库存或战斗逻辑。

SamNode 使用四顶点面；三角面将第四点重复为第三点，保持同一网格/UV/法线，未用近似大方块代替。原 BB 保留可编辑网格，GLB 输出实际三角形。

## 查看

- [全部动作视频](animations.mp4) / [动图](animations.gif)：三款枪各四段，维尔巴三段，共 15 段。
- [正面](front.png)、[侧面](side.png)、[背面](back.png)、[武器](weapons.png)。这些是交付模型的实际渲染。
- [交互查看器](preview/index.html)：十一个模型（含原版对照）、按角色选择动作、进度条、原色/正常光照/灰模。解压后运行 `python docs/ai/assets/soldier_20261106/start_preview.py`；页面随附 Three.js，可离线查看，不依赖 CDN。不要直接双击 HTML 后把浏览器的本地文件限制当成模型损坏。
- 在 Blockbench 中打开 `.bbmodel` 可编辑方块、逐面 UV、分组和动画。持枪模型默认已摆好端枪姿态；游戏逻辑尚未接入。

| 工程 | 内容 | 几何 |
|---|---|---|
| `soldier_rifle` | AK-47 步枪兵 | 34 cuboid + 18 mesh / 724 三角形 |
| `soldier_lmg` | PKM 机枪手 | 43 cuboid + 16 mesh / 812 三角形 |
| `soldier_sniper` | SVD 狙击手 | 51 cuboid + 16 mesh / 976 三角形 |
| `soldier_verba` | 维尔巴肩扛士兵 | 36 cuboid + 18 mesh / 944 三角形 |
| `soldier_unarmed` | 中立姿态 | 22 cuboid + 0 mesh / 264 三角形 |
| `field_rifle` | AK-47 | 10 cuboid + 18 mesh / 436 三角形 |
| `squad_lmg` | PKM | 19 cuboid + 16 mesh / 524 三角形 |
| `marksman_svd` | SVD | 27 cuboid + 16 mesh / 688 三角形 |
| `verba_launcher` | 维尔巴发射筒 | 12 cuboid + 18 mesh / 656 三角形 |
| `verba_missile` | 独立导弹外观 | 18 mesh / 376 三角形 |

另附 `pillager_reference`：按原版几何和 1.20.1 贴图还原的中立姿态，仅供比例/脸部对照，不接入游戏资源。

每个工程均有 `.bbmodel`、带材质的 `.glb`、独立 256² `.png` 和逐面 UV 表。枪兵各四个 clip，维尔巴士兵三个；以 120 Hz 烘焙关键帧。图集尺寸不是世界像素密度：制服主体约 16 px/格，独立武器小件约 32 px/格，角色内等比缩小后密度相应增加；无照片噪声、PBR 或模糊纹理。

## 灾厄村民依据与改动

实际读取 [IllagerModel 几何源码](https://github.com/mahtomedi/minecraft/blob/main/src/main/java/net/minecraft/client/model/IllagerModel.java)，保留头 8×10×8、鼻 2×4×2、身体 8×12×6、四肢 4×12×4，以及头/鼻/肩/髋原点；详细对应见 [illager_basis.json](illager_basis.json)。这是公开源码几何核对，不冒充已用 1.20.1 jar 实机逐项验证。

长袍改军装，原帽部位改钢盔。**用户否定首版自画脸，R2 改为保留 1.20.1 掠夺者原始头部与鼻子贴图像素**，包括下压眉形、较低的眼位和鼻根色块；每面逐像素对照原图。军装、钢盔、背包与枪械纹理继续为原创。原始 `pillager.png` 与来源/SHA 记录位于 `art/soldier_20261106/reference/`，版权归 Mojang Studios / Microsoft；不把保留的原版像素标作原创。此版本使用独立左右臂，不提供原版抱臂 `arms` 网格。不能直接对本骨架调用未经适配的 `new IllagerModel(...)` 或 `CROSSED` 状态；使用下方资源或自定义 ModelPart 适配器。原版构造器默认隐藏 hat，接入时钢盔须保持可见。

## 接入交接

完整约定见 [rig_contract.json](rig_contract.json)。脚底原点，+Y 向上、-Z 向前，16 模型单位一格。头盔跟 `head/hat`，鼻跟 `head/nose`，包/弹袋跟 `body`。带盔静态高度 35.5/16 格；视觉比例与实体碰撞箱分开处理。

武装版新增 `torso`（0,14,0）承接身体、头和双臂；`right_forearm` / `left_forearm` 是各自上臂的子节点，静态原点分别为（-6,18,0）/（6,18,0）。武器仍是根节点的子节点，其轨道是全局持握变换。不要再叠加躯干旋转，也不能把前臂角度当作世界角度。无武装版保留旧骨架。

`game_resources/assets/radaraddon/` 是**待拷入资源目录的交付包**，本分支没有改 `src/main/resources` 或注册实体：

- `sam_models/` + `textures/sam/`：共 21 份原生资源。三名枪兵各 `_hold`、`_aim`、`_reload`、`_walk`；维尔巴 `_hold`、`_aim`、`_walk`；另有中立士兵、独立三枪、发射筒和导弹。沿用当前渲染器可画整套带枪模型，不需要重画贴图。
- 示例：`SamModels.raw("soldier_rifle_reload", -1, new float[]{elapsedTicks}, poseStack, buffers, light, overlay)`；时间以 tick 传入，内部除 20。循环 hold/walk 由调用者按 48/24 tick 取模。aim 是 72 tick 的上举—保持—放下演示，24–48 tick 为抵肩保持段；reload 为 64 tick，末帧回到持枪。真正状态切换/混合、头部跟踪由接入方处理。
- 艺术前方是 -Z；如果实体 yaw=0 面向游戏 +Z，应由外层应用适合实体 renderer 的 yaw 修正。不要照抄弹药 renderer 的弹轴旋转。脚底原点和整体缩放只应用一次。
- **枪械/维尔巴含网格斜面，原版 cuboid 物品 JSON 已不足以等价表达。** 四个 `models/item/*.json` 为 `builtin/entity` 接入声明；接入方须注册 BEWLR 并调用对应 SamModels 独立武器资源，否则物品不可见。声明与 PNG 不等于已完成物品渲染器。没有注册/修改游戏物品；手持变换仍待实机。
- 预览中的武器是根骨骼的独立轨道。若接入方改成随手部渲染物品，用 `inverse(handWorld) * weaponWorld` 求局部变换，不能同时叠加手骨变换与绝对轨道。角色持枪版已包含枪，勿再画一把物品造成重影。
- 若改用 ModelPart：坐标映射 `(x,24-y,z)`，相对位移 `(dx,-dy,dz)`；旋转按 `S R S`（`S=diag(1,-1,1)`）转换，不能只猜一个角度反号。此图集为逐面 UV，不能不重排 UV 就换成 `texOffs` 盒展开。
- `reload` 是 3.2 秒风格化展示（PKM 为弹箱移出/归位，不演示上盖、弹链或真实装填程序）：0.55 秒抓弹匣，0.6–1.15 秒下移，1.85–2.5 秒插回，3.2 秒回到端枪。预览重复使用同一可动弹匣；扣弹/补弹、换新弹匣、音效及服务器事件不在美术里实现。

## 验证与边界

`validation.json` 检查 11 个实际 BB、GLB 和 PNG：网格封闭/绕序、逐面 UV、父子关系、原版脸鼻 72 面逐像素一致、内嵌贴图；15 个 clip 在 240 Hz 共采样 9231 个姿态。最大握持误差 0.001193 模型像素，BB/GLB 最大矩阵差 0.00015027；10 Hz 共 27396 组枪件与头/鼻的保守包围盒检查。7 个错误注入被捕获。不是全身连续扫掠。

`weapon_validation.json` 额外逐面核对 21 份 SamModels 的位置/UV/法线，528 个制服装备面与 R2 相同（拆袖后的像素重新拼接对照）；保留 PKM/SVD 枪托通孔、提把/托腮垫/瞄具支座连接、可见共面重叠检查和 3 个反例。

`pose_validation.json` 检查导出骨段长度不变、三枪枪托/维尔巴肩托与上臂接触、当前选定人枪比例；10 Hz 共 136980 组武器与头鼻/头盔/背包的保守包围盒检查。另有碰头盔、悬空肩托、恢复被否定的缩小比例共 3 个反例。三款独立枪和中立士兵共 12 个 BB/GLB/PNG 与 R3 字节一致。该比例门是本次美术选择，不是现实武器尺寸标准。

`browser_validation.json` 记录 11 个 GLB、15 段动作的实际加载与控件检查，录制 591 个实际 WebGL 帧，无 JS 错误。视频为 39.4 秒，维尔巴单独片段为 7.4 秒。未进行 Blockbench GUI 往返、Minecraft 无光影运行、真实物品手持、实体 AI 或 Forge 编译。**这是完成的美术样稿与接入资源，不是已注册并可战斗的新实体。** 视觉定稿待用户。

重建：仓库根运行 `python art/soldier_20261106/build.py`，再运行同目录 `validate.py`、`validate_weapons.py`、`validate_poses.py`；需要 Python、NumPy、SciPy、Pillow。Blender 出图脚本为同目录 `render.py`；浏览器脚本 `check_preview.cjs` 使用 Playwright/Chromium。Three.js 的许可证保留在 `preview/vendor/LICENSE-three.txt`。
