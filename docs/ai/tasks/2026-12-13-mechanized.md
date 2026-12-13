# 机械化守军首版

- 合线 4d5da70cdac9，campaign 17。战略板和服务端都按 slot / CampaignCityData.ZONES 的零基序号交替，首个摩托化，第二个机械化。现有城位同样适用，未改占领记录。老存档中已在场的守军不强制替换。
- 机械化使用原 S5 守军，申请三辆，全局共享三辆上限。沿用普通步兵和旧增援导演。履带步战车等待蓝图，不用轮式替代。专精介绍为设定，实际车型见计划板下方。
- 24 款面包护甲沿用现有模型，新增独立方块、物品、掉落和游戏命中消耗。未改旧 era 标签。实机待查创造栏、旋转、一次消耗、同格第二次命中及 VS 存读。动态结构交互未改动。
- Java 17 城位枚举 64/64，python tools/ai/test_siege_tanks.py --no-mutants 4495/4495，资源 24 套，reobfJar、封存、jar CRC、提交号和资源核对通过。无客户端实机结论。
- 候选包 D:/CodexBuilds/releases/mechanized-20261213-130720/early-warning-0.1.7.0.jar，BECE1D59，游戏仍运行时不替换。

## 机械化六人班 393c8a969
- 战略计划开战、回城恢复和增援使用完整 6 人班，24 人上限。班长和五名步枪兵，其中四人副手为展示道具，不含投掷。保留普通和摩托化分支。测试 /campaign siege mechanized，子命令 status 和 clear。
- 工具检查 MechanizedChecks 及 12692 个增援订单通过，test_soldier_rules.py --no-mutants 16344 通过。马首盾徽、物品模型、贴图与成品一致。未验证客户端自定义士兵渲染是否显示副手。
- campaign 18，D:/CodexBuilds/releases/mechanized6-20261213-133628/early-warning-0.1.7.0.jar，E2A92197，客户端正在运行，未部署。

## 近卫坦克师移动版 84c326dfd
- 仅使用 tools/ai/fixtures/guards 修订原件。python tools/ai/guards_blueprint.py --check 和 python tools/ai/test_guards_blueprint.py 离线反查 222/150 原始方块、状态、局部坐标、保留标签及 8/0 个胶区，另加两个 TAOV 管理块，保留原驾驶核心。两车权重 0。
- /radar_ai n90m spawn 或 /radar_ai z90m spawn，主世界 OP2 测试；生成后独立车等候 /radar_ai ground goto ~ ~ ~ 4。战略计划新建近卫守军优先补一辆 N90M，余下 Z90M，沿用全局 3 辆上限、旧存档 blueprint 字段和虚拟回收。旧存量车辆不强换。此版只接驾驶导航，未接武器。
- 6A55E16B 已安装，旧包 3BA33537 备份见 deploy-log。仍须实机检查落地、移动、重进存档及城内回收。
