# 车组逐挂架 GPS：保存位置、原生合同与弹体类别

任务：[战车平台第十阶段](../../docs/ai/tasks/2026-12-01-vehicle-combat-platform.md)。范围固定/高低机/Fleet 适用挂架；离线已验，未部署、实机与独立审查未运行。

## 已核实
- 历史 `isPgWeaponKind` 是任务分类，不是 GPS 硬件能力。kind12 防空垂发已走 SeekerBrain；kind22 核炸弹 tick 只有落体/气动/爆炸。不能仅按该白名单加坐标输入。UMPK 则 `guided=false`、`glide()=true`，需要单独识别。
- BE、仅 block/actor NBT 的构件 BE、无 BE 的复合挂架是三种保存位置。BE 用原 persistent data；构件须更新 block 与 actor 快照、保持独立副本；无 BE 用现有座位配置副本，不能造 BE 或全局船号存档。
- 无 BE 装定的挂点按座位框架保存；GPS 点与维度始终为世界目标。换座位框架、Create 旋转/镜像时只改变挂点地址，目标不能跟车一起转。schema1 迁移 schema2，未来 schema 不覆盖；后来加载的高 revision 副本仍优先。
- Native Fleet 在开盖前序列化弹体。坐标必须在 `requestNative` 的 `arrow.save` 前写入，光在 addFreshEntity 前写只覆盖同步架。GPS scope 精确匹配 level/source；不得搜附近弹体或借全局 PendingPgBind；异常必须 finally 清理。
- 旧雷达缓存须用原 `releaseToBreadGps` 撤销；已有不同 EO 合同不能被默默转换。PBK 缓存私有目标，单改 NBT 不够。Fleet 同步 spawn 也须在缓存旧 `target_ship` 之前交接。
- 发射准备期间服务端 SET/CLEAR 拒绝，组内任一待发同样锁住；客户端显示 S2C locked 只是反馈，不能代替服务端检查。改字段升级 crew16，注册编号不变。

## 额外修复与不要重复的做法
- 重型挂架进入构件通用 `RackMunitionLaunch` 时原先按共享 kind 创建其他弹体，型号与制导能力会错。提取原 `HeavyBombDrop.create` 共用真实工厂和初始化，构件仍走原 admission/成功后扣件；出生点按型号 rackMid/rackHeight。
- 不要把未知/损坏的显式 GPS 当作“没有装定”而继续吃旧锁；维度不匹配、非有限数、缺坐标拒绝。明确 (0,0,0) 有效，清除移除两组旧键和标记。
- 测试不能以“request 成功”算实际发射；保留 PENDING/FIRED/REJECTED 与原库存判断。不能把 serializer 替身的对象引用当深拷贝，本轮 Fleet 框架明确重建实体并复制 NBT；另有真实 MC 压缩 NBT 验证。
- Windows 旧规则脚本受 javac 默认编码与 Python GBK 解码影响，须 UTF-8 环境。测试用简化 Entity/ServerPlayer 时不能夹入按真实继承关系编译的 class；本轮 VerifyError 通过统一编译边界解决，不能为其修改生产逻辑。

## 验证入口和界限
`test_crew_rack_gps.py`、`test_crew_rack_gps_store.py`、`test_crew_fleet_gps.py`、`test_crew_rack_gps_data.py`、`test_crew_heavy_rack.py`、`test_crew_quad_authority.py`，以及原 fixed/native/Fleet/rules 回归。记录具体数量、边界和故障注入于任务卡与交付证据。

未运行真实 Minecraft/VS/双人操控、动画与长时存读；尚不能宣称全战车武器、所有传感器、战斗反馈或整体平台完成。
