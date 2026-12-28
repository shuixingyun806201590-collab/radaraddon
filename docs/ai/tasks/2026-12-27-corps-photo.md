# 海猴城市驻防实拍 · corps1227

Codex，D:/CodexBuilds/corps1227，integrate-corps-photo-1227。基于地面合线 375784f166c9（含 987fb6c5ef49、T6、日报、性能 110）。地面本轮由 ground-iff 独立交付。12/28 09:07 主线指定四军团转交 1228 统一合线，后勤出联合测试包，主线统一组包安装。本分支不单独覆盖。与后勤、武直共改 OperationScreen，保留其 HeliMap、SupplyLayer 和三参构造。

## 范围与验收
- 只改 OperationScreen.defenseCard 和 textures/gui/corps 下四张 PNG。各卡按实际尺寸取以中心为原点的 16:9 等比例 UV，文字区上下分别压暗。沿用徽章（含 BionicBadge.ICON）、编制、说明与矮屏降级。无协议、战役逻辑、存档或蓝图改动。
- 本机 D:/CodexBuilds/corps-set/CardChecks.java 提取卡片方法核对 165780 组几何条件，包含宽屏、窄屏、不同描述行数、裁切居中与无拉伸。真实面板另用封存候选跑四种 CityDefense 组合。
- 真机取材仅用 TK-017 的 Forge + VS2 单人隔离世界。场地和阵位在游戏内布置，GroundTankSpawner 装配实车，SoldierMob 按班组装备，CampaignLiftPlane 调用原运输机，ParachuteEntity.deploy 展开圆伞。观战相机隐藏 HUD、手、字幕、友军名牌、载具线框。游戏内加雾、粒子、轻景深和抗锯齿，Screenshot.grab 原始 PNG 原字节入库，未生成、拼贴或绘制模型。隔离拍摄工具、额外依赖及临时世界均不随包发布。
- 原片及机位记录在本机 D:/CodexBuilds/corps-set/corps*/ 的 PNG、q*.txt、take.txt。仿生取 corps5/mist.png，S50 完整度 100%，牧蜘者 5、灰雾行者 6，雨雾与战壕，青色光源和粒子作信标提示。

## 隔离环境排查
- 早期有玩家就绪及 WSL 互操作超时，corps5 取片后交互异常，保留原片和事件记录，未认定该轮为正式包验收。corps3 仅 hideGui 仍有友军叠层，后续在隔离工具内关掉。
- corps2/4 的 IL-76 触发 CopycatByteBlock 模型数据异常。隔离客户端仅在槽表异常时按蓝图 32 块、112 个已启用子格的同一种 railways 浅灰切纹金属材质恢复槽位。corps5 道路与 corps9 空降的最小依赖缺块，废弃这些原片。补实包依赖后 corps10 卡在 Create ModelSwapper 批量枚举，终止确认属于本任务的客户端，下一轮仅为场景蓝图实际使用的 Copyfoxies 状态执行替换。
- corps11 玩家保护退出，确认 Windows 探针空闲后换 ID。corps12 在 fae87310d7f9（3096648F）中加载 22+16+5 种 Copyfoxies 状态，IFV8 质量 121005 kg，机鼻、翼面与车身恢复。空降机位用原 IL-76 蓝图固定斜飞姿态，真实伞兵按分层高度布置，原生开伞降落并复位。最终取 corps12/descent.png，六伞在画面内，另一个在画外，与池回收的 PNG 哈希一致。地面另拍，避开邻景与阴影。
- corps13 取消相邻空投、S50 布景，抬高校场，镜外补光。13 人摩托化班按 WALK 姿态跟进，IFV8、N-54 收到 GroundDriveIntent，首段 z 约 2 → 7.81、−11.78 → −4.68，取短停重发车令前一帧所在的 return.png，保障两车完整。近卫坦克师以 N-1000 和 Z90M 为主角，游戏内越坡后继续给进，取 push.png，含土粒与尾尘，不含炮口火光。N-90M 在后阵，未作为近景展示。两图均与池归档文件逐字节相同。

## 交付
- 功能 e01e96b49ff0（仅四图与卡片），推送 GitHub 并登记，已通知主线、后勤、地面与 T6。申请在 test-factory07-logistics-1228 联验，确认 94d41a637d0e 含本提交；该合线另含后勤、工厂、远景、武直、性能等，供测试，不从该分支部署。
- 1600×900 原片 SHA-256 前 12 位依次为 motorized 4000855FC0D0、mechanized 948936A1B051、air_assault CB823BFEAF7A、bionic AA20D4640302。所有原片按原字节复制到 textures/gui/corps，未覆盖同名徽章。
- workspace.py check 的预算与感知检查通过，整体验证受历史 2026-12-17-crew-controls 卡片中本机 release-5aa1403d534c 旧 jar 链接失效影响，DH 反射检查未配置，未改无关文档。

## 驻防 UI 复验
- 联合候选 94d41a637d0e / 25A37F97 和 199436cd7606 / 14AC72D6 均已核对提交、封存三项、无明文内核类、T6 徽章原样、四图与游戏原片逐字节一致，不含相机。前者核对时 188/188。后者在合线后新增武直 1a1ab8291654、867ef4061c34、f26abc1147f4 和观瞄 be4a1e53a0a1，留给主线合入。这些包都只用于测试。
- corps7 只在帧末调 render，截到世界而非面板。corps14 实际打开 OperationScreen 后测试工具在 Post 再调一次，出现底层标签压字，不能排除重复绘制影响。新增 5b184454dfa3 把卡片放到前景 Z=400，在面板前后提交缓冲，卡片外框不透底，图上仍是半透明渐变。已推登记并通知主线、后勤、武直。
- 定向复验使用独立测试副本。取 199436cd7606 的 OperationScreen 合入 5b184454dfa3 的差异，javac 与 FART 重映射，仅替换该界面类及编译器生成的枚举映射，改清单标识为 private-ui-check（DC922196），不能部署。隔离客户端仅设置城市与悬停位置，在 ScreenEvent.Render.Pre 让正式界面每帧只绘一次。
- corps15 排队交接触发 TK017_PROBE_FAILED，确认 Windows 互操作恢复且玩家离线后换 ID。corps16 回执成功，四个原始截图与测试池归档哈希一致，已复核 GROUND、MOBILE、GUARD、HUNTER 的 1600×900 实机界面（GUI 534×300）。机位与素材见本机 D:/CodexBuilds/corps-set，验收图为 corps16/ui0.png 至 ui3.png，SHA-256 前缀依次 80E49D8C、B3DC384F、B73D4D27、ADE120CF。两格顺序和徽章正确，文字无重叠和底层地图穿透，空降与雨雾场景能辨认。已退出并交还槽位。
- 5b184454dfa3 含全部功能，交主线最终合流、封装和安装。单独的 199436cd7606 只含第一笔 e01e96b49ff0。此会话没有覆盖海猴、专服、玩家配置或存档。正式包更新后需完全重启，无须重新导入蓝图。
