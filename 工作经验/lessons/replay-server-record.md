# 管理员服务器录制战局：按客户端录像格式在服务端分段写盘

- 状态：离线替身与变异已验；11-07编译通过；实机待验
- 适用范围：`observer/record/`、观战通道 v4、客户端录像格式 v4；MC 1.20.1 Forge
- 检索词：`/radar_replay record` 服务器录像 全服载具 2 小时 保留 2 GiB 分段 下载 srv-*.rarpl ReplayRecordSegment
- 来源：[OBS-07](../../docs/ai/tasks/2026-11-06-obs07-admin-record.md)；前置 [补录](replay-server-feed.md)

## 事实与根因
- 客户端录像只录本机加载的内容；OBS-05 补录只发给"正在录像的观战者"。管理员不在线就没有录像，必须服务端自己采样。
- 客户端格式一个文件 ≤10 min/6001 帧/128 载具，解码预算 96 MiB，`ReplayIO.validate` 按每弹 176+48+2×种类名长度计预算（比 `read` 严）。2 小时只能分段；服务端预算必须镜像 `validate`，否则满载段客户端读不出。
- `ObserverServer.LAUNCHES` 没有观战会话就清空，录制要自己登记弹药。

## 修复与无效尝试
- 服务端按 v4 逐帧编码，载具/弹种/弹药表在段关闭时作为头部写在帧前：帧字节先追加到 `.frames`，关闭时 gzip「头+帧数+帧」再原子改名。被拒的帧（ROLL）不得改任何表。
- 保证玩家载具每帧都在：载具表留 32 位给有人船，无人船最多 96；有人船来了没位就滚动新段，而不是丢掉。
- tick 线程不碰磁盘：IO 任务用顶层 `ReplayRecordTask` 投递到单线程；积压 >16 MiB 时丢帧计数，不阻塞。
- 回放不在运行中的世界里嵌套：服务器段下载后经 `ReplayIO.importAsync` 完整解码校验再入本地库。
- 测试陷阱：固定 5 Hz 时"5 分钟上限"与"1501 帧上限"等价，变异测不出，需稀疏帧用例；IO 同步执行的变异会让"等积压"循环死循环，循环要设上限；只因编译失败被杀的变异不算。

- [OBS-08](../../docs/ai/tasks/2026-11-07-replay-quality.md)：旧服务器文件写死0方块，不能靠播放器还原。新采集只读已加载船坞块，沿冻结局部原点写v4外观和伪装材质；模型扫描另限时/限量，外观头计入写盘积压。旧无外观录像仍只显示包围盒。

## 下次如何验证
1. `python3 tools/ai/test_replay_record.py`（含 11 个变异）与 `test_replay_record_glue.py`（6 个变异）。
2. 游戏：OP `/radar_replay record start 测试`，两名玩家 2000 格外交战，管理员下线再上线，`status` 看采样 ms；`stop` 后 战地回放→服务器战局 下载一段，回标题画面打开。

## 定位入口
`ReplayRecordServer`（采样）、`ReplayRecordSegment`（编码/滚动/预算）、`ReplayRecordWriter`/`ReplayRecordStore`（IO/保留）、`ReplayRecordArchive`（下发）、客户端 `ServerReplayClient`/`ReplayDownload`。
