# 电台攻城
执行 Codex，审查待安排。范围为战略计划、城区争夺、步兵计数与守军标志。

- 8502db7ca 合入飞行视角 eaf6f9a96 得 f7a3d8b24，campaign 15。电台选城、制定、发起人施行，服务器复核计划、城址、占领与首都限制。执行时开放 city_siege，停用旧主城靠近即开战。战役暂停或主世界没有非旁观真人时计时暂停。
- 计划存入原有 draft。每个新区域第一次拿下才刷新 7200 战役秒。未建成或未到场也倒计时。全员离开冻结占点，60 秒后移除守军，回来按存活地区重建，未保存单兵状态。胜利持久占城，失败或 /campaign siege end 清本场。调试强开仍使用旧编制。
- 六个专精目前只分配摩托化。现有步兵 AI 负责移动和反夺，计划内暂不调用旧重型增援。约 45 秒检查补员，守军上限 24。步战车、支援火炮只写在用户提供的专精介绍中，等待单独设计。
- OperationChecks 41 项通过，含多人标绘、执行包、首次占点计时、读档、夺回和全占。reobfJar、sealCores、CRC、徽章资源通过。workspace check 旧交接和经验索引超预算，未清其他会话文档。
- 待实机：主世界生存到场，创造需 engage_creative=1。/campaign squad spawn 8，/campaign squad follow，/campaign siege status。观察支援寻路、战区地图边界、再次入城恢复与 TPS。徽章鼠标悬停城市信息查看。
- integrate-sead-dead-20261210 / integrate-20261014 合线 f7a3d8b24，D:/CodexBuilds/releases/siege-20261213-005257，FB8E66F2，海猴运行中待退出部署。
