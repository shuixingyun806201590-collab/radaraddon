# AI 舵面补装重复刷出（11-08）

- 现象：正式服 spark FbogwVWBFr。无人在线时，单架 jh17（AI 船）上累计 2442 个 `vscontrolcraft:flap_contraption`，每分钟多 36 个（6 个舵面 × 每 200 tick 一轮）。Create 的 `ContraptionHandler → ContraptionCollider.collideEntities` 让每个装配体都和其他所有装配体做碰撞查询（数量平方增长），每 tick 从 36 ms 涨到 110 ms，TPS 掉到 8。
- 根因：`ai/AiContraptions.restore` 判断舵面在不在，要求同类型实体离该行目标点 0.75 格以内。装上以后的襟翼实体不在那个位置，于是每轮都判为缺失，整套重新生成。
- 修法：按类型计数判断。船上该类型的数量 ≥ 蓝图里该类型的行数，就算都在。超出部分只对我们会放的类型去重：每行保留最近的一个，其余 `discard()`。每艘船每次开服最多补 `BUDGET_SETS`（2）整套。
- 验证：javac 对照真实 MC/Forge jar 做了类型检查，`test_campaign_ace` 通过。游戏内待验：日志里出现一次 surplus 清理行，之后实体数稳定。
- 无效试法：无。教训：以“位置相等”判断实体是否存在时，必须有数量上限兜底。
