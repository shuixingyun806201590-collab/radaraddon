# 核爆环境、灰区、守军和防毒面具

- 来源：用户 12-26 指定四模块按 A–D 实施，参考其设计规范图 1–3。
- 执行与构建负责人：Codex，C:/Users/3k9s/CodexBuilds/nuke1226，integrate-nuke-20261226，基线 integrate-hall07-20261226@96fabd3be。功能 feature-nuke-20261226@2155945c534d，整合 40f939ab59e9。跨会话只读复核后改正分批重烘、前线间隔显示、着色兼容和假玩家过滤，实机待验。
- 约束：TK-004、TK-INF、campaign-nuke-lock、fm-dh-fog、风格样本和建模卡。坐席转换取世界位置，读已加载区块，渲染不接管外部缓冲。保留简报与其他会话工作。

## A 方案

1. 旧 CampaignNuke 在 prune 时删除污染。保留 ruins/until，战略区独立持久化，战役时钟 216000 tick。CampaignNetwork 28→29，S2C 7 有界同步有效圈和城市。保留 5/6 及主通道。场景切换清理。
2. B 由 NukeSpectacleRenderer 接管核闪、环、云罩、火柱、云帽与延迟震动。NukeFalloutClient 用实际环境圆心、半径及衰减控制植被/水色、琥珀雾、飘灰和四种自制音效，禁止写方块。
3. C 修改 CampaignNuke、CampaignSavedData、CampaignRuntime、拦截与 SiegeInfantry 链。前 1/3 停敌方守军，后 2/3 仅通用兵，补员间隔翻倍，过期复原。普通地面拦截持续避让，保留战役武器和据点结算。
4. D 参照 [Avon S10 原图](https://commons.wikimedia.org/wiki/File:S10mask.png) 与 [馆藏](https://www.awm.gov.au/collection/C322905)。双目镜、前阀、侧置滤罐、头带，逐面 UV 同密度，玩家头部及 SoldierWardrobe 近中远层，玩家佩戴免疫。

## 验收

- 旧实现反例与生产逻辑正反例，验证早中晚、重叠、重登与换维、地图后效灰区，保留旧包身份与简报。
- 实机逐项检查普通地形与建筑不变、地表渐变与复原、4 km 演出与距离延迟、灰区禁常规拦截、两阶段守军与补员、面具外形与 UV、玩家免伤及 AI 三档穿戴、四种音效。核对 Embeddium、Oculus 和 DH，离线检查不能替代画面验收。


## 实现边界与复查记录

- 主世界战役内玩家核打击按既有 TAOV 归因结算。保留 GA-7 AI 反据点任务原有分支，不为该任务建立玩家灰区。原有伤害和战役武器组件、据点结算独立于演出。旧重复闪屏、即时轰鸣和指令粒子已去掉。一次结算只发一次演出，每客户端最多并存八朵云。
- CampaignSavedData 新增 grayZones。旧档从尚存 ruins 补录，已被旧版删除的区域无法倒推。活动区沿用最多 32 个，战略区最近 256 个，相同圆刷新，超限淘汰最早记录。按城心判断，野战遇敌、敌方战壕和前线装甲新增部署避开灰区。已有实体、运输中的载具、攻城条件和演习按既有规则处理。
- 玩家每 40 战役刻按最强污染圈扣最多 2 点生命，默认面具免疫辐射，不防瞬间爆伤。serverconfig/radaraddon-fallout-server.toml 的 filterCharges 默认 0 不消耗，正数为防护次数。config/radaraddon-hitsfx-client.toml 的 fallout.maskBreath 可关闭呼吸。
- 64×32 头部贴图，16×16 图标，模型 sam_models/gas_mask.json。近、中、远、玩家网格分别 183、73、24、183 个四边面，20/40 格切档。16 纹素/格，最大边长及对角线差小于 0.000001 纹素。四段 Sound 原创音效转单声道 48 kHz Ogg Vorbis，风噪交叉淡化，计数声裁单击，呼吸降噪，sounds.json 和注册项一致。
- 编译通过。最初 768 MiB 堆耗尽。首次封存的 11484832 因 Gradle 子进程丢失空的 GIT_CONFIG_VALUE_0，提交号 unknown，作废未装。本轮仅离线构建子进程使用 GIT_CONFIG_COUNT=0，D 盘临时目录，1856 MiB 堆，2 处理器 1 worker。复核 Git 真值后重新执行 reobfJar --offline，sealCores、三项封存、CRC、提交号、dirty=false、资源与混入签名均通过。
- 专项通过。test_campaign_nuke.py 38 项，test_nuke_spectacle.py 7202 个时间与画质采样，gen_gas_mask.py --check。Java 17 映射主类和编译依赖下运行 tools/ai/campaign-tests 的 NukeCampaignChecks 80 项，NukeFalloutCheck 1228 项，MaskMeshChecks 480 组合、222240 顶点。额外旧断言仍失败，test_siege_glue.py 写死通道 11 和旧固定翼条件，test_bsl_world_colors.py 假定 MissileFarTrail 名为大写 MESH，96fabd3be 上也不成立。既有交接和经验索引预算超限，未改无关记录。

## FM12 返修

- feature-fm12-20261226@7e6a2d6e3ec2。对照 [Avon FM12 厂商图册封面与第 3 页](https://www.avon-protection.com/media/zmskjscx/avon-protection_fm12-respirator_product-brochure_en.pdf#page=3) 的侧滤罐、颊部接口和面封，按用户要求改宽斜切镜片和浅阀。原鼻必须按穿戴隐藏，否则仅减薄阀盖仍要留出 2 像素。换装前后保留原网格，戴具时收起护目镜、麦杆和颊带。耳垫外移会悬空，改裁内缘并等比裁 UV。迷彩布碰后上带，带宽已收至 8.24。
- 前阀突出 2.76→1.379，士兵滤罐外沿 6.504→5.522，下倾 15°，涂装内衬覆盖侧脸和后颈。近中远与玩家网格 228/101/47/266 面。gen_gas_mask.py --check 验证 64×32 和 16×16、16 纹素/格、边与对角线误差 <0.000001。Java 17 MaskHelmetChecks 戴卸 525 次、面与盔间隙 76386 次，MaskMeshChecks 480 组合，UniformMeshChecks 150 组合，test_campaign_nuke.py 38 项通过。正视、左右斜视及侧后方沿用原相机。进出污染圈、瞄准、卧姿、切档、皮肤外层和着色器仍需实机观察。

- 12-27 00:10，整合 Xaero 94877053d7b3 与实装基线 40f939ab59e9，在本机 integrate-nuke-20261226@66ebcf71aeac 完成 reobfJar --offline、sealCores、CRC、资源逐字节及提交号复核。海猴退出后仅更新此实例，旧包 4EFBDACD 已备份，覆盖前 123/123，覆盖后 122/122。实装 SHA256 为 52855F7B07BF048F526766CE071B545D2CFE8C160102C5C7559D068589A2F9CF。四视图、LOD 与可旋转新旧对照在 D:/CodexBuilds/nuke1226-build/FM12-7e6a2d6e3ec2/，离线预览，游戏待验。

## 12-27 概念复刻

9ee360a10ce9 按所附概念图重建大目镜、斜鼻罩、六孔阀、方排气口和肋纹罐，去除杂色。近中远与玩家 340/162/56/370 面，UV 5568、盔饰间隙 114562 项通过。

5124d49bf086 保留两张贴图，下颌底边每侧收 0.71，单眼外框收 0.24，鼻罩整组前移 0.50，双带宽 0.49/0.56。327/174/62/370 面，5598 条边和对角线误差小于 0.000001 纹素，盔饰间隙 113892 项通过。四视图在 D:/CodexBuilds/nuke1226-build/mask-fit-5124d49bf086/，调整前对照与概念版逐像素相同。交 rivers，实机待验。

## 首版安装与实机验收

guard-50 于 2026-12-26 23:23 仅安装海猴，安装记录本机 1c8889a4df40。覆盖前 121/121，覆盖后 120/120。实装 SHA256 为 4EFBDACD1D0B6AD7D3C43A9F78EF4EA26EFAE20B935F35B5277895B6AECC8040，旧 BA14C713 备份已复核。未动专服和存档。双端使用同包完整重启，无需重新入库。

1. 在测试存档里选建成且可攻的城市，记录地形、桥梁、街道和建筑。让观察者分别在 343 格、约 4 千格外观看同一玩家核爆，听约 1 秒及 11.7 秒后的轰鸣，核对闪光、震动、云罩、冲击波和约 45 秒烟帽。
2. 在半径 600 格中心、半程与圈外核对草叶、水、飘灰、云、灯光与盖革声。开关光影与 DH 检查遮挡和帧耗。检查普通地形和建筑方块未改写。
3. 生存模式戴卸头槽物品 radaraddon:gas_mask。合成上排玻璃、皮革、玻璃，下排铁锭、皮革、木炭。检查有无防护和有限滤罐，旁观步兵跑、卧、转头与进出城区，跨越 20 和 40 格看层级。
4. 以战役时钟核对 72000 刻前的守军暂停、后 144000 刻只刷步枪与机枪且补员间隔翻倍、216000 刻恢复。最后 12000 刻逐渐复原。保存重载、暂停、换维和重叠圆都要查，过期后地图保留战术灰区、无普通野战拦截。
