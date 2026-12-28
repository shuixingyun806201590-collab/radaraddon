# 海猴 · 航母实兵登陆

Codex groundiff 负责 feature-sea-landing-1228，D:/CodexBuilds/sea-landing1228。基线 c4aab271e665。任务三第 32–35、37、68 行。限 LandingRules、OperationBoard、CampaignCitySiege、SeaLanding、SupplyPost 与 Supplies 中登陆出营及回收接口。guard-50 统包，后勤做联合探针。仅定向验证，不启动游戏或单独部署。

## 合线接口

- 海猴原批地面 194ba37db6c1 已安装，包含日报、性能 110、T6。当前仅做新批次的海上 FOB。
- 依赖 guard-50 的 PostSites.carrierReady(level,post,true)、SupplyRules.carrierAllows(model,true)、FastCd.deadline；与 integrate-radio-infantry-1228@db0b058b8270 合并 LogisticsRosterFoot.storeMembers 保留登陆残班。两边在 Supplies 的改动可三方自动合并。
- CampaignCitySiege 每秒在未胜的主动攻城战运行 OperationBoard.carrier。全服计划发起人名下或明确友军的航母需在线、同船双核心、合法跑道和滩头。城市边缘或滩头水平 300 格内，驻留池 PARK 实兵经 Supplies.launch 成功后按同一船体写 nextLanding 原始 700 tick 到期时间，读取用 FastCd，禁止补发积压波次。只探测已加载区块，落点失败轮换编制、在滩头 24 格内寻找安全点。
- 招募按钮和 /campaign squad land 均核验航母参与。正在该滩头执行投送或仍有可派驻军时不扣免费名额，也不另刷人。原 15 人按玩家记账。乘员按实际 lease 绑定海滩集合点，终端收回时须到达、负担整备费用、确认原航母仍合格，整备后驻留，后续仅由合法波次重派。LOST 走原有 SupplyBook.loss 并移除库存，RETRY 不产生额外条目。
- 不改通道、注册、旧存档键。新增 nextLanding 与 roster.seaPickup 两个可选数据。radio 的出营用 SeaLanding.bind 作独立回收点，不算作登陆波次。

## 验证记录

- 基线共享清单 204/204。Java 17 定向联编采用主线真实 FastCd、PostSites、SupplyRules。LandingChecks 旧预期 22/19 与现有 13+5+5、6+5+5+5 不符，已校准为 23/21，仅改测试。LandingPlanCheck、SeaLandingCheck 119 项、GroundRecallCheck 16 项、LogisticsRosterCheck 66 项通过。涵盖现用和旧图岸位、过期计划、300 格、两种冷却、同船多个终端、真实 NBT 序列化、租约复用、召回身份和步兵战损存读。
- 在 build/sea-cross 用 git merge-file 合并主线、电台和本分支的 Supplies 临时副本，配合实际电台步兵代码定向联编。RadioInfantryCheck 18 项、RadioSurvivorCheck 与改用 seaPickup 的单人残班验证均过。
- 稀疏树未检出历史档案和工具全集，workspace.py check 的全库链接检查不作为通过项。后勤联验需在真实服务器核对 SeaLanding.tick、编队物化、阵亡出账和原营整备。此分支未封装、未启动游戏、未覆盖。

功能提交 5cc8c42aea73 已推送登记，已通知 guard-50、后勤和电台步兵组。仅交接更新无需再打包。稀疏树缺少的交接链接已逐一核对 Git 对象。

## 12-28 11:01 联验回执

- 统包提交 integrate-flow-1228@6fb1e57da86a 已包含 5cc8c42aea73。复核 SeaLanding、OperationBoard、CampaignCitySiege 三处与功能提交一致。
- 后勤使用 TK-017 隔离测试副本 factory07-sea03，SHA256 4293F9D0B20B153533A0A0FD00AFD9242BDE720D98BD4697F1343CBACF8416AA。回执 ok=true、is_last_cleanup=true、deployed=false。本机证据位于 D:/CodexBuilds/logistics1228 下的 sea.html、seaproof.txt 和 results/factory07-sea03-receipt.json。
- seaproof.txt 对应游戏行号 2846–2848，母舰 6 横向距离从 306.5 进入 294.506。2910–2912 为独立港口草案与首波 N54，2973–2975 首班五人、间隔 100 tick，3032–3038 为实体 N54 船 8 绑定首波租约、第二班五人、间隔 700 tick，三席仍为 ACTIVE，滩头十名步兵与名册一致。首轮精简档缺依赖时装配失败回收，后勤改用完整地面测试档并修复测试映射，未据此变更生产逻辑。
- 该场覆盖波次和出营，完整攻城、真实战损回写、幸存者走回滩头并完成舰上整备仍待实机覆盖。正式安装由 guard-50 记录。
