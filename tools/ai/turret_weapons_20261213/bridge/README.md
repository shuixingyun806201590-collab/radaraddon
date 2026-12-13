# TAOV / Create 武器公共桥交接

## 范围与冻结点

执行：`/root/turret_chain_audit`。基线：`863789e6b86a354ce432184222c224ae12f94d29`。本目录及公共桥源码已完成本轮实现和自检，交 root 安排未参与实现的独立审查。未提交远端，未制作或部署运行 jar。

生产文件清单和 SHA-256 在 `files.json`。独立审查返修后共 19 个公共桥类、6 个 Mixin、新增6条Mixin配置。HMG、APS、UR77、RCWS内部和AI文件由其他owner负责。

`src/main/resources/mixins.radaraddon.json` 在稀疏树中显示为 untracked，但远端已有；其原始 **Git blob 为 `a5c77115f99f7ab50853cb91c2f82beee6f62d67`**。不可将其当作原仓库的新配置文件。仅在common列表加4项、client列表加2项；Create仅客户端存在的`handleBlockChange`不得成为common强制注入目标。

以下读取用文件已经恢复为精确基线字节，不属于修改交付：

| 路径（src/main/java/com/yourname/radaraddon 下） | 原 Git blob |
| --- | --- |
| compat/create/RadarCreateMovement.java | 5ac22fe1a340dc55a1551df5c0bc8ce2d6ff48c3 |
| vs2/VS2ReflectionHelper.java | eb68037f37c9faeb70f608bfb7745e102761fe3c |
| vs2/VsPhysics.java | c0c27b64c1e8d0724235022849329ae05a67bdd3 |

运动必要检查由独立 `WeaponSetup` 注册，未改共享 `RadarAddonMod.java` 或 `RadarCreateMovement.java`。

## 真实链路与针对性修复

1. CBC 装配自己的 `PitchOrientedContraptionEntity`。TAOV companion 另行以 `BearingContraption` 收集胶块，产生另一份 `CannonCompanionContraptionEntity`。武器属于后者，不能通过 CBC 炮膛实体猜地址。
2. TAOV 子类不调用 `tickActors`，Create 不自动为普通捕获 BE 跑 world ticker。公共桥在 ACE 的真实 tick 末尾，只运行注册设备，每格每游戏 tick 至多一次。普通能源 BE 可按真实 NBT 恢复读取能力，但从不加入 tick。
3. Create 服务端读块列表不重建普通 BE；保存只写 `StructureBlockInfo.nbt`。桥恢复一次同类型 BE，缓存于真实 `presentBlockEntities`，将变更完整回写 info。BE 保持 **local 坐标**；`mount.original()` 是 `anchor + local`。对现有 Level/Pos 方法的 scope 使用 original。嵌套调用及异常出口恢复原 scope。
4. 原 Create 点击包只有 entityId，且在回退前用实体原点做粗距离拒绝，可能拒绝船坞中的载体。客户端仍用原生 Create 与已安装 VS 的完整射线结果；仅在原生 send 位置，将支持的武器点击替换成自有 UUID/local/localHit 包，原包不再发送。服务端重验当前实体、UUID、同 Level、轮廓点、实际世界 reach、结构遮挡、地形和全部船体；缺世界/船坞列拒绝。无 UUID 的原生服务器回退不会直接操作新武器。
5. TAOV 只在客户端从 CBC 更新 angle/yawOffset；渲染还额外包含单炮 left 和 yawOffset，正逆/碰撞原方法却没有。桥从已加载且确实 attached 的控制器链刷新服务端角度，并让 anchor、正逆旋转、collision rotation 与原生 render 一致。原 `makeStructureTransform` 已经加 left，所以改为 raw entity position 加一次 left，仍用原零旋转拆回。
6. 已核对实际 Create `ContraptionMatrices`：世界矩阵取 `entity.getX/Y/Z`，模型矩阵调用原生 `applyLocalTransforms`，不读 `getAnchorVec`。因此新增 anchor 偏移不会让视觉重复平移。
7. `getShipManagingPos` 可能返回未加载的 ShipData。桥记录所见母船 ID，并要求同 ID 的 `getLoadedShipById(level,id)` 存在；丢失/换船时停止工作，不借旧锚点下另一艘船。索引按 Level 隔离，弱键/弱引用避免保留整档世界；卸载明确清理。
8. UR77 FRONT 可通过 `WeaponDevice.interactionRoot` 交互到同结构 BACK；前格保持无 BE、无库存、无 tick。校验仍使用实际点击前格和 localHit，之后仅在 BACK scope 执行。无 BE 部件的状态由 Create 原生 state-only 包更新。

### 库存真相源

完整阅读了 Create 0.5.1.j 的 MountedStorage/Manager。原 HMG 没有 item handler，APS 的普通 InvWrapper 且 ID 非 chest/barrel 默认也不被接收；不能仅凭“是容器”假定它们已挂入 Storage。

公共桥在 native `MountedStorage.canUseAsStorage` 精确排除支持设备，防其他能力附加模组产生双库存。对已保存的旧条目，先把其 handler 作为权威迁到同一 live BE，逐槽检查实际接收结果，再删除旧条目并重建原生共享 handler。槽数不符、setter 抛错或静默限量都会保留源、回滚目标、禁止该格运行和落脏 NBT，记录完整堆栈。普通非设备的 Create storage 不改。

Create `removeBlocksFromWorld` 在 AIR/WATER 替换前先 `world.removeBlockEntity`，且使用 MOVE_BY_PISTON/SUPPRESS_DROPS 等 flags。原 HMG onRemove 因此不再找到原 BE，不需要改正常玩家拆枪掉物逻辑。

## 对接 API

- `WeaponAddress(entityId, entityUuid, local)`：entityId 只是查找提示，UUID 必须一致。
- `ContraptionWeapons.at` 只返回真实设备 BE；`interactionAt` 可解析无 BE 部件的精确同结构交互根。
- `byBE` 识别实际缓存/渲染对象，不因 renderer 临时设置 VirtualRenderWorld 而误认宿主。
- `run/call` 执行 scope；`state/blockEntity/setState/members` 只在该结构内读写。原世界路径保留。
- `changed` 只标脏；tick、交互末尾、保存、拆卸前统一保存。原生 BE.setChanged 仅对已绑定对象拦截，避免把 local 当真实世界坐标去 dirty chunk。
- `sync(mount,player)` 先完整状态/NBT，同 Level，然后设备再开菜单。
- `all(level)` 只枚举已登记且含设备的载体，不扫描整个世界实体。
- `WeaponMount.point` 输入绝对搭建坐标，`localPoint` 输入结构 local；方向和逆变换使用同一实时 frame。
- `WeaponSetup` 注册 HMG、车辆 APS、MG RCWS、UR77。旧空 NBT 的准入完全由各 adapter 明确白名单决定，公共桥不补弹。
- 独立通道 `radaraddon:contraption_weapons`，协议 **2**；包 0 为 S2C 完整格快照，包 1 为 C2S 已验证点击。原主通道没有加包。

## 可复现验证

在仓库根目录执行：

```bash
python3 tools/ai/turret_weapons_20261213/bridge/check.py --runtime /workspace/scratch/6437c2debb1a/weather-vis3-runtime
```

结果：

- 核心 8 组行为场景、**16287 条断言**通过。
- **3240 组**轴向、left、单/多炮、angle、yawOffset、VS 外层旋转/平移/缩放组合，使用完整生产 pose/mount 与实际 MC Vec3/BlockPos/NBT、JOML 运算通过。
- Create 的 `VecHelper.rotate`、ACE 正逆方法体直接从带 Git blob 校验的官方源码抽取；独立 JOML 渲染矩阵作为对照。旧 TAOV frame 在其中 **2700 组**复现偏差。
- 实际 `WeaponSight` 额外 **18 条断言**通过，使用真实 Minecraft VoxelShape/closestPointTo/clip/BlockGetter DDA，覆盖轮廓外/空洞、远距、旁观、跨世界、同结构墙体/邻格越界形状、未加载世界列、未就绪船坞、母船挡板以及未加载/换船身份拒绝。
- 一次恢复、unique tick、嵌套 scope/异常清理、UUID/跨档拒绝、client 同实例更新、generic battery 只存不 tick、库存迁移/错误回滚/静默槽位限量拒绝、无 BE FRONT 别名与状态同步均在完整生产桥方法中执行。
- `evidence/behavior.log` 中的 3 个 ERROR 是刻意注入的 setter 失败、槽数不符、静默限量测试；堆栈保留，断言确认没有丢弹或提交错误 NBT。

### 验证边界

这不是运行 Minecraft 服务器。World、BE 工厂、MountedStorage 容器、发包服务是明确测试边界；真实 Create/CBC/TAOV/VS 二进制和 Mixin 实际应用没有在本地执行。统一真实 MC 1.20.1 / Forge API 编译由 APS agent 负责，结果在相邻 `api/evidence`。

尚需整合原包验证：单/多炮及不同朝向、船上移动、实际粘合捕获、右键到服务器、HMG 座位/GUI 与 APS 模型、弹药/FE 消耗后存档重载及拆装、UR77 两格与 SavedData、专服客户同步。没有把官方 CBC 5.8.3 源码当作用户 edited jar 实测。

## 上游证据固定版本

- Create 0.5.1.j：`Creators-of-Create/Create@d39f89983a6c36dcacda6635c2094c826703ed49`；本目录 `reference/` 保存实际 ACE、VecHelper、ContraptionMatrices 字节和来源。
- CBC 官方 5.8.3：`Cannoneers-of-Create/CreateBigCannons@ee4b636780aaf4d28478f9b6580c9d3eaa4dfaea`。
- 用户既有 TAOV 0.7.21 反编译：`radaraddon/research/taov-controlcraft-ai-20261025@36b8bfeab652ae9c6427ce4d2d2d989962125d71` 下 cannon_companion 及 MixinCannonMountBlockEntity。它说明历史用户 jar，不推断当前 edited 原包相同。
- 更完整的只读原始链路资料仍在工作区 `/workspace/scratch/b77c4cd2036e/turret-chain-reference`，无需推入生产源。

