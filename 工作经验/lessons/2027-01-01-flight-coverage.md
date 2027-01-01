# 战役飞机高空卡停与地形覆盖

海猴 integrate-optics-20261228 的 7b78aeb57984。约 2000 m 是报告距离，未实飞复现。

VsTerrainAhead 的航线有列不代表有可提交的地形段。最低段高于 top 时，新列的 have 初值 top + 1 已满足跳过条件。此时 coveredLane 必须为 0。仅凭速度不能识别位置卡停，CampaignFlightRuntime 在保护中采样水平位置，10 tick 不足 4 格就退走廊，恢复租约并调用 pulse，100 tick 后允许重入。

离线证据来自源代码片段和模拟租约。top=19，平飞 minY 343/344 对应最低段 19/20，前者保留覆盖，后者清零。位移 3.999 格在第 10 tick 退出，第 110 tick 可重入，4 和 25 格保持保护。compileJava、VSPEED2 17 项、AirCorridorCheck 通过。实际区块票恢复及飞行待验。
