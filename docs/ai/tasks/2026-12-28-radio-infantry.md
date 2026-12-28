# 队包步兵库存 · 任务四第 44 行

Codex，海猴 integrate-radio-infantry-1228，稀疏工作树 D:/CodexBuilds/radioinf1228，基于 c4aab271e665，开工队列 204/204。首次全树检出空间不足，释放上轮专用测试副本后改为稀疏检出。主线负责电台 UI、协议同步、伞兵、整包和统一安装。本轮只定向编译与离线验证。

- BackpackRadioBlock 和 RadioWornStation 共享 RadioNetOps.openGui。对讲机和电台空投走 AirdropOps。RadioSquadOrders.place 只调整现有路线节点，不生成步兵。未增加命令、UI 或热键，保留 OP 测试命令与登陆特例。
- 实际免费入口是 TacticalRadioBlockEntity → SquadCamp.tick。保留玩家复活点和 30 秒节拍，以后勤真实出营代替直接创建实体。召回由原有终端收回驻留、返航补给处理。

## 交付与复核

- 功能 db0b058b8270 已推送登记并通知 guard-50 与地面组。合线同时需要主线 RadioStock 和 SeaLanding.bind、deployed 及其航母依赖，不能单独部署。未改界面、网络、玩家配置或运行包。
- 主人同维度存活且在 128 格内、有效队包有伤亡才检查。检查加载和远程编制空位。无班组保留请求，30 秒后重试。旧档多笔减员合并为一次增援。已派出、召回中、自动整备待出发及失去基地的在外班组通过所属人和派出标识去重，伞兵和后勤伤亡不触发连锁出营。
- 陆军从营地出发，原营召回。航母在队包安全集合点出场并绑定回收点。整备按本次出营标识仅恢复电台和登陆残班幸存者的生命值，保留 UUID 和角色。全损沿用后勤清账。不能在整备时删除 resting，缺失名单会让后续出营按完整模板重新生成。
- 定向编译最初缺少配套类，取 flow1228、sea-landing1228 实际源码补齐。Supplies 以 c4aab271e665 为共同基线试合两方均无冲突。三方 17 源 javac 通过，RadioInfantryCheck 18 项、RadioSurvivorCheck 4 项、GroundRecallCheck 16 项、LogisticsRosterCheck 66 项通过。含真实 NBT 往返、空班、派出标识过期、转入失联池、登陆与电台残班、普通整备对照。未独立构建或启动游戏。
- 主线实机待验空营提示、主人离开范围不扣库存、首次出营变 ACTIVE、在外不重复出营、陆地和航母各自回收、伤亡不补满与全损清账。
- workspace.py check 入口预算与 ai sense guard 通过，DH 未配置。链接整体报错，逐一对照 Git 索引，996 项为稀疏检出省略，另有 crew17 历史本地 jar 链接缺失。本卡无失效链接。
