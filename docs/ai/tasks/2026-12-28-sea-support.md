# 海上 FOB、电台支援与快速联调

主线 guard-50 在 integrate-flow-1228 接续 [开荒与后勤](2026-12-28-flow1228.md) c4aab271e665，保留实装 194ba37db6c1。
合并 [登陆](2026-12-28-sea-landing.md) 5cc8c42aea73、[队包](2026-12-28-radio-infantry.md) db0b058b8270 和 [电台空支](2026-12-28-radio-air.md) 3c0ecd94fc81。协议 radionet 23 增加 4/5 号库存请求和回执，客户端和服务器同步更新。电台两屏仅更新提示、价格和库存显示。未修改 TAOV、核弹结算、HeliPilot.transport、插帧及 630 秒采样。

## 操作

- 同一艘 VS 舰上建军营核心和机场控制端，使用 Create 扳手选跑道。由工厂选择己方航母接收步兵、步战车或坦克。航母可整备武直，不能派公路卡车。可用库存不足时不会造出新编制。
- 航母到达有效攻城计划的城缘或滩头 300 格内，默认每舰每 700 刻出一支驻军。退回按本次出击的集合点核对。参与期间不再并发发放单兵登陆队。重载保留原始截止刻。
- 战术电台和对讲机选择航空或空投。空投步兵消耗整班，按现存人数登机。空投 N90M 同时占用坦克与 IL-76，零库存、没有跑道或座位不够会拒绝。队包沿用原补员时机，陆地从原营出发，舰上编制登记回收点。
- 火力支援按弹种和轮次支付。下单预扣首轮，后续每轮开火前再扣，已付未发取消仅退一次。巡航导弹 5000 券、弹道导弹 3500 券。
- OP 2 可用 `/radaraddon fastcd on`、`/radaraddon fastcd off`、`/radaraddon fastcd status`，或改用 `/campaign logistics fastcd` 前缀。开关按存档保存，默认关闭。生产、整备、研究、登陆、空投为 100 游戏刻，雇佣刷新为 5000 毫秒。不加速 AI 武器射速或战役模拟。关闭恢复未完成的原时限，已完成的工作不回滚。

## 验证

- 定向联编后，Gradle 全量编译发现 CampaignLiftPlane 仍传旧券价参数，改用不绑定库存的战役架次再重编，覆盖 14 个 Java 入口，含 FactoryCatalogCheck、FactoryOrdersCheck、ResearchWorldCheck、ShellChecks、HeliAimChecks、FastCdFlowCheck、FastCdClockCheck、LandingChecks、LandingPlanCheck、LogisticsBookChecks、RadioFlightCheck、RadioInfantryCheck、RadioSurvivorCheck、SeaLandingCheck。
- 运行 `tools/ai/factory07/` 下 PaymentChecks、BlockChecks、RunwayScopeChecks、NeighborAmmoChecks、RadioCostsCheck、AirliftChecks 和 `tools/ai/logistics/check_radio_dispatch.py`。模拟交易与实体环境只验证对应边界。
- 上轮 factory07-hover01 三张原图已核，前线、陆地后方和出货终端均能读到弹药直发及八格补给箱路径，见 D:/CodexBuilds/logistics1228/flow.html。
- TK-017 radio69-r01 和 radio69-r02 各 74 项。第二轮只缩短库存字样，轮盘同时显示 IL-76 与 N90M 从 1/1 到 0/0。实测 JH-17 出击、队包派兵、缺货拒派、巡航弹 4999 券不足、5000 券下单及一次退款、HE 450 券。压缩队包等待并模拟缺员，未实测完整落伞或击落结算。截图与脚本保留在 D:/CodexBuilds/flow1228-test/radioprobe/。
- TK-017 factory07-sea01 的精简档缺少组装依赖，失败后库存退回。采用含 Copycats 和 Steam 'n' Rails 的完整测试档，sea02 波次通过后，探针末尾的 isAlive 名称映射失败。修正探针并跑 factory07-sea03，同一测试包 4293F9D0，地面与海上编制实扣，双船相隔 38 格不串配，306.5 到 294.5 格入范围。船 8 的 N54 组装成功，两班共 10 个实体逐一核对 UUID 和占用记录，三席均为 ACTIVE。快进边界 99/100、恢复后 599/600 和 699/700 均通过。使用试验港口和服务端入口，完整攻城和武直全程返航仍需另验。

## 正式交付

12-28 11:06，海猴 integrate-flow-1228@6fb1e57da86a，133656743 字节，SHA256 89C55696E60848FF41FBC1FD4328634BB34CB88A7E3B847EFAB24DCF8FAAA4EC。reobfJar、sealCores、3 项封存与 CRC 通过，构建标识 dirty=false。TK-017 radio69-release1 使用原包，74 项通过，8 张原图已审，合线清单安装前后均 208/208，通过后由最后一个槽位原子覆盖，读回一致。客户端与服务器需配套更新。旧包保存在 D:/CodexBuilds/flow1228-test/backup-194ba37db6c1-F9939EB56F.jar。本机记录和原图见 D:/CodexBuilds/flow1228-test/acceptance.html。独立插帧 8E6B4C52、超分配置 EE5EA1C6 未动。
