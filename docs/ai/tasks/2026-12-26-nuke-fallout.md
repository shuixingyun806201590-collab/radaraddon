# 核爆环境、灰区、守军和防毒面具

- 来源：用户 12-26 指定四模块按 A–D 实施，参考其设计规范图 1–3。
- 执行与构建负责人：Codex，C:/Users/3k9s/CodexBuilds/nuke1226，integrate-nuke-20261226，基线 integrate-hall07-20261226@96fabd3be。源码提交待填，独立复核待做。只交海猴，和 guard-50 协调安装。
- 约束：TK-004、TK-INF、campaign-nuke-lock、fm-dh-fog、风格样本和建模卡。坐席转换取世界位置，读已加载区块，渲染不接管外部缓冲。保留简报与其他会话工作。

## A 方案

1. 旧 CampaignNuke 在 prune 时删除污染。保留 ruins/until，战略区独立持久化，战役时钟 216000 tick。CampaignNetwork 28→29，S2C 7 有界同步有效圈和城市。保留 5/6 及主通道。场景切换清理。
2. B 由 NukeSpectacleRenderer 接管核闪、环、云罩、火柱、云帽与延迟震动。NukeFalloutClient 用实际环境圆心、半径及衰减控制植被/水色、琥珀雾、飘灰和四种自制音效，禁止写方块。
3. C 修改 CampaignNuke、CampaignSavedData、CampaignRuntime、拦截与 SiegeInfantry 链。前 1/3 停敌方守军，后 2/3 仅通用兵，补员间隔翻倍，过期复原。普通地面拦截持续避让，保留战役武器和据点结算。
4. D 参照 [Avon S10 原图](https://commons.wikimedia.org/wiki/File:S10mask.png) 与 [馆藏](https://www.awm.gov.au/collection/C322905)。双目镜、前阀、侧置滤罐、头带，逐面 UV 同密度，玩家头部及 SoldierWardrobe 近中远层，玩家佩戴免疫。

## 验收

- 旧实现反例与生产逻辑正反例，验证早中晚、重叠、重登与换维、地图后效灰区，保留旧包身份与简报。
- 实机逐项检查普通地形与建筑不变、地表渐变与复原、4 km 演出与距离延迟、灰区禁常规拦截、两阶段守军与补员、面具外形与 UV、玩家免伤及 AI 三档穿戴、四种音效。核对 Embeddium、Oculus 和 DH，离线检查不能替代画面验收。
