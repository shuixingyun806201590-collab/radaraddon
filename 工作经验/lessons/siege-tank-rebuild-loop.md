# 攻城守军 T-72 "建好就删"循环：判"还要不要"和判"建不建"用了两条规则

- 状态：替身测试通过（编译与实机待验）
- 适用范围：`CampaignGroundTanks.stepOwnBuilds`、`GroundCampLedger.buildDone`；PL-016 S5；2026-11-08
- 检索词：坦克 反复建造 建了又删 TAOV 池 create1Block getChunkBlocking ground_ai 攻城守军 stepOwnBuilds
- 现象（11-08 正式服日志 + spark）：
  - 同两辆守军每 0.5 s 建好就被删，197 次 build done、58 次 `stepOwnBuilds:520` 删船；
  - 每删一次，TAOV 池就补一个 1 方块空船，在船坞同步加载区块，TPS 12；
  - 没有 `[GV-5] build failed` 日志，说明判定是 DELETE 而不是 DELETE_RETRY。
- 根因：
  - `buildDone(..., enabled(d))` 用 ground_ai 开关判断"还要不要"；
  - 守军在 ground_ai 0 下也建（`owns()` 里有这条例外），所以每次建完都判 DELETE；
  - DELETE 不计失败、不退避，下一步就重建。
- 修法：
  - 改传 `owns(d, u)`；
  - 建好后被判"不要了"，但平台仍是实体、单位还活着时，也计失败并按 `retryDelay` 退避，日志写明 ground_ai 和是否守军。
- 不变量：开建和收货必须用同一条"要不要"规则。
- 回归：`tools/ai/test_siege_tank_rebuild.py`。还原成 11-08 的代码时，60 s 里建 120 次。
- 未证实：日志里 1085.5 kg 船上 1e7–1e8 N 的 Inducer 刷屏，疑似就是池里补的空船，未验证。
