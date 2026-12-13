# 摩托化火炮支援交付与验证

用户要求：使用战术电台的小口径 HE，一轮、80m 误差；所有摩托化班组全服同时仅一次，普通 AI 班组不具备此能力。

## 实际接线

- `SiegeInfantry.spawn` 按真实订单类型设置 `SoldierSquad.motorized`；`SiegeGroup.sighted` 将既有目视敌人观察交给服务端协调器。独立测试班与正式攻城班走同一条生成/观察路径。
- 复用电台 `MiluStrikeCatalog` 和 `MiluStrikeOps.fireCannon`：小口径 CBC HE，一轮 5 发，600 tick 等待、8 tick 轮内间隔、半径 80m 的均匀圆盘散布，呼叫时目标点固定。沿用电台 80–2500m 距离限制。
- `MotorArtilleryData` 由服务器 overworld 持有，全服/跨维度共用一名额；等待、逐发生成和全部已发原生弹都占位。新任务无排队、不借玩家订单、不收费。
- 清理班组或来源消失时停止未发部分；创建失败不消耗弹数，最迟首发时刻之后 15 秒停止重试，已发炮弹继续占位。无改动原生弹的物理/寿命，无 discard/pin 兜底，无新增地形强制加载。
- 原生弹终结回执归还名额。卸载仍保存 UUID/维度/区块；重新加载后继续追踪。过时记录仅在实体区块读取完成且正在 ticking、连续两次缺失后清理。维度更换先接新实例再离开旧实例时按实例身份交接。
- 新增独立 `radaraddon_motor_artillery` SavedData schema 1 和原生弹 `radaraddon_motor_artillery_mission` UUID 标签；旧存档没有该文件时正常空闲。重启取消未发部分，已发记录保留。使用既有 `CampaignSource` 士兵 long 来源码；无注册 ID/网络协议变更。

## 验证证据与边界

| 检查 | 结果/范围 | 不能替代 |
|---|---|---|
| `test_behavior.py` | 12 份真实生产源，14 场景/8186断言；参数、散布、单名额、异常、终结、卸载、重载、HIDDEN、维度交接、玩家电台均通过 | 引擎/CBC/名册/库存等为显式边界替身；NBT 为内存往返 |
| 同一拒绝入世反例 | 旧真实 `MiluStrikeCannon` 误把 `addFreshEntity(false)` 当成功，当前源通过 | 不能证明 edited CBC 的实机命中效果 |
| `tests/test_spawn.py` | 精确生产 `SiegeInfantry.spawn` 动态执行，227 断言通过；摩托化订单授予权限，普通/同人数/改名不授予 | 周边引擎/名册为显式边界，不是实际进服生成 13 人 |
| `compile_api.py` | 17 个完整生产类与 `SiegeInfantry` 三个准确方法通过；真实 MC1.20.1/Forge47.2/JDK17 API，签名覆盖及依赖哈希见 `api-evidence` | 项目其他服务和 edited CBC 为声明边界，非完整 ForgeGradle 编译 |
| 远端源码核验 | 9 个变更生产文件与 `3dc824b11cb7b3ecbb1ced6a590be42ee885885d` 的 blob 一致 | 不表示已打包/部署 |
| `reobfJar --offline --no-daemon` | 实际尝试失败：缺 Gradle 8.1.1 分发缓存，wrapper 下载报 `Network is unreachable`，见 `reobf-offline.log` | `reobfJar` / `sealCores` 未完成，没有发行 jar |
| 游戏实测 | 未运行 | 原机单人/专服、edited CBC 原生炮弹、真实存档与视觉音效均待验 |

具体命令/断言/边界见 `tests/README.md`、`api-evidence/README.md`、`review/REVIEW.md`。临时 `build-api`、`tests/build`、`__pycache__` 不提交。

## 原机验收

1. 正确整合分支完整构建 `reobfJar --offline`，确认 `sealCores`，按既有规则退出游戏、备份并部署双端同 jar。
2. `/campaign siege motorized` 生成独立班；生存玩家移到 80m 以外且处于班组可见范围。观察 `/campaign siege motorized status`，约 30 秒后应有一轮 5 发小口径 HE。
3. 正式两个城市多个摩托化班组同时发现敌人：全服共享名额，最后一弹仍在飞时其他班不能再叫；最后一弹终结后下一次观察可呼叫。
4. 普通班/同人数/改名单位无能力；目标可以是原索敌允许的玩家或玩家友军步兵。玩家电台仍按原轮数、原付费独立工作。
5. 分别在等待、已发一弹、最后一弹在飞时清班；停止未发部分，已有弹不会因清理被删除。卸载原生弹区块/重进档、维度交接时名额继续保留。
6. 暂时卸载的炮弹需其区块恢复后继续结算；状态行会显示“在飞/待区块恢复”，不会为解除占位强制生成地形。

本改动不涉及蓝图资源，无重新入库要求。正式发行与实机结论按任务卡更新。
