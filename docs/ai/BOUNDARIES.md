# 重要接口与兼容边界

仅改动相应区域时读；遵守用户已有约束，源码事实优先于旧快照。

## 船坞 / 存档 / 经济
- Registry ID、NBT key、SavedData 和资源路径是存档接口，不能顺手重命名；迁移要有旧存档验证与回退路径。
- 大型玩家船没有人为尺寸上限，不靠加船体限制规避性能问题。
- `FullShipIO.deployKeepItems`、`VS2ShipOps`、蓝图出入库属高风险区域，不做任务外整理。
- 蓝图体素预览 tint/stats 的存量数据改动可能需要重新入库；实际是否需要按本次改动判断。
- 回收站普通玩家可用；操作者、时间、坐标审计约 7 天，对玩家和管理者可见。保留 `appendRecycleAudit`。
- 贸易桥早期经济避免无限增发；货物成功消费后才奖励，港口改名/注销检查所有者或管理员。
- 船操作检查所有权、维度、已加载状态和世界/船坞坐标；清理维度中的船须核验 claim 维度，认不出就不删。

## 飞行 / 射线 / 封存
- 飞行、雷达、传播公式正文保留在 `FlightKernelWork`、`RadarKernelWork`、`PropagationChannelWork`；不移回入口类，不删 Work 类。
- 改方法签名时同步入口 MethodHandle；Work 不引入 Minecraft 类型/内部类。加载端和 SealJar 密钥必须一致，不能把密钥输出到聊天。
- `reobfJar` 后必须成功运行 `sealCores`，发行包应有 f/r/p.dat 且无三个 Work.class；核对命令见环境文件。
- 保留 `WorldShipRayClip` 的分段跳空与 `ShipRayGrid` 粗筛；命中语义变更要验证实体体素，不能只凭空 AABB 判命中。
- CBC / TAOV 自己的炮弹鱼雷在船坞坐标出现可能是 VS 正常行为，禁止借“修坐标”pin/discard。自研弹仅走其专有支持。

## 共享符号 / 外部接口
- 修改 `RadarAddonNetwork`、`ShipYardOps`、`ShipYardSnapshot`、`RecycleBinScreen`、`LaserPodRackScan`、`NukeSpectacleRenderer` 前核对交接占用。
- 不删除他人功能入口：`FCR_MAX_SLOTS`、`appendRecycleAudit`、自有 `FAR_MESH`、`ExistingBlockEntities`；需要改约定时明确影响范围。
- 保留 `MixinArmInteractionPointLock` 的机械臂注册并发保护；不能仅因“不常触发”删除。
- 更细的历史符号仅在追溯时定向搜索 [旧交接](archive/2026-10-12-workflow/AGENTS_HANDOFF.md)，不要每次全文读取。

## 玩家测服冻结线
- `D:/5-hot352` 为旧玩家测试样品，按该目录自身规则操作；本轮未审查其当前状态。
- 原交接要求样品保持协议 352，新内容在 `D:/5`；禁止将主线升协议包复制进样品或整树覆盖它。

## 三包 mods 目录（用户 2026-10-15 定，事故后）
- 三包（海猴、TAOV2 Sea Power、2.3c）的 `mods/` **只由本轮指定的 GPT 组包会话按授权和部署卡写入**，且只放整合线构建、`deploy-log` 记过账的 jar。
- **任何任务卡都不许"临时换包测试再还原"**：2026-10-15 R0 执行者临时换包后用旧备份还原，把刚部署的 `early-warning-1.0.0.jar` 盖回了 `radar-standalone-1.5.5.jar`。
- 分支 jar 要进游戏验证：复制一个独立测试实例（例如 `versions/EW-TEST-<卡号>`，复制海猴整包后只换它的 `mods`），在那里测；测完不碰三包。
- 动三包前后各跑一次 `deploy-log` 的目录检查；发现三包里的 jar 与最新一行 deploy-log 的 SHA 不一致，立刻停手报用户。

## AI 感知公平（用户 2026-10-15 定，PL-004）
- AI 机/船对雷达辐射源的感知只能走玩家同款告警采样（方位、种类、粗距离），受干扰与关机影响；**禁止**直接读辐射源索引或其他服务端全知表做目标选择。违反算阻断。入口是 `ai/AiRwrSense`，守卫是 `check_ai_sense_guard.py`。
- AI 的武器与弹药以蓝图挂架事实为准，不凭空生成。

