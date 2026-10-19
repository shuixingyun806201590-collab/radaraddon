# 战役岸舰导弹不打、RWR 发射后才报锁（2026-10-19）

状态：源码修复 + 离线守卫通过；**游戏待验**（无 MC classpath，未完整编译）。

## 现象
- 进了岸舰射程、HUD 有 DET，岸舰导弹不发射也看不到弹。
- 一个控制区全是 PAC、另一个全是岸舰。
- 机载 RWR 直到导弹发射后才报被锁。

## 根因（按链路）
1. **区内类型扎堆**：`new Random(seed+id*7919+clock/20)` 相邻种子首个输出相关，控制区与类型耦合（Sim 复现）。岸舰选址失败还一律退成 PAC。
2. **发射点在发射架里**：P-800 生成在 `u.pos.y+dy+1.5`（dy=5），ONIKS_TWIN 结构高 10 格且有碰撞 → 逻辑弹第一步撞自家发射架。
3. **贴海巡航撞海岸**：中段瞄"海面+6"，阵地可在内陆 2500 格 → 越过海岸山体时撞地。
4. **雷达每圈丢航迹**：搜索扇区 130°、周期 200 tick，`lastSeen<80` 每圈有 ~48 tick 不成立；岸舰只认本节点雷达（海岸地形常挡）。
5. **只认区内**：玩家在节点射程内但在控制区多边形外不交战。
6. **RWR**：节点雷达只在自家有弹在飞时才挂 TRACKING；同级照射 merge 保留旧脉冲，20 tick 刷新在 TTL 40 处闪断。

## 修复
`needed`/`pickZone`/`rebalance`（每区 ≥1 PAC + ≥1 岸舰，旧档就地改未布置节点）+ SplitMix 种子；`launchPoint` 在结构顶上；`skim` 前视 500 格、陆上地表 +25；`enemySees` 持航迹时指向目标；`track` 数据链；`inEnvelope`；`lock` 发 TRACK 照射并满 `LOCK_LEAD`=100 tick 才发射；`SensorIlluminateIndex` 同级刷新；`/campaign debug` 火控行。

## 无效/不要
- 不要只调 `asm_range` 或雷达功率：弹在自家发射架上就炸了。
- 不要把锁定提示做成仅 HUD 文字：RWR 走 `SensorIlluminateIndex`（目标船号）与 `RadiatingEmitterIndex` TRACKING。

## 验证
`tools/ai/test_campaign_threat_hud.py`（守卫）、`campaign-tests/CampaignCoreChecks.java`（`skim` 数值，gradle 侧）。游戏：`/campaign debug` 看"岸舰火控"行。
- 后续全线审查与其他根因：[campaign-audit](campaign-audit.md)。
