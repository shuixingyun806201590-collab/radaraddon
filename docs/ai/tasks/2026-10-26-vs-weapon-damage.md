# VS 船体武器破坏：结算单位与入口修复

- 用户：所有武器感觉伤害低，有时命中不拆块；多为移动船，静止船也出现。
- 执行/构建：本会话GPT；基线 `fix/vs-collision-lod-20261026@4722ce01`，工作分支 `fix/vs-weapon-damage-20261026`，工作树 `D:/5/.tmp/observer-camera-20261025`。
- 本阶段：检查本模组导弹/炸弹/舰炮/机炮/鱼雷通往VS方块的共用链路；修已证bug和对应入口，补实际生产Service提交回归；保留现有GPS/回放/VS互卡修补。既有保护、不可破坏块、存档和第三方武器边界保留。
- 原存档实际命中过程暂无可用日志；当前latest.log是TAOV客户端shipObjectWorld为空的重复错误，没有weapon-destruction行，不作为这次破坏问题的根因证据。

## 1 已证问题

1. `WeaponDestructionService.sample`把VS船体韧性乘0.2，`DestructionJob`按该值判断核心/射流已穿透，`commit`却直接把剂量交CBC。安装版CBC5.8.3edited的PartialBlockDamageManager会重新读取原材料韧性，以`floor(累伤/韧性)>=10`销毁；没有对应0.2修正。例T19船块的有效T3.8，射流付39并认为打穿，CBC收到39却要求190，实际壳完整。
2. 集束弹接触VS船后外层仍可能使用船坞坐标散布子爆；子爆先查isLoaded，偏出claim后丢弃或错位。旧 `server.tell(new TickTask(futureTick,...))` 不是按未来游戏拍定时。
3. 旧`test_weapon_destruction.py`运行真实Job，但整类Service由替身替代，提交只累加数值，未覆盖真实sample→CBC阈值接缝。不能以数千个数学断言代替这一段。
4. `heldBack`把尚未到期的殉爆也当作前驱，正常命中可能被预排的最后一脉冲拖延320–330tick（约16秒）。这不是正常分帧所必需的等待。
5. Service先取前8任务再判阻塞；已开始的前驱因等区块移到第9位后，前8一直等它，而它永远进不了活跃窗口，形成永久饥饿。已由真实Service.tick反例确认。
6. VS2.3的getAllShips跨维度返回，旧破坏索引没筛维度。同坐标异维度船会被误纳入、用错船坞Level并额外等待。已核安装版字节码和生产索引反例；未证明用户现场曾触发此项。

## 2 实施与分工

- 主线程：Service/Math/Cell，非kinetic船体爆炸剂量提交时除0.2转换为CBC原始单位；地形、kinetic接触和absolute路径保持语义。主线程负责卡/构建/部署。
- calibration子审查：新增`test_weapon_destruction_commit.py`，真实Service/sample/commit，外部CBC契约按安装jar字节码；需旧码反例。
- entry子审查：ClusterSubOps与独立测试；统一世界坐标后再散布，真正到期执行，世界停止清理，不拉未加载区块。
- pipeline子审查：VsPhysics严格维度入口、DestructionShipIndex及专项测试；主线程在pending恢复/提交也校验归属。
- 主线程调度修补：heldBack忽略未来脉冲；dueJobs线性取已到期任务，预算循环内把被前驱阻塞的等待者移队尾，让前驱有限推进。保留每维8任务、时间/访问/提交上限，不承诺任意积压下一拍完成。
- 集束补齐父弹禁止拆块的标记继承：入队前冻结布尔，子爆独立UUID，通过WeaponDestruction新重载与现有权限AND；父弹已discard不丢标记，生物伤害/FX保留。没有把父Entity当作每发子爆source；历史子爆owner归功缺失另属计分改进，不在本轮改变。

## 3 必交验证

- 原T19 / 缩放T3.8 / 射流39：船体确实销毁；原码同一案例不销毁。地形及kinetic不错误放大，累伤/极值/保护/状态变化/移动船局部格覆盖。
- 集束：船坞2.8e7和旋转船接触转换；世界系分散；未到期不爆，到期只一次，卸载/停服不串世界。
- 现有破坏、入口清单、掉落、接触/背面相关回归；reobfJar与sealCores。
- 部署前确认游戏退出，旧包备份；实际原两船/海水/控制学/多人仍属游戏内待验，不把测试替身称实机通过。

## 4 结果

### 代码与验证

- 生产Service/sample→Job.bore→commit：42项；生产Service.tick：28项；生产索引+grid与提取的维度facade：17项；集束生产入口/调度：38项；真实WeaponDestruction权限参数传递：11项。旧单位、未来脉冲、队列饥饿、异维度船、集束坐标/伪延迟，以及移除父权限的变异均有失败反例。
- 外部MC/VS/CBC/Forge为受控替身，CBC阈值按实际安装jar；这是生产Java接缝回归，不是游戏运行。
- 原Job/数学/NBT回归6213项，掉落6项，静态所有权33项；54条既有入口清单门禁过。补查新fleet、自有CBC/鱼雷/RCWS/CIWS调用，未发现全武器普遍漏入口；54条不是全部新弹种的实机覆盖。
- 正常船体在submit冻结变换，提交保持同一局部格，保护按当前世界点检查；移动测试通过，不把普通移动/网络延迟当成已证丢伤原因。
- 仍保留既有绝对半径、装甲曲线、地形威力与kinetic单位，本轮是结算修复，没有再叠一个任意全武器威力倍率。`applied`是CBC提交次数，不是拆块数；实际看`broken/shipBroken`。
- 独立审查发现首版“逐项过滤可运行任务”会在预算外O(N²)。已弃用；最终dueJobs只线性找前8已到期项，阻塞检查在预算内。2197项计数测试为1次iterator/8次next；全未来队列线性扫一遍。独立2198项合成基准旧过滤约24.16ms，最终选择约0.002ms（单机微基准，不代表游戏FPS）。独立最终复核无阻塞。

### 发布/实机

- 源码 `78a1e31e57d7` 已推 `fix/vs-weapon-damage-20261026`；`reobfJar --offline` 与 `sealCores` 成功，版本仍为0.1.3，内嵌源码提交一致且dirty=false。f/r/p封存存在，敏感Work类未裸露；ZIP CRC及中英语言JSON通过。
- 2026-10-26 22:30确认游戏退出后，已替换海猴实际 `mods/early-warning-0.1.3.jar`；68084720字节，SHA256 `4762FCF06D71A8A001A10D7571A4E273945CC0B7A525DF3250209BADC6EEBEE7`。旧B0E2A4B9包已备份到游戏目录 `radaraddon-backups/vs-weapon-damage-ec5dcb09de2341adb6f4dafc2ce4d5fd/`，含替换记录；部署日志已记。存档、GPS、VS碰撞修补及现有配置保留；专服未同步。
- 原存档移动/静止船实际表现、海水/控制学约束、多人服待验；静态目标有保护/不可破坏材料仍可合法不拆。仓库文档检查另有两项既有超限：旧AGENTS_HANDOFF.md与airborne-own-airframe经验页；本轮经验索引/新页/链接通过，未改其他任务内容。

实测建议：同一装甲船用同样弹药各打一发（停泊/移动），再试弹药库殉爆期间继续命中、集束命中船边。观察实际裂口和日志`shipBroken/ticks`，不以演出范围或`applied`当作破坏效果。若仍不拆，保留当时日志与弹种/目标状态，查过滤/未加载/护甲是否还有现场条件。
