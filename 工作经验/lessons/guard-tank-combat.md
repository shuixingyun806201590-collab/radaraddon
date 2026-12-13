# N90M / Z90M 武器接入与有限 APS

- 任务：[NZ90M-COMBAT](../../docs/ai/tasks/2026-12-13-nz90m-combat.md)；源码与专项验证已完成，完整打包/实机未验。
- 检索：N90M Z90M 管理块 炮塔胶 只转炮管 创造模式不打步兵 玩家VS载具 APS四发 sealed campaign 虚拟化 装填8秒 5.5秒。

## 已确认的约束

1. N90M 原始 core 在炮塔胶区。两个 TAOV 管理块入车体时必须同时移 core、恢复原位装甲，并保留原8个胶区；12-13 后续补了2段锚点胶桥，见第8条。Z90M 原生主武器是 heavy RCWS。武装后的 `localHeading` 仍要读原 WEST core，不能因 kind 不再是 unarmed 就按另一种车朝向。
2. 只有 T72 可以补 reference turret。N90M 使用自己的 CBC 原件；`cannon_mount → cannon_companion → inertiaMass → initialMass` 同一次调用完成。损伤后的已初始化炮塔不得再次重设满血质量。
3. N90M 原件炮耳 x=2、末节炮管 x=-7。已核固定 CBC fireShot 原生 spawn 算式，专用 spawnOffset=9；不照抄旧通用注释。
4. 免电/红石与无限弹药必须分开。封闭发射器只减现有库存；车体核心记录全车总预算，战役单位记录同一逻辑车辆预算。拦截立即同步，扫描结束再次协调，`toVirtual/lost` 释放前快照；修复/重建/存读不能回满。真正新车的新身份可有四发。
5. 炮射后110tick、MG空带160tick、Z90自动炮空箱110tick；成功发射才写冷却，保留自动炮射速。核心实例与船号联合识别；池复用、世界退出、失联、时间倒退必须清运行时或恢复安全冷却。
6. 复用 GroundIfvTargets 的玩家/FriendlySoldier归属和当前敌我复核。每次开火重新判身份及友军弹道；手动让权/停火不关闭 APS。
7. 玩家本人资格与单位所有者资格须分开。生存限定只保护玩家本人；创造模式不能让其已加载所在VS船体、FriendlySoldier和显式登记的AI一起免疫。获取、刷新、每次开火阻线及开火方owner复核都用对应规则；选中敌船内创造乘员不能替整船挡火，真实同主/同队/IFF及无关创造行人仍保护。旧测试曾把创造owner的免疫传播写成预期，本次用户反馈已纠正，历史记录保留。
8. **胶水数量正确不等于炮塔连通。** TAOV单炮companion从其真实leftDirection所指炮座开始，Create再沿facing偏移一格抓壳；先装CBC炮，再检查此锚点与胶区的可达性。T72原件18块壳已连通；N90M原8胶区没碰到锚点，仅抓1块。新增原VMod坐标 `[2,-1,0 → 3,0,2)`、`[2,-1,1 → 3,1,2)` 两窄胶盒后，前轮两种发布NBT抓65块壳；后续发现原胶盒多带车尾四格，收窄后为61块（59上层块+2必要支撑），详见[接续与损伤](guard-tank-damage.md)。炮座、companion、管理/驾驶块及行走部件留在车体；不以扩大整车胶区补救。仅改胶NBT，旧生成车需更新包后重新生成。

## 2026-12-13 后续修复证据

[任务](../../docs/ai/tasks/2026-12-13-ground-creative-turret.md)基线9ee8e095；[目标策略](../../tools/ai/creative_ground_targets_20261213/README.md)235断言、[实际控制器链](../../tools/ai/creative_guard_fire_20261213/README.md)24场景72断言、真实MC/Forge API 8生产类通过；旧目标源码在新用例上行为失败。[T72/N90M胶合图](../../tools/ai/creative_turret_fix_20261213/README.md)通过，旧N90M资源显示只抓1块并失败；生成器复现和非胶NBT逐结构保持通过。上述均非游戏实机；完整Gradle仍因缺8.1.1发行包且下载网络不可达受阻，无新jar/部署结论。

## 证据边界

[证据索引](../../tools/ai/nz90m_ai_20261213/README.md)含原件反查、完整生产行为、原生 MC NBT、35类真实MC/Forge API以及旧版反例。TAOV/CBC/VS缺失运行库和未改兄弟类边界明确，不应将它们表述成实际世界装配或完整reobf通过。

## 12-14 友军 N90M 与据点兵

- /campaign tank status 区分导航、玩家挡路与尚无物理采样。指令回显不证明开始行驶。仅本车乘客从前方车道判断中排除，不能用玩家进入船体包围盒直接判为乘客。
- CBC 5.8.3edited 的物品提示读取嵌套字段，组装后按 BlockEntity.loadStatic 恢复，需要类型 id。手拼子字段会产生空 id，交给 BlockItem.setBlockEntityData 写入完整数据。
- 据点编制按 postGroup 计算，与当前所在扇区、玩家直属名单分离。队包不能登记驻军阵亡。测试、旧包和部署记录见[步坦任务](../../docs/ai/tasks/2026-12-13-urban.md)。

更正 bff6ad86d601 已取消行人停车。副武器检查还会按 SiegeSoldier 类拦截当前 NPC 本身。支援车只对本次已识别目标 UUID 例外，仍须在动作前刷新身份和同阵营路径。

59a804476 攻城步兵漏识支援车先查 TAOV 过滤。仅专用候选复核 campaignToken 和 SoldierPlayers，测试首车遮挡、车主离线与退池。
