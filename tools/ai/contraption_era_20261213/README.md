# Create / TAOV 移动炮塔 ERA

## 已确认的缺口

`bread.init.BreadPanels` 的 24 种 ERA 都使用 `SingleUsePanel`：一格一次，没有独立计时器、BE 或额外库存。已有 CBC 世界方块回调在成功 `consume(Level, BlockPos)` 后停弹；RPG 世界终端也消费这格、保留命中特效并终止破坏。但 `consume` 只查询真实 `ServerLevel` 的方块。装配后 ERA 已移入 Create 的 `contraption.blocks`，原位置不再有这个方块，因此原消费路径无法作用。

现有 `GroundTurretArmor` 又只查询 T72 的 `GroundGunRegistry`；Guard 的构建流程明确不登记这个旧控制器。其球形装甲代理也没有 ERA 分支。RPG 世界/船体射线同样不读取装配体格子，且 Create 0.5.1.j 的 `AbstractContraptionEntity.isPickable()` 返回 false，不能依赖普通实体命中补上。

## 生产修改

- `ContraptionWeapons` / `WeaponLayout` 在已有弱引用生命周期索引中登记含 ERA 的装配体，包括没有任何武器 BE 的纯 ERA 外壳；沿用装配、读档、失效、移除和卸载清理。
- `WeaponMount` 把已有正反向坐标换算提为包内静态重载。武器与 ERA 共用当前 TAOV 朝向、companion 偏移及 VS 变换，保留“已经位于世界坐标的实体不重复变换”的判断。
- `ContraptionPanels.clip` 是只读碰撞查询：世界线段转到装配体局部坐标，先裁到该结构包围盒，再用已有 `TurretRay` 检查最多 256 个格子和实际碰撞 `VoxelShape`。首个固体是 ERA 才返回 `ContraptionPanelHit`；同一结构中挡在前面的普通装甲、面板间隙、薄面板厚度均参与判定。只查询已由真实装配体生命周期登记的结构，不扫世界实体或加载区块。
- `ContraptionPanelHit` 保留世界命中点、原存储地址及精确装配体/局部格/状态身份。`consume` 在服务器主线程重查这些身份后，将这一格通过 Create 原生 `setBlock` 设为 AIR，清理匹配 BE、使碰撞缓存失效并发送原破块效果。AIR 写进原生保存/拆解所用的 block map；再次处理旧 hit 时不能重复消耗。
- `GroundTurretArmor.tryHitClip` 在旧 registry 空检查之前调用这条 ERA 路径，覆盖 N90M 和玩家装配的 native Create/TAOV 炮塔。普通装甲的跳弹、扣血、模块损伤参数保留。旧球形代理现在跳过 ERA 与 AIR，并在同一 tick 的缓存命中前重查真实格子，防止消耗后的空格仍被当作无限装甲。
- `BreadRpgCollision` 将精确 ERA 接触与世界/VS 船体/其他实体的命中距离比较。Forge 事件确认之前不消费面板。`BreadRpgTerminal` 在原有世界坐标、己方船和一次终端门内，按命中类型消费移动 ERA 或继续走原世界 ERA；沿用已有声光效果。

不新增 mixin 注册。既有 `cbc.MixinAbstractCannonProjectileTurretArmor` 和 `create.MixinContraptionWeapons` 已在当前 `mixins.radaraddon.json` 注册。`SingleUsePanel.java` 与 `TurretRay.java` 在局部检出中补齐为远端原件，本次没有更改它们；`baseline-files.json` 记录精确路径与 blob，避免把补齐依赖误报为功能修改。

## 原生依据

基线为 `9cb522697f991731edfbb631b792a9d679ee3e13`，所有被修改的原文件与所读取依赖都逐 blob 核对。Create 官方代码固定为 [0.5.1.j 对应提交 d39f899](https://github.com/Creators-of-Create/Create/tree/d39f89983a6c36dcacda6635c2094c826703ed49)：

- [AbstractContraptionEntity](https://github.com/Creators-of-Create/Create/blob/d39f89983a6c36dcacda6635c2094c826703ed49/src/main/java/com/simibubi/create/content/contraptions/AbstractContraptionEntity.java)：`toGlobalVector` / `toLocalVector` 使用 anchor 与当前旋转；`setBlock` 写入 `contraption.blocks` 并发送 `ContraptionBlockChangedPacket`；客户端 `handleBlockChange` 更新状态并使模型/碰撞失效。
- [Contraption](https://github.com/Creators-of-Create/Create/blob/d39f89983a6c36dcacda6635c2094c826703ed49/src/main/java/com/simibubi/create/content/contraptions/Contraption.java)：`getContraptionWorld` 提供结构内读图；`writeNBT` 经 `writeBlocksCompound` 读取当前 blocks，拆解也读取当前结构块。消费不另造旁路库存或易丢失的充能缓存。
- `ContraptionBlockEntitySwap` 沿用项目现有方块变化同步；ERA 本身无 BE，但不保留损坏/旧数据形成的残余 BE。

## 回归

```bash
python tools/ai/contraption_era_20261213/check.py --runtime <MC-1.20.1-runtime>
python tools/ai/contraption_era_20261213/check_bridge.py --runtime <MC-1.20.1-runtime>
python tools/ai/contraption_era_20261213/check.py --runtime <MC-1.20.1-runtime> --baseline-entry cbc
python tools/ai/contraption_era_20261213/check.py --runtime <MC-1.20.1-runtime> --baseline-entry rpg
```

前两项应成功，后两项是应失败的行为反例。

当前测试编译并执行完整生产 `ContraptionWeapons`、`WeaponMount`、ERA 碰撞/消费类、`GroundTurretArmor`、`BreadRpgCollision`、`BreadRpgTerminal`、`SingleUsePanel` 和 `TurretRay`。60 项断言覆盖：纯 ERA 登记、CBC 空旧 registry、一次消费/同 tick 第二发、RPG 终端与声光、事件取消/无伤停止、世界方块和近处实体优先、前置装甲遮挡、薄片/间隙、旧 hit 身份竞争、Create 旋转、VS 船坞和已世界坐标、TAOV 同 tick 朝向刷新、控制器/加载状态缺失、原世界 ERA、普通装甲行为和消耗后空格。

使用真实 MC 1.20.1 的 `Vec3`、`AABB`、`VoxelShape`、`BlockHitResult`、NBT 二进制类，以及已核对的 Create 0.5.1.j 正反变换方法体。世界、BE、加载状态、Forge 事件投递、网络发送、特效服务及旧装甲伤害出口为明确的可观察边界；**不是完整 Forge 构建、mixin 应用、真实存读档或实机联机测试**。存读档检查确认当前原生 block map 中只保留 AIR，再结合上面的 Create 保存实现证明不另留复活面板的数据；未声称实际启动游戏读档。

两个反例分别只把 CBC 入口或 RPG 终端替换为远端已核实的原生产文件，保留同一套测试和其他候选代码。两者均编译成功，分别失败于“CBC 空 registry 仍须由 ERA 拦截”和“RPG 终端须被移动 ERA 吸收”；不是由缺文件或编译错误制造失败。

既有完整武器桥回归另外通过 16,287 项断言（3,240 个几何案例）和 18 项视线断言。为新增 ERA 类型给该老测试补充一个类型边界；没有改变其断言。`check_bridge.py` 在临时目录执行原检查，把新证据收于本目录，保留原历史结果。

证据位于 `evidence/`：`current-result.json`、`cbc-result.json`、`rpg-result.json` 与各自日志；`bridge-current/` 为既有桥的本轮复验。

实机需确认：转动炮塔上的 ERA 被 CBC 或便携 RPG 命中时仅消耗实际命中的一格，保留声光；第二发不能再次利用空格；另一客户端、重新进服及拆解后空格保持；普通装甲与世界/VS 车体 ERA 继续按原逻辑工作。
