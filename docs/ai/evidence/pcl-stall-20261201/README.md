# PCL 同步/卡顿证据

- `on-fixed`、`off-fixed`：同候选/探针/设置的性能对照。第一轮第一段有一次F2，主比较预先指定为第二段四阶段，完整CSV没有删除慢帧。
- `diagnostic`：v1诊断，JFR中途初始化与频繁抓栈存在显著干扰；不能作为原始卡顿复现或性能成绩。
- `diagnostic-prewarm`：v2诊断，JFR提前预热，采样降频。3次栈采集≤2.386ms，确认生物群系/TAOV结构查询同步等待区块；运行末期发现其他非MC Java进程，不作为性能改善数据。
- `pair-results.json`：无诊断性能对照。`diagnostic-results.json`：GC分配等待与帧时间区间的关联、诊断栈摘要。
- `frozen-inputs-v1.zip`保存v1探针及源码；`frozen-inputs.zip`保存最终工具、v2探针及原始性能探针。`sha256.json`覆盖归档文件。
- CSV、GC/安全点日志和JFR用gzip保存。`prepared.json`来自运行前收据，公开副本只将options中的上次服务器地址替换为`<redacted>`；完整收据保留本机。未包含账户令牌、生产jar或用户存档。

详见[报告](../../reviews/2026-12-01-pcl-vsync-stall.md)。正式包48AF90EF及13/68配置前后指纹一致；PCL恢复选择正式海猴，测试MC已全部退出。
