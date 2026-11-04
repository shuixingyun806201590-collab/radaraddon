# 垂发弹药与发射器模型拆解

日期：2026-10-15。接续 [导弹/航弹建模参考](munition-modeling.md)，共同坐标、UV、贴图与验收约定沿用主文档；数据见 [垂发样本与 SHA256](vls-modeling-baseline.json)。本页只记录源码/PNG检查，未重建模型、未验证游戏外观。

路径缩写：`J=src/main/java/com/yourname/radaraddon/`，`A=src/main/resources/assets/radaraddon/`，`M=J/bread/client/model/`，`R=J/bread/client/renderer/`。

## 先区分两套垂发

**可放置弹体方块**：`groundmissile_1/2/3`、`groundnuclearcruisemissile` 各有方块与 BE，通过六向 facing 显示弹体。发射创建对应实体，成功后移除原弹体方块。它们不是同一个通用发射筒的装填外观。

**反导发射器**：`groundmissilelauncherhead` 下方两格 `groundmissilelaunchertail`，是一套独立的库存式 APS VLS。头部 BE 有27槽库存，只接受 `ApsFireControl.isAntimissileStack()` 认可的物品；正式物品为 `portableantimissilemissile`，另有名字路径包含 `portableantimissile` 的兼容判断。不把上述四种 groundmissile 当作此发射器通用装填弹。

证据入口：`J/bread/block/Groundmissile1Block.java`、`J/bread/block/entity/GroundmissilelauncherheadBlockEntity.java`、`J/aps/ApsFireControl.java`。这里只说明外观和装载映射，不评审其发射/气动规则。

## 四种弹体的资源映射

### 高爆：groundmissile_1item

- 物品：`A/models/item/groundmissile_1item.json` → `custom/lu_ji_chui_fa_gao_bao_dao_dan_`；方块 `models/block/groundmissile_1.json` 使用同一 custom。
- 飞行实体注册名 **`groundmissiletanshe`，没有数字1**；`R/GroundmissiletansheRenderer.java` → `M/Model陆基垂发高爆导弹实体.java`。
- 实体纹理：`A/textures/entities/lu_ji_chui_fa_gao_bao_dao_dan_shi_ti_.png`。
- Java：41 boxes / 18 parts / 16个零厚度；物品 JSON：41 elements / 16个零厚度。

### 集束：groundmissile_2item

- custom：`lu_ji_chui_fa_ji_shu_dao_dan_`；方块 `groundmissile_2`。
- 实体 `groundmissile_2tanshe` → `R/Groundmissile2tansheRenderer.java` → `M/Model陆基垂发集束导弹实体.java`。
- 实体纹理：`textures/entities/lu_ji_chui_fa_ji_shu_dao_dan_shi_ti_.png`。
- Java：45 boxes / 18 parts / 20个零厚度；JSON：45 elements / 20个零厚度。

### 垂发防空：groundmissile_3item

- **当前中文名是“垂发防空弹”**，但仍沿用 `custom/lu_ji_chui_fa_xun_hang_dao_dan_`。不能根据历史文件名把当前用途写成巡航弹，不能顺手改注册名或资源名。
- 方块 `groundmissile_3`；实体 `groundmissile_3tanshe` → `R/Groundmissile3tansheRenderer.java` → `M/Model陆基垂发巡航导弹实体.java`。
- 实体纹理：`textures/entities/lu_ji_chui_fa_xun_hang_dao_dan_shi_ti_.png`。
- Java：39 boxes / 20 parts / 10个零厚度；JSON：37 elements / 8个零厚度。

### 核巡航：groundnuclearcruisemissileitem

- custom：`lu_ji_chui_fa_xun_hang_he_dao_dan_`；方块 `groundnuclearcruisemissile`；实体 `groundnuclearcruisemissiletanshe`。
- `R/GroundnuclearcruisemissiletansheRenderer.java` **复用同一个 `Model陆基垂发巡航导弹实体`**，换用 `textures/entities/lu_ji_chui_fa_xun_hang_he_dao_dan_shi_ti_.png`。
- 几何声明数量与上一型号相同。两个 custom JSON 解析后的字段内容也完全一致，纹理绑定在各自物品/方块 JSON 中。
- 修改共享 Java 几何会同时影响防空弹和核巡航弹；只改其中一个实体 PNG 不会改变另一个型号的几何。

上述四型 Java纹理定义、实体PNG、方块PNG、物品PNG均为128×128。数量是声明统计，不是GPU绘制次数。

## 几何、姿态与贴图特点

三个独立 Java 模型根分别是 `ground_HE_missile`、`ground_cluster_missile`、`ground_cruise_missile`，根偏移都为 `(0,25,0)`。它们有 `wing1–4`，但 `setupAnim` 均为空，renderer 直接绘制，不调用开翼动画。不能把编辑分组当作动态机构。

防空/核巡航实体比物品多两个薄片：`cube_r2/cube_r3` 的 box `(0,2,-10; 0,4,20)`，部件偏移 Z 为 `+15/-15`，X旋转分别 `-0.3927/+0.3927`。直接拿37元素的物品模型替代39 boxes实体会丢这两片。

四 renderer 都使用 `entityCutout`，依次绕Y转 `yaw−90°`、绕Z转 `90°+pitch`，没有额外scale。根PartPose、子部件旋转和renderer修正应一起保留。弹体方块blockstates支持六向：north不转、east/south/west绕Y转90/180/270，up/down绕X转270/90。不能只测默认方向。

四张实体PNG alpha只有0/255。高爆22个不透明颜色、集束25、防空21、核巡航23；主要共享浅灰白 `#DBE4E6`、灰 `#BAC1C3`、深灰 `#1F2121`，辅以不同的细条带/标记。不能把相似涂装当成同一张纹理。

物品真实 `#0` 指向 `textures/block/`，`particle` 才指向 `textures/item/`。注意高爆 `groundmissile_1item.json` 的 particle 当前引用集束的 item PNG；这是现存绑定，文档不把它当作修改授权。高爆及防空的同名 item/block PNG 字节不同，不能用 item PNG 自动替代实际手持贴图。

## 第五种：反导发射器实际发出的弹

`ApsFireControl` 创建 `PortableantimissilemissiletansheEntity`，因此垂发外观研究还要包括反导弹：

- 物品 `portableantimissilemissile` → `A/models/item/portableantimissilemissile.json` → `custom/fan_dao_dao_dan_`，物品实际纹理64×64。
- `R/PortableantimissilemissiletansheRenderer.java` → `M/Model反导导弹实体.java` + `textures/entities/fan_dao_dao_dan_shi_ti_.png`，实体纹理128×128。
- Java25 boxes / 3 parts / 20个零厚度；JSON25 elements / 20个零厚度。实体PNG11种不透明颜色，灰白配蓝色标记；alpha为0/255。
- renderer同样采用cutout和yaw/pitch校正，不能把它与上述128×128物品贴图的四型混用。

## 头管、尾管与“开盖”边界

- 头：`A/models/block/groundmissilelauncherhead.json` → `custom/dao_dan_chui_zhi_fa_she_qi_.json`：14 elements、64×64贴图。
- 尾：`A/models/block/groundmissilelaunchertail.json` → `custom/dao_dan_chui_zhi_fa_she_qi_wei_bu_.json`：5 elements、128×128贴图。
- 两者是独立静态JSON，`render_type: solid`；不要直接套飞行弹的cutout方案。头部facing仅水平方向。
- 相关blockstate没有open/loaded状态；本轮未发现专用BE renderer或可见在筒弹数量变化、筒盖开合动画路径。库存GUI不是动态装填模型。
- 如果今后要做开盖、可见在筒弹、开翼，需要另立交互/同步与动画任务，不能将新增动画行为写成“原样复刻”。

## 出管与模型变换不可混为一谈

四种弹体发射入口：`J/bread/procedures/Groundmissile1/2/3goProcedure.java`（分别为三个文件）、`Ground_nuclear_cruise_missile_goProcedure.java`。它们用 `RackVsLaunch.resolveAlongFacing()` 将方块朝向及船体变换转换成世界位置/方向；APS发射头用 `resolveVls()`，方向来自船体局部+Y。

`J/munition/VlsFlight.java` 的 `leaveTube()` 在实体创建后沿出管方向再移6格、同步位置并对齐飞行朝向；`unstickIfStalled()` 还存在早期解卡位移。前置出生点也有离开结构的偏移。画面中弹体跳出发射点不能归因于模型缩放/骨骼动画；不得靠改模型原点抵消这些世界位移。

飞行renderer消费的是世界空间实体yaw/pitch，不应再次乘VS船体变换。上述路径说明只用于排查显示，不是对既有弹出、碰撞或气动逻辑的正确性验收。

## 后续重建/验收清单

1. 冻结物品/方块/实体/发射器映射和原PNG，按SHA判断是否仍是本基线。限定 `A` 搜索未找到四型垂发原始 `.bbmodel`，不能据此断言全磁盘不存在。
2. 高爆或集束先做独立样板；防空/核巡航共享模型必须成对验收，保留实体额外两翼。
3. 核查物品栏、手持、六向放置弹体、发射后实体，以及反导头＋两尾管的静态外观；对比翼片反面、纹理条带与原点。
4. 出管全过程、VS侧倾/倒置、资源重载及资源包覆盖需游戏记录；不以静态PNG或源码匹配冒充视觉验证。
5. 本轮未修改任何游戏源码/模型/贴图、未打包部署，也没有给出垂发性能或发射正确性的结论。
