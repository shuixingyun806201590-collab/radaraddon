# 登陆战试玩
Codex · 8ce380078。涉及 OperationAtlas/Board/Screen、CampaignCitySiege、LandingRules、FriendGroup、SiegeInfantry、SquadTemplate、SoldierCommands。沿用战役协议与存档；旧版已施行的计划没有 landing 标志，需要新开计划。

1. 在呼叫电台的战略计划选模式为登陆战的未占领城市，发起人点施行计划。放大后检查青色参考点。仅复用已有城市栅格，不强加载，未识别海岸时可自行选择。
2. 生存模式抵达建成城市，在城半径外 96 格以内上岸，面向平地用 /campaign squad land。每人每计划累计 8 人，全服同时 32，失败不扣额度。检查重登、部分落地与重复调用。自由 spawn 保持 OP2。未自动搬运船上单位。
3. 进入城市检查专精与通用混编、友军占点和反夺。离开后重返，核对守军恢复及进度。验证新区域首次取得刷新两小时、失败、胜利永久占领和地图更新。
4. LandingChecks、SquadTemplateChecks、步兵 16383、攻城 230 项通过，Forge reobfJar/seal 与成品校验通过。游戏内待验。复跑攻城用 python tools/ai/test_siege_rules.py --no-preview。
