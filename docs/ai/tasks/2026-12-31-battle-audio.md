# 战斗音频与误杀文字

Codex / D:/CodexBuilds/cannon1230 / integrate-cannon-1230。沿 integrate-event-flow-1230@a782b356dbfe 和 d2dc6aed1 的部署记录。开工 297/297。功能提交 2924ae132b6b 已推、登记并通知 flow1228。

## 范围与约束

- 主通道 393，沿用第 251 号命中包，共 252 包。类型 5 为爆头击杀，6 为航空器命中。友军优先，误杀在准星下方显示单位名，不进入上方奖励和连杀计数。同一击杀只选一种击杀音，混合击杀共用 64 ms 间隔与 5 半音上限。普通命中两条原音保持原文件，友军事件引用它们。地面与航空命中共享 50 ms 防抖。
- 载具分类看已识别的飞控、机体索引或船体类型，缺少记录时使用普通载具声。步兵落点按材质分流。委托弹只在真实接触时发落点，保留玩家射击、水声、掠过和原有 VOICE 分支。每刻最多 3 个近距落点，48 格外跳过。近远哨按水平 36 格区分，10 刻后在 80 格内跟播一次冲锋喊声，全局间隔至少 15 秒。
- 新增与替换 36 条原速录音，单声道 48 kHz Vorbis 质量 5。原始路径与切片记录仅保存在交付目录，未写入游戏元数据。

## 验证与交付

- Gradle 离线 compileJava、test、reobfJar、sealCores 通过。JUnit 121 项通过。tools/ai/test_hit_feedback.py 的 215 项服务端与状态检查、两条音频路径、36 条音频与 48 项步兵检查通过。tools/ai/test_campaign_kill_hud.py 在 640×360 下读到误杀文字锚点 y=237.6。tools/ai/test_flight_damage.py 318 项通过。
- 成品与备份目录 D:/CodexBuilds/cannon-delivery/battle-audio-1231，内含 mapping.csv、decode.csv、三段离线试听、diff-stat.txt 与 offline-tests.txt。09:05:04 仅海猴客户端备份覆盖，前后 298/298。备份 backup-d1e4a70b95de-E91244D4。读回 SHA-256 AE2D1C1F66BA55AFC997F6EA1FF22BB85FAE1C8E51C4EAE2947B7DE473E68B40。
- 未改专服，联机须双端同包。未启动游戏，实际联机与委托弹注入待验。可对停放的飞机、旋翼机和地面装甲连续点射，检查飞行器与装甲音色。混合普通和爆头击杀后误杀友军，检查准星下文字与连杀计数。近、远两处吹哨并密集交火，检查冲锋喊声冷却与步兵落点。
