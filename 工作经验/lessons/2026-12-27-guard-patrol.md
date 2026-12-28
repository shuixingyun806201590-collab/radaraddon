# 地面装甲误判、战壕停滞、殉爆回池和巡逻重载

适用于海猴 0.1.7.0 与 TAOV/VS。2026-12-27 首轮实机和台架分项核验，完整进度见[任务卡](../../docs/ai/tasks/2026-12-27-ground-iff.md)。

## 先分清身份、资格和射界

- 只取已加载的活体与船体。用 GroundIff 在发现、刷新、还击和弹道复核时重新判定。阵营关系不能代替部署身份，船号归池会复用。特殊瞄点只影响炮口解算。记录目标 key、装填、求解失败、挡线与 CBC_JOIN，分别判断漏收、拒射和真实发射。
- FriendlyArmor 的玩家支援与战役车共用索引。前线观察者会离线、换队。城市巡逻以 FrontSpawn 和实体核心为准，不能借临时观察者身份改变阵营。TAOV 默认过期距离短于 880 m，只对巡逻真车保留 manager，不给航空跟随票。
- Guard 驾驶意图短时仲裁，不改原路线。倒车看后向投影和时间，换位看同车横移，跃进看抵达后的稳定射界。只有指令次数不能证明车辆完成动作。两车互射可在调度完成前击毁前出组，独立机动演练须标清是否保留弹着伤害。

## 殉爆回收

GuardCatastrophic 核心先锁死，管理器可迟到。检查同一艘实体船、同一核心对象和标记。核心直接破坏须有 beforeBlockChange 证据。死亡扣账与回收只对已核查的原船，不能跟随 canonical 迁移到其他活车。无完整快照走正常延迟，discard 返回或池回调均须有已入池或船体消失的确认。拒收保留 PENDING 并退避，不强制删 VS。

## 复测

1. 用干净 reobfJar 成品做临时探针。Forge 重映射探针调用继承方法时应显式使用原版声明类型，例如 BlockEntity 和 SavedData。
2. 对照 build/ground-suite/groundall01/groundall01.log 第 3203–3275 行。检查回收前状态、首次拒收、重试结果和邻车。游戏截图已查看，截图不代替服务端记录。
3. 同城两车两班，观察远端虚拟移动、分批生成、760 m 保留、阵亡和损伤、880 m 外回收、再次接近与易主。重载同时看 live 槽与 park 槽，禁止同槽恢复两份。用 GuardMotionBench 另测限速与坡地停车。

## 冷池错峰

TAOV 首次组装可能长于请求冷却。groundcity03 第 2971–2972 行记录 t556 从一辆车直接变为两辆车加五人。除了限制发起部署的次数，还要在 FrontTank.fielded 从 false 变 true 时，重新将下一批推迟 20 tick。测试看实车在场数量和同刻新增人数。远端撤收前还须排除接触记忆，步兵刚阵亡后接触与巡逻脱战缓冲可能累计约 400 tick。

复验 375784f166c9 在 t425/575/595/615 到齐。领车路线 FOUND 仍可能在同一坐标停留。巡逻的 FrontTank.finished 在跨壕导航、票及其脱困逻辑前返回，因此需要单独接回已加载船体唤醒和 FrontDriveWatch。验两车实车坐标和输出。

## 离线封装身份

本机 Gradle 传递环境时可能丢失空的 GIT_CONFIG_VALUE_0，让 Git 无法读提交。先用工作树的 git status 和 rev-parse 复核，离线 Gradle 单次进程可设 GIT_CONFIG_COUNT=0，不改全局 Git 或推送环境。完整重跑 reobfJar，检查生成的 build.properties 与候选 JAR 的 commit、dirty、seal。曾出现构建成功但 commit=unknown，必须拦截，禁止手改产物。
