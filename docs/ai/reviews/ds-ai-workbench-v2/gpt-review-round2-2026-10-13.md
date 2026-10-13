# 工坊第二轮验收：部分修复有效，整体仍不通过

2026-10-13；现场HEAD仍为 `7419db684e49d2ee3f417a64004e87b1e05201f4`，审查对象是未提交工作区，不是仅HEAD内容。本轮只修改审查脚本/证据、原任务卡和短交接，没有改游戏源码或其他任务。

## 亲自验证的范围

- 上轮9条生产红测试全部转绿，证据快照 [gpt-round2-oldtests.log](gpt-round2-oldtests.log)。没有删减旧断言；runner只增加可选日志名参数。
- 原内核44项、G0纯逻辑92项均通过。
- 新增服务层/事务/首次投弹复现 [gpt-round2.py](gpt-round2.py)：5项FAIL，Java退出1。[日志及V2源文件SHA256](gpt-round2.log)。直接调用生产Java，IO失败用真实临时目录制造，不用模拟仓库代替实现。
- 权限handler、实际态势适配、host tick、RTB为静态审查，不冒充Forge接缝测试。`compileJava`仍仅据实现者报告成功，本轮未复跑；`reobfJar/sealCores`、游戏、部署均NOT_RUN。

已确认改善：普通字段的codec往返、缓存区分参数、正常路径保存船体、完全不变方案热更保留冷却、缺枪不暂停主任务、repository直接同请求重放、第二次保存新版本。requestId回执、QUEUED文案及通道协议2也已落地。以下仍属于原验收契约，不是新增功能要求。

以下源码路径相对 `src/main/java/com/yourname/radaraddon/`。

## 仍阻塞的问题

### R2-01 / P0：近距离分支仍绕过编辑授权（原问题1，A09）

`deadlystrike/DsAssetCommandPacket.java:74–79` grant不匹配后，只要靠近8格且船号吻合就设hostAllowed=true。`DsConsoleOps.hostOf→allow` 本身也允许靠近；`NetworkGuards.requireNearBlock` 只检查位置、不查所有者。能靠近别人主机的玩家不需要有效grant，过期grant也会被此分支绕过。错误船号防护已修，但“未经授权不能改脑”尚未满足。应使用权威所有权/管理员/明确grant；接近距离只能作为附加条件。补过期grant、无权靠近及合法操作的handler测试。

### R2-02 / P1：首次投弹进入条件成环（原问题2，R09）

`ai/FighterAirPilot.java:2890` 把bombCommit设为 `bombSalvoLeft > 0`；`DsBrainRuntime.java` 仅在bombCommit && bombRelease时提议BOMB_RELEASE。首次bombSalvoLeft=0，只有实际进入 `dropBombsAt:2974` 才会变正。因此从未开始的齐射即使进入正确投弹窗口也无法投第一枚。第5条新增红测试复现。必须有显式进入/退出承诺段的状态转移，不能用“已经投过第一发”的计数当首次开火前提。

### R2-03 / P1：真实搜索接上了，但地面任务和空中威胁仍共用目标（原问题2，R03/R12）

`FighterAirPilot.java:2878–2891` 将同一targetShipId构造成AIR和SURFACE（只是加前缀g），坐标也共用tx/ty/tz；所有非零目标每拍直接声明有效、非友军。首次搜索后仅在targetShipId=0时再选；refreshAim不会清除销毁目标或验证IFF。NOSE_GUN_BURST仍未在执行前重查proposal目标。结果是地面目标也被当作空中威胁，自卫会抢轰炸飞控，无法表达地面G与空中A共存；目标失效可能继续对旧坐标射击。FLIGHT_MANEUVER依旧未应用显式机体/提案速度。需独立目标快照和执行前有效性校验，补生产adapter接缝测试。

### R2-04 / P1：保存服务绕过CAS，实际重试依然失败（原问题5，A03/A04/A20）

`DsBlueprintService.write:65–70` 每次从磁盘取最新revision，再替客户端生成expectedRevision和next revision。后打开的旧草稿会直接覆盖先前编辑者保存的新能力；这不是CAS。相同SAVE请求重发时也先生成新revision，导致request hash不同而REJECTED。`DsAssetRepository:35–36` 对旧请求直接返回当前最新资产，不能恢复该请求原结果。新增第1–3条红测试分别复现这些问题。

修法：会话记录实际编辑基线版本，提交时用它做CAS；先按actor+requestId查询持久原结果并验证稳定原始请求，再分配新revision。保存原请求对应的不可变结果，不能以当前current.txt代替。

### R2-05 / P1：船体及请求结果未原子提交，失败破坏旧完整资产（原问题4/5，A05/A19）

`saveFull:52–57` 先提交current.txt和请求记录，再写hull.bin；importPackage顺序相同。新增第4条红测试：先保存旧船体，再令hull.tmp成为目录使下一次船体写失败；此时current已指向新hash，但hull.bin仍是旧内容，形成半份可用资产。repository还把current与request记录分两次提交，中断后无恢复协议。

需先暂存不可变船体/依赖/请求结果，最后一次发布根提交；失败后读到旧或新完整版本。不是增加一次try/catch或改提示即可修复。

### R2-06 / P0：唯一新船仍不是本次生成的因果证明；返航可能误绑、重复生成（原问题9，A13/L09）

`DsRtbRefresh.findNewShip:158–186` 只排除begin时存在的ID，再计数80格内新ID。等待期间恰好出现一艘其他玩家的船、或别的生成任务先成功，而本次spawn失败/延迟，就会认领无关船。`adopt:189–228` 先删除旧船，后解码/编译/绑定，绑定失败仍无法保留旧单位。

`saveJobs:303–316` 不保存spawned、新船ID或交换阶段；在spawn成功后重启会再执行spawn。文件直接覆盖且吞IO错误，也没有READY前新船门控。多个新船导致超时时只恢复旧船，已生成船并未精确回收/隔离。onStop未重置RTB的JOBS/HOLD/jobsLoaded，同进程换世界还可能继承任务。

必须实现任务私有marker/真实创建回调与持久阶段转换；附近船只差集不能替代。此项未通过前应阻止V2走不可靠返航，不可把“只有一艘新船”写为准确生成绑定已完成。

### R2-07 / P1：损坏NBT并非都能隔离，主机权威与旧写入仍未解决（原问题8，L03/L08）

`DsBrainV2Attach.ensure:26` 直接decode；例如 `schema=oops` 抛NumberFormatException，在holdBroken之前逃出host tick。当前只处理decode返回null，不处理实际解析异常。应将损坏数据隔离并保留原件，给诊断，不能让异常逃入世界tick。

多个host仍按“先ensure的占用shipId”决定配置；卸载任一Bvr主机的detach会调用DsHooks.clear，清空整船runtime。没有已保存V2武器余量/冷却的恢复路径。旧applyLocal/heartbeat仍push旧程序，没有显式拒绝V2目标；BomberRaidOps分支在V2门控之前返回。以上不能用单个有效字符串重新绑定证明整个生命周期通过。

### R2-08 / P1：移除默认轰炸机兜底后，正常用户仍无法开始主场景（原问题10，U01/U07）

`DsAssetCommandPacket.specOf:131–148` 只接受已有V2文本/runtime，`DsWorkbenchHost.open` 对null直接拒绝。V1转换和UI导入都未实现，库按钮也不传选中资产ref。因此从现有轰炸机蓝图开始，点击添加能力仍会得到“没有可编辑的方案”。不再错误覆盖默认机体是正确修复，但不等于打开蓝图→添加机炮流程完成。需提供明确的V2资产打开/导入/已验证迁移入口，并让草稿绑定选中资产。

## 交回实施者

本轮结论是“9个已覆盖反例修复有效，整项仍不通过”。先修跨权修改/返航错误认领，再修首次投弹、目标隔离、保存事务和生命周期；将新增5条红测试转绿并补真实handler/host/tick/RTB接缝测试。迁移10张蓝图、真实船体截取、分片、完整工坊UI及G6仍按原卡补齐。保留未部署、实机未验，不自动派发。
