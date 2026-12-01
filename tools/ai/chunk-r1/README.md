# CHUNK-R1 实机脚本

将本目录文件放到已有 `D:/CodexBuilds/radar-bench-1129/chunk-r1-1201` 台架目录运行。复用父目录已核验的私有桌面/静音启动、Forge47.3.32与Java21路径、NOXES蓝图和seed742011世界头；不含玩家存档。`build.py`以Java17编译同一SRG探针；每次launch新建游戏目录，只有一个MC。

航线：北向12600m热身（约60秒，不计分）；随后下降2200m、低空400m、爬升2200m、高空1400m，两遍；低/高高度330/1100，速度20/210m/s；最后减速降落并观察50秒。13/256、1600×900、云开启、同一生产GC参数、spark仅手动。`CHUNK_PHOTOS=true`只用于资格检查，不能混入计分轮。正式比较须probe哈希相同、每侧5轮、AB交替；`analyze.py`保留全部长帧并另列安全点重叠。

正式批固定 A=`179b4c7cc`、B=`b5815e93e`、探针 SHA-256=`718ce2f52bc41feb5fcb24545dc9c5db909468c9832ac422d1853a7fcf238028`。`series.py` 在每轮前后核对相同的 jar、探针、设置与评分脚本；断点续跑保留已完成数据。文档或独立功能探针的小改不触发整套性能重跑，改变测量输入则不得混入原批。

`build-counters.py` 另生成 `counter-probe.jar`，不改性能探针。设置 `CHUNK_PROBE` 为这份 jar 的绝对路径、`CHUNK_GROUND_CASE=true`、`CHUNK_SENTINEL=false` 后，运行独立的非计分功能场景：同航线只保留热身与首个下降/低空/爬升/高空周期。原生 TAOV 飞机、敌方 VS 船、正常雷达数据包及发射请求用于可见性反例；第二个真实 ServerPlayer 使用进程内收包连接，记录服务端发送计数，不冒充第二台已渲染的客户端。`END` 仅代表场景结束，必须另查 enemy/ground 证据，不能据此勾选通过。

`counter_series.py` 固定同一功能探针，串行 candidate / base / candidate-off；`export_counters.py` 归档全部三轮，不能挑选单轮作为通过证据。R3 功能探针 SHA-256=`139836881335d31c647a5cf1d20b2d4b0b65198f998ca8ceea0db3850657efaf`。这是本次失败/部分验证的复现脚本，**不是已通过的交战测试**：它只挑 kind17，而自带 NOXES 是 kind14 挂架，发射请求没有发出；AI 机出现在客户端船列表并不证明雷达识别或画面可辨。源码保持实测版本，下一次修探针须另封存，不得覆盖这批证据。性能五对不因这个独立探针问题重跑。

若测量已 END、世界已保存、Render/Server 线程已结束，但 JVM 被第三方非守护线程留住，先保留退出栈与 `external-cleanup.json`，确认进程确属本轮后再清理。`recover_completed.py` 只接受有此记录的完整轮次，并重新执行同一评分资格/条件/hash检查；不接受未完成测量，也不重跑或筛掉原数据。

`export_evidence.py` 在十轮齐全且冻结 hash 不变时导出原始 CSV 的 gzip、每秒到达数据、分项成绩和复算说明；移除机器路径，不输出存档和完整游戏日志。准入与失败项以 [任务卡](../../../docs/ai/tasks/2026-12-01-adaptive-chunk-radius.md) 为准。本卡不部署正式包。
