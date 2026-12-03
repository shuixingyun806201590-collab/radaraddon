# 机载雷达：观测退化与HUD一致性（AR-U1，2026-12-03）

适用：AESA/普通PD/Sapfir，受干扰目标框、失测仍贴真位置、TWS外围目标消失、显示点不中。任务与完整证据见[AR-U1](../../docs/ai/tasks/ar-u1.md)。

## 已证实的代码问题

- 原TrackFile.paint接受jam目标真坐标并续时间；真实c22旧类探针复现首次jam建轨、隐蔽坐标刷新、续TTL、无限恒速四项反例。
- 部分HUD直接跳过jammed敌目标；HMD visorPin又可读取VS实时位置，导致其他地方即使有记忆时间仍会跟着真目标。
- TWS锁定后原光栅统一缩至跟踪小窗，外围未重照；STT空锁又把显示量程压至2km。
- ESM与RF列表共用updatedAtMs，ESM心跳可以使旧目标看似不断更新。
- PPI绘图、GUI点击、墙屏点击曾使用不同圆心/尺寸/扇区；必须复用同一投影及可见性门。

## 不变量

1. 真实世界状态可以用于探测/干扰物理计算，UI框与扫描束失测跟随只能用已观测估计。不得在网络主锁tPos或原始span里绕回隐藏真坐标。
2. lastReliableTick、估计锚tick、observedTick分开；弱样本可小幅纠偏，不能续可靠寿命。强压制不能创建新精确敌点。
3. 记忆160tick，20tick后减速，60tick冻结；客户端用同一积分曲线差值推进，LIVE扫描宽限不代表可以重启运动。未收到新RF列表时最终必须淡出。
4. AESA mixed TWS每3驻留2搜索+1跟踪，单驻留只查询一次。搜索逻辑时钟暂停而不漏bar，宽搜索窗口与当前驻留窗口分别同步。
5. ready来自实际dishBound/feedOk，不能仅检查方块存在；断天线进入无干扰的COAST/FROZEN。扫描周期变化只更新宽限，不续TTL。
6. 当前quality用pd，可靠阈值.55、最低.12；.28可见弱点。原随机pass不自动升成可靠测量；这组是游戏参数。
7. 框、点击、候选排序用同一观测投影。EO/友军/原HMS的独立观测路径不得混成RF全知补点。

## 验证与边界

tools/ai/airborne_reliability_regression中的track/kernel/raster为真实纯生产类；packet为完整主包/FCR生产编解码及真实Scan/SensorField/EW；其余MC边界使用明确fixtures。旧代码负对照须保留。协议380→381，无新增主信道包号。Sapfir自由网格用原生BB通路，原图集字节不改。

不要只增大procGain、给jam随机偏移后仍贴真位置、用全量搜索绕过波束、屏蔽故障日志或仅grep证明修复。离线通过不等于Forge编译、封存、实机或部署；本次后四项均待具备依赖的环境验证。玩家所有漏检是否都由上述问题造成，尚无实机日志可下结论。
