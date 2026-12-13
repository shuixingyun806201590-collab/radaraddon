# 城镇扩容与城际铁路
Codex integrate-track-20261213 占用 campaign 城市半径、道路避让、铁路调度、施工记录与对应离线测试。已开工城镇保留半径，新增普通城镇和首都按面积扩大。

5f0bbee3e2b7 合入 urban df3f6bc6f、旧布局快照修复 b31095d74。reobfJar、sealCores、ZIP 与类标识检查通过，独立包 C:/Users/3k9s/.codex/releases/5f0bbee3e2b7/early-warning-0.1.7.0.jar SHA256 b7c068753128e738e00d832a173bde98620af8b2c8b9779a5552189f96c0ace5。客户端仍运行 bff6ad86d601，未覆盖。交接释放。

新选址半径 380（坡地水域可补偿到 551）和 671，兼容旧城市半径。既有存档保留原尺寸，旧占道建筑不自动删除。准备地形时把已有公路中心线与路肩写入 blocked，保留城门，扩大后农田不越过预留边。旧城区重算保留原主街长度限制。建成后释放大城工作区，仅在持久化完成且无修复任务持有时卸载大日志。施工文件读取上限 2400 万条，未对极端山地超限进行实机验证。

原 rails 已默认开。现在每 40 tick 选最短跨连通分量线路，最多 48 条，站距小于 24000，失败或已撤销的同站对跳过。工作量由服务器负载控制，逐块核验、铺设与曲线衔接。远距规划可能因地形、路权、搜索预算失败。沿用 Create 车站和玩家组装列车，不自动生成车次。

以 JDK17 编译 campaign/city 和 campaign/rail 的 Java 源文件与 tools/ai/{CityScaleCheck,CityRoadCheck,TransportCheck}.java，资源加入 classpath。CityScaleCheck 671 380 120 300 使用合成平地，最大堆 4608m。扩城实现初测普通 5614707 个计划写入、2273 栋、91 街，首都 14545257、5749 栋、282 街，有机场，均有车站。最终合线重新跑旧半径 120 及 CityRoadCheck，后者半径 380，2235 栋、2588 农田列与斜向公路预留零交叠。TransportCheck 20 万次覆盖写入与有序映射一致，5200 格直线及 920 格横向偏移的铁路均生成，后者 7 曲线。抽取 Index 与旧分组稳定排序核对 346710 项一致。VILLAGE_TEST_CLASSPATH 指向 fastutil 8.5.9 后 test_campaign_rail_data.py 18 项及 7/7 变异检查通过。旧测试依赖不完整，改为只编译铁路所需存档替身和生产类。实机需看 /campaign rails status、站端接轨、通车、内存、TPS 和长途施工恢复。
