# 飞行帧耗时与道路清障
范围为道路清树、客户端渲染和单机飞行区块下发。使用 1797059563201 回放，实机待验。

源码 289a03d0a 已快进 integrate-20261014。离线 reobfJar 和 sealCores 成功。海猴安装哈希 77DDC0D5，旧包见 deploy-log。协议未变。
- 7 项原木、42 项外部队列、28 项飞行策略、探针并发与列宽通过。FlightPressureCheck 用 -ea 运行。旧样本按 t_ms 回放 26505 / 2613 / 3289 帧，180–215 秒 486 帧均在二档，原 icon_count 合计 3042。回放没有模拟菜单、焦点或新版本反馈，无法预测加速倍数。
- 实机验收旧路靠近后的清障、城内木结构、低飞降落和 VS 区块完整性。采集 /radar_farmesh trace start stacks 对比原航线与慢帧，关注 frame_pressure_tier、compact_icons、debris_skipped、client_chunk_loads 和 1% low。JVM 参数 -Dradaraddon.flightPressure=false 关闭动态策略。
