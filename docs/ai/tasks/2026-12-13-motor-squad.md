# 摩托化步兵班
执行 Codex，待审。战略计划守军、编制和部署、角色显示。

- integrate-sead-dead-20261210 本地在 525299fbd 基础提交 cf2878338。海猴已部署 6853FD7B，备份 CBB4677E。此包为中间版本。
- 电台攻城新建、重新进城和援军使用 13 人整班。队长 1、RPG 4、机枪 3、枪榴弹 3、步枪 2。队长、枪榴弹沿用步枪兵，RPG 复用现有模型与动画，未扩展攻击行为。每城 26，按秒最多一个班，仅选已加载可站立格。准星近距查看角色。普通测试攻城仍是旧编制。
- python tools/ai/test_soldier_rules.py --no-mutants 共 16326 通过（含 4 项新增，旧版模拟仍为 24 人规则）。reobfJar、sealCores、CRC、部署哈希通过。实际寻路、帧率、占点待验。
- 重新拉取成功，合入 7dab82e93 和 15abeac23，99cf8157e 封装后覆盖海猴并核验 52602D20。实机待验。

## 独立测试
- integrate-sead-dead-20261210 54115a855，海猴 E25EA060。/campaign siege motorized [status|clear]，OP2 主世界。无参数在前方生成一个临时班，单服一班，隔离键 999。关闭攻城不回收测试班，不写入区块，卸载后消失。人数不足时撤回整批。
- MotorCommandChecks 5 条命令节点通过，SoldierChecks 16326 通过，封装及安装哈希已核验。游戏内生成和清理仍待体验。
