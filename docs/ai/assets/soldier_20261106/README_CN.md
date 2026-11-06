# 灾厄村民士兵 · 军装、枪械与动画

按用户 2026-11-06「从灾厄村民改」制作。保留灾厄村民的长脸、大鼻子、原版眉眼、灰皮、躯干和四肢比例，换上原创橄榄绿军装、钢盔、弹袋、背包和深色靴。没有修改原版灾厄村民实体。

![士兵全貌](lineup.png)

[同视角对照](face_compare.png)：左为 R2 军装版（脸/军装与 R3 相同，枪为旧稿），中央为用户否定的上一版，右为原版掠夺者。`before_face_revision/` 只保留返修证据，不是当前交付版本。


## R3 枪模精修

按用户指定重做 AK-47、PKM、SVD。三款保留不同枪托、护木、弹匣/弹箱与瞄具轮廓，木件为少量连续像素色阶，枪托斜面、开孔与弯弹匣使用实际网格。**上中下依次 AK-47 / PKM / SVD**：

![三款枪](weapons.png)

[正侧视](weapons_side.png) · [灰模](weapons_grey.png) · [同相机旧枪](weapons_before.png) · [外观参考与未证项](weapon_references.json)。旧泛用枪存于 `before_weapon_revision/`。孔洞由几何形成；没有把孔涂黑，也没有复制参考照片纹理。

SVD 新增狙击手和独立姿态，避免瞄具碰灾厄村民长脸；这是第三人称美术展示，未验证第一人称准镜对眼。三枪暂不加枪声、开火、装弹库存或战斗逻辑。

SamNode 使用四顶点面；三角面将第四点重复为第三点，保持同一网格/UV/法线，未用近似大方块代替。原 BB 保留可编辑网格，GLB 输出实际三角形。

## 查看

- [四种动作视频](animations.mp4) / [动图](animations.gif)：端枪、举枪瞄准、换弹、持枪行走。
- [正面](front.png)、[侧面](side.png)、[背面](back.png)、[武器](weapons.png)。这些是交付模型的实际渲染。
- [交互查看器](preview/index.html)：八个模型（含原版对照）、四种动作、进度条、原色/正常光照/灰模。解压后运行 `python docs/ai/assets/soldier_20261106/start_preview.py`；页面随附 Three.js，可离线查看，不依赖 CDN。不要直接双击 HTML 后把浏览器的本地文件限制当成模型损坏。
- 在 Blockbench 中打开 `.bbmodel` 可编辑方块、逐面 UV、分组和动画。持枪模型默认已摆好端枪姿态；游戏逻辑尚未接入。

| 工程 | 内容 | 几何 |
|---|---|---|
| `soldier_rifle` | AK-47 步枪兵 | 32 cuboid + 18 mesh / 700 三角形 |
| `soldier_lmg` | PKM 机枪手 | 41 cuboid + 16 mesh / 788 三角形 |
| `soldier_sniper` | SVD 狙击手 | 49 cuboid + 16 mesh / 952 三角形 |
| `soldier_unarmed` | 中立姿态 | 22 cuboid + 0 mesh / 264 三角形 |
| `field_rifle` | AK-47 | 10 cuboid + 18 mesh / 436 三角形 |
| `squad_lmg` | PKM | 19 cuboid + 16 mesh / 524 三角形 |
| `marksman_svd` | SVD | 27 cuboid + 16 mesh / 688 三角形 |

另附 `pillager_reference`：按原版几何和 1.20.1 贴图还原的中立姿态，仅供比例/脸部对照，不接入游戏资源。

每个工程均有 `.bbmodel`、带材质的 `.glb`、独立 256² `.png` 和逐面 UV 表。动画工程含四个 clip。图集尺寸不是世界像素密度：制服主体约 16 px/格，小枪件约 32 px/格；无照片噪声、PBR 或模糊纹理。

## 灾厄村民依据与改动

实际读取 [IllagerModel 几何源码](https://github.com/mahtomedi/minecraft/blob/main/src/main/java/net/minecraft/client/model/IllagerModel.java)，保留头 8×10×8、鼻 2×4×2、身体 8×12×6、四肢 4×12×4，以及头/鼻/肩/髋原点；详细对应见 [illager_basis.json](illager_basis.json)。这是公开源码几何核对，不冒充已用 1.20.1 jar 实机逐项验证。

长袍改军装，原帽部位改钢盔。**用户否定首版自画脸，R2 改为保留 1.20.1 掠夺者原始头部与鼻子贴图像素**，包括下压眉形、较低的眼位和鼻根色块；每面逐像素对照原图。军装、钢盔、背包与枪械纹理继续为原创。原始 `pillager.png` 与来源/SHA 记录位于 `art/soldier_20261106/reference/`，版权归 Mojang Studios / Microsoft；不把保留的原版像素标作原创。此版本使用独立左右臂，不提供原版抱臂 `arms` 网格。不能直接对本骨架调用未经适配的 `new IllagerModel(...)` 或 `CROSSED` 状态；使用下方资源或自定义 ModelPart 适配器。原版构造器默认隐藏 hat，接入时钢盔须保持可见。

## 接入交接

完整约定见 [rig_contract.json](rig_contract.json)。脚底原点，+Y 向上、-Z 向前，16 模型单位一格。头盔跟 `head/hat`，鼻跟 `head/nose`，包/弹袋跟 `body`。带盔静态高度 35.5/16 格；视觉比例与实体碰撞箱分开处理。

`game_resources/assets/radaraddon/` 是**待拷入资源目录的交付包**，本分支没有改 `src/main/resources` 或注册实体：

- `sam_models/` + `textures/sam/`：已读当前 `SamModels`、`SamNode`、`SamTrack` 后输出原生格式。步枪兵、机枪手与狙击手各有 `_hold`、`_aim`、`_reload`、`_walk` 四个资源 ID，另有中立士兵/独立三枪。沿用当前渲染器可画整套带枪模型，不需要重画贴图。
- 示例：`SamModels.raw("soldier_rifle_reload", -1, new float[]{elapsedTicks}, poseStack, buffers, light, overlay)`；时间以 tick 传入，内部除 20。循环 hold/walk 由调用者按 48/24 tick 取模，aim/reload 一次播放后保持；真正姿态间混合、头部跟踪由接入方处理。
- 艺术前方是 -Z；如果实体 yaw=0 面向游戏 +Z，应由外层应用适合实体 renderer 的 yaw 修正。不要照抄弹药 renderer 的弹轴旋转。脚底原点和整体缩放只应用一次。
- **R3 枪械含网格斜面，原版 cuboid 物品 JSON 已不足以等价表达。** 三个 `models/item/*.json` 改为 `builtin/entity` 接入声明；接入方须注册 BEWLR 并调用对应 SamModels 独立枪资源，否则物品不可见。声明与 PNG 不等于已完成物品渲染器。没有注册/修改游戏物品；手持变换仍待实机。
- 预览中的武器是根骨骼的独立轨道。若接入方改成随手部渲染物品，用 `inverse(handWorld) * weaponWorld` 求局部变换，不能同时叠加手骨变换与绝对轨道。角色持枪版已包含枪，勿再画一把物品造成重影。
- 若改用 ModelPart：坐标映射 `(x,24-y,z)`，相对位移 `(dx,-dy,dz)`；旋转按 `S R S`（`S=diag(1,-1,1)`）转换，不能只猜一个角度反号。此图集为逐面 UV，不能不重排 UV 就换成 `texOffs` 盒展开。
- `reload` 是 3.2 秒风格化展示（PKM 为弹箱移出/归位，不演示上盖、弹链或真实装填程序）：0.55 秒抓弹匣，0.6–1.15 秒下移，1.85–2.5 秒插回，3.2 秒回到端枪。预览重复使用同一可动弹匣；扣弹/补弹、换新弹匣、音效及服务器事件不在美术里实现。

## 验证与边界

`validation.json` 检查实际 BB、GLB 和 PNG：网格封闭/绕序、逐面 UV、父子关系、原版脸鼻 60 面逐像素一致、内嵌贴图、12 个 clip 共 1776 个姿态、握枪误差和循环首尾。10 Hz 共 21624 组枪件与头/鼻的保守包围盒检查；6 个错误注入被捕获。不是全身连续扫掠。

`weapon_validation.json` 额外逐面核对 16 份 SamModels 的位置/UV/法线，396 个制服装备面与 R2 相同，PKM/SVD 枪托实际通孔、提把/托腮垫/瞄具支座连接，三枪木托/护木/瞄具支座的共面重叠检查，以及填死孔洞/重复共面枪托的三个反例。中立士兵 BB/GLB/PNG 的 SHA256 与 R2 相同。

`browser_validation.json` 记录浏览器实际加载、控件与动画帧。未进行 Blockbench GUI 往返、Minecraft 无光影运行、真实物品手持、实体 AI 或 Forge 编译。**这是完成的美术样稿与接入资源，不是已注册并可战斗的新实体。** 视觉定稿待用户。

重建：仓库根运行 `python art/soldier_20261106/build.py`，再运行 `python art/soldier_20261106/validate.py` 和 `python art/soldier_20261106/validate_weapons.py`；需要 Python、NumPy、SciPy、Pillow。Blender 出图脚本为同目录 `render.py`；浏览器脚本 `check_preview.cjs` 使用 Playwright/Chromium。Three.js 的许可证保留在 `preview/vendor/LICENSE-three.txt`。
