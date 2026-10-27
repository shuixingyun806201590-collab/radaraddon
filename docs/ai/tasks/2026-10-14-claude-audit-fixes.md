# 2026-10-14 Claude 全库审查修复（分支 claude/audit-fixes-1）

状态：**编译待验、运行待验**。未构建、未部署。合并前须本机 `compileJava --offline` + `reobfJar --offline`。

## 协议
- 主通道注册了 257 个包，Forge 判别号只留低 8 位：`PeekCamRequestPacket`(256) 覆盖 `SetGuidanceModePacket`(0)，雷达界面制导模式按钮失效。
- 已迁到 `ExtNetwork`；主通道超过 256 直接抛异常。**main 353→354，ext 1→2**，双端同 jar 全退再进。

## 已修（按模块）
- 网络 C2S：RTS 空袭视角传送外挂（服务端记返回点，`AirStrikeRtsSession`）；FCR 远程发射、AI 炮击方块任意实体/NaN、航母 ADJUST_AMMO 刷弹与 RTS 任意航母、远程锁船；14 个传感器/发射器包补距离或菜单校验；跟飞相机任意坐标挂票；手动改舵只认本人会话；`ShipLodOccupancy`/`AiSchematicMesh` 解码长度上限；面包 2 个按钮包权限。
- 船坞：设计局复制满载船/1 券标价/自购分成；船体保险与保管记录、出库船绑定（新增保单 NBT `src`/`live`，旧保单拒赔）；蓝图上传 NBT 记账上限 256MB；港口报价 int 溢出；审查先验权限再快照；认领与自动回收同口径；删船失败不再写备份复制；/myship 关闭开关覆盖设计局/上传/回收站；船坞自动回收改为只遍历已加载区块已有 BE；配方重复行。
- 弹药库/挂架：槽位 >127 存档损坏（新增 `BigCount`）；漏斗插入进隐藏库存（能力改指弹药区库存，旧残留首 tick 并入）；挂架装填换方块丢频道/模式/坐标（`RackStateSwap`）；坐标指示器只写面包挂架与导引头；33 个面包程序补 `setChanged`；运动追踪器每 tick 6.9 万次循环与整包同步；AI 炮击方块客户端状态不刷新。
- 锁定模式键名错字 `锁定模弍`：值为 false 的 6 处改正。**值为 true 的 5 处（AI 导弹路径）未动，待用户决定**：改正会让面包锁定导引与 radaraddon 导引同时生效。
- 航母/竞技场/僚机/AI：赛前背包快照落盘（断线/关服不再丢物品）；投弹强加载改自有票（不落盘）；静态会话/房间/控制器关服清理；僚机吊舱站台索引关界面/下线/拆站清理；幽灵僚机接触点；PVP AI 偏航改为航向误差+角速度阻尼（**手感待实机调**）；换存档 gameTime 回退导致缓存永久有效。
- 破坏服务：无包围盒的船超时 100 次后放弃该船域；单个任务异常隔离不再反复崩服；未知 schema 原样回存；射线按能量上界提前截止（`tools/ai/test_weapon_destruction.py` 改前改后输出一致，3133 断言通过）；AP 碎裂独立事件号。
- VS2：`wake` 不再解冻手动冻结/非法隔离/活动与竞技场冻结的船（新增外部静态锁）；物理线程施力只排队，服务端 tick 唤醒；`setStatic` 等反射按类缓存；单人客户端/服务端 ShipWorld Method 互相毒化；`visibleChunkMap` 反射改 SRG+结构匹配（`LoadedChunkScan`）；`MixinExplosionWeakFire` 补 SRG 名 `m_6617_`（**未对照映射表核实**）；航母打击兜底扫描。
- 客户端：`ImmediateMeshGuard` 每帧 new BufferBuilder 漏堆外内存（改复用，仅异常路径新建）；RenderTick 里 `tickCount % N` 每帧发包；断线后 RTS/俯视/指示器视角劫持；蘑菇云跨维/跨档不过期且关雾；7 个按坐标缓存断线清理；标签改自有批次；blend 泄漏；跟飞心跳 20→4 包/秒。

## 验证
- 162 个改动文件 javac 解析 0 错误；改前/改后整批 javac 对比，项目内部类型/方法无新增错误（MC/Forge 类型缺失，无法检查原版 API 调用）。
- 破坏服务 Java 回归脚本通过。其余均未运行。

## 未修 / 待决
- 锁定模式 true 写入 5 处（见上）。
- `PeekCamImagePacket`/`NewsImagePacket` 上限 96KB：若 Forge 47 未放宽 C2S 32767 字节限制会踢人，待核。
- 弹药库界面数量 >127 仍走原版槽位同步（字节），显示会错。
- `MissileGuidanceIntegration` 实体 ID 匹配永不命中（死代码）；修好会激活每发 1.2 万次 `getBlockEntity`，未动。
- CBC 在 mods.toml 标可选，但实体直接继承 CBC 类，实为硬依赖。
- VS 2.4 GTPA 按维度共享却当每船 applier 用（账本记错船）；船坞 FORCED 票泄漏；`MixinEntityShipCollisionUnloadedFreeze` 无条件放行；多处第三方 Mixin 硬引用本模组类。
- 其余渲染器 blend 未复位（CannonScope/CarrierVisual/CarrierMocapStudio）。
