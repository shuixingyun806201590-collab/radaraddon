# 船上结构部件随船转向出现暗斑：VS 用世界外包盒查船坞光照体积

- 状态：容器真客户端已验（Forge 47.2.0 + Create 0.5.1.j（Flywheel 0.6.11）+ VS 2.3.0-beta.10，软件渲染；探针按着色器实际 uniform 采样，修前复现、修后通过）；用户整合包运行待验
- 适用范围：VS 船上的 Create 结构实体（`CranePartLighter`：机械肢腿段、船上吊机部件）；同样写法、未改：`WingmanContraptionLighter`、`RailCarriageLighter`（各归其会话）
- 检索词：阴影、暗斑、发黑、渐变、转向变黑、光照体积、lightBox、uLightBoxMin、BoxCoord、MixinFlwContraption、transformAabbToWorld、setupModelViewPartial、GL_MIRRORED_REPEAT、FlwLightVolumeFlat、船坞光照
- 来源：[LIMB-3](../../docs/ai/tasks/2026-11-17-limb3-walker.md) 第 19 段（SH-1）；用户 11-18 看 R3f 原地转向视频：“你没看出来有阴影bug吗”

## 事实与根因
- 现象：步行机原地转向时，橙色 / 绿色腿段一面出现从原色到近黑的渐变，位置随转向移动；GL 错误 0（不是 [光盒变大](flywheel-light-volume-grow.md) 那个病）。直走（船没转）时看不出来。
- Create 结构着色器（`create:flywheel/shaders/context/contraption.glsl`）：`BoxCoord = (uModel·v − uLightBoxMin) / uLightBoxSize`，光 = max(顶点光, 体积采样)。体积是部件所在格的 3D 纹理（线性过滤、镜像重复）。
- VS 2.3.0-beta.10 `MixinFlwContraption`：船上结构的 `uModel` 换成“船渲染变换 × 部件”（世界坐标），`lightBox` 重定向成船坞盒子变换到世界后的**轴对齐外包盒**。轴对齐缩放只在船没转时等于真实映射；船一转，采样点落到盒子里别的格子，常是车身方块格（光 0），于是出现暗斑。任何轴对齐盒子都跟不上旋转。
- 视频没细看就交付是本次的失误：交付录像前要逐帧放大看部件着色。

## 修复与无效 / 未采用
- 修复：`client/FlwLightVolumeFlat`：船上部件的光照体积每次填充后（构造、每次移动、每次光照更新）整块改成同一亮度：体积里最亮的格，方块光和天空光各取最大。着色器采到哪个格子都是这个值。`CranePartLighter` 构造时用 `VS2ReflectionHelper.isOfficialShipyardChunk` 判断部件是否在船坞；陆地部件仍逐格照明。Flywheel 的 `lightData` / `markDirty` 用反射取，失败只记一次日志、之后不再处理。
- 未采用：按世界外包盒逐帧重采样纹理（能保留空间明暗）——要和 VS 用的变换、渲染帧同步，复杂；船坞光照本来就只是船自己的光，空间变化价值小。覆盖着色器——影响所有 Create 结构，资源覆盖顺序不确定。只把车身格“膨胀”——厚船体内部仍是 0，大盒子照样采到。

## 下次如何验证
1. 真机跑法 `tools/ai/limb/realgame/README.md`，`LIMB_SCENES=N LIMB_N=4`：`N4 parts lit all the way round the spin` 两条 PASS；`light (SH-1)` 行给出按朝向（每 30°）的最暗采样值（修后全是 15.0）。
2. 回归证据：未改代码跑同一探针，两台四足最暗采样都是 0.0（30°–300° 每个区间都是 0），两条 FAIL；修后 15.0。
3. 交付录像前逐帧放大看部件着色（原地转向、转弯段）。

## 定位入口
`client/FlwLightVolumeFlat`、`crane/rig/CranePartLighter`（构造、`tickLightListener`、`onLightUpdate`、`onLightPacket`）；探针 `LimbGameTest.shProbe`。
