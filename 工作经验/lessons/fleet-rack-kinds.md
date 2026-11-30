# 舰队目录弹共用面包 rack kind → 火控武器栏合并 / 同名同射程

- 状态：源码修复 + 替身测试已验证；游戏待验
- 适用范围：`fleet/` 发射架、舰载/机载火控武器栏、DS AI；integrate-20261014 起；2026-10-26
- 检索词：重型舰空 垂发防空 绑在一起 巡航导弹 同一行 rackKind kind 12 kind 5 武器栏合并 SM-6 面板
- 来源：[FCR-W1 卡](../../docs/ai/tasks/2026-10-26-fcr-weapon-split.md)；`tools/ai/test_fcr_weapon_split.py`

## 事实与根因
`FleetRound.rackKind()` 把新弹映射回面包码（S-400/PAC→12、SM-6/ESSM/反舰→5、ARM→15、AAM→17）。火控列表按 `kind+自定义名` 分组、名称/射程/安全距都按 kind 查表，所以新弹与面包弹并成一行、显示面包名和面包射程。

## 修复与无效尝试
- 新码只追加（60–77，避开 0–48 与 DsWeaponSlot 50–52），集中在 `FleetRackKinds`；**所有行为判定先 `FleetRackKinds.base(kind)`**，名称/射程/图标/HUD 标签按自有码。不变量：`base(rackKind()) == legacyRackKind()`。
- 不能只改 `rackKind()`：`MunitionLoadHud.fireReady` 对 12 看油量字节（舰队 SAM 忙时为 0），不归一会让忙/空发射架显示可发；`DsWeaponSlot`、`AcmKinds`、FCR/机载发射的 ARM（15 免锁）与 14/17 远距主动、`RackTune`、机械臂点都按数字判断。
- 漏改检测：测试从生产源码抽出全部 is*Kind 谓词逐码比较 `P(k)==P(base(k))`；删掉任一处 base() 会失败。
- SM-6 开盖 30 tick 才出弹，FCR 当场近旁搜弹会错绑；改走 `exactHandoff()`（SamRadarLink）。

## 下次如何验证
1. 新增舰队弹：在 `FleetRackKinds` 追加码与表行，跑 `test_fcr_weapon_split.py`（码唯一、base 与 legacy 一致、射程与 FleetRound 一致）。
2. 新写按 kind 数字判断的代码：先 `base()`；把谓词放进 LaserPodRackScan 才会被测试覆盖。
3. 改列表/挂架字段：升主协议，核对包数（251）。

## 定位入口
`fleet/FleetRackKinds`、`fleet/FleetCellState`、`fleet/HeavySamReadout`、`client/screen/HeavySamPanel`、`network/FcrWeaponActionPacket`、`LaserPodRackScan`。

## 2026-12-01：复合挂架导入弹与冷离架
- 复合轨道状态保留独立80～84身份；行为再映射13/16/16/20/5。单架原有身份不变。新反舰弹若直接复用60并按roundId创建，会误生成舰射HARPOON；复合架须按RackRound精确创建AIR_MEDIUM_ANTISHIP，掉落与HUD图标同步保留原物品。
- Fleet巡航实体共用父类trail，不能只加渲染过渡：出生前标记复合架释放，先走AamDropSafe冷离架，再由Cruisemissiletrail执行落体抑制和点火；Fleet渲染接同一RackReleaseVisualClient。普通舰射/单架不加此标记。
- 证据：[本轮卡](../../docs/ai/tasks/2026-12-01-combined-rack-new-rounds.md)。资源165424组合；真实Java导轨快照/选择41356组合及五种编解码通过；原离架安全回归通过。实机帧间效果、专服与资源加载开销待验。
- 旧test_fcr_weapon_split的断言未涵盖后来追加的Sea Sparrow、空射反舰弹和rail尾字段，需更新精确断言；不能通过改回生产格式让旧测试通过。
