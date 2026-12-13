# 城镇施工记录长 tick

2026-12-14 Codex。先查 [TickStall] 主线程。CampaignRoadJournal.load → Long2IntOpenHashMap.find 连续数秒时，VS 物理队列报警可能是后果。施工文件按旧哈希表遍历顺序保存，不能用随机打乱的坐标代替真实输入做扩容压测。8.5.9 的 ensureCapacity 非公开，校验记录数后用带容量的构造函数，两个映射都恢复 -1 缺省值，保留原始 long 坐标、状态表和撤销语义。复测用 tools/ai/check_journal_load.py 和 [JournalLoad] 日志。
