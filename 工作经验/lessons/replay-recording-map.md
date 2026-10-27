# 录像2–3秒停止、GPS没有同源地图

来源：[OBS-04](../../docs/ai/tasks/2026-10-27-replay-recording-map.md)，2026-10-27；生产入口回归与用户文件只读验证，实机待验。

后续 [OBS-04](../../docs/ai/tasks/2026-10-27-replay-recording-map.md)：短片须先读文件头 stopReason；用户三份实际记录为“世界时间回退”。ClientLevel.gameTime 会被校时，不能当本地录像单调时钟。用未暂停的客户端 START 拍计时、END 采样去重；缺块/材质宽限也须统一时基。不能只删停止判断后继续用可回退时间计算帧时间。

“回放一直未加载”先对录像 mapKey 与真实缓存目录。此次有共享服务但无 GUI 视口时，客户端跳过本地采样和共享/种子拉取，导致新身份目录一直不存在。后台低功率视口必须与 GUI 租约分离、中心优先采已加载块并持续落盘；不能把旧同名或其他服务器地图拼成同源。离线回放不能靠实时GPS视口补救，原世界逐步积累后才能使用。

反例：恢复旧gameTime检查会令回退测试中断；只改帧计时不改外观等待，会令区块/材质期限失效。恢复旧GPS引擎在共享服务存在、无GUI时采样为零；恢复外圈优先时，radius24且仅中心块加载不能立即采到。用同源历史文件只读补图，不能替用户改地图身份或原存档。

入口：ReplayRecorder、WorldMapEngine；回归：test_observer_recorder.py（153与5个变异）、test_gps_engine.py（206与两个旧码反例）、test_observer_map_layer.py（21）。
