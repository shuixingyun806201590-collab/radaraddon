# LOADER-COMPAT-1 车组装弹机适配所有炮弹

- 状态：待做（用户 12-02：“反正要适配所有炮弹 兼容性必须要做好”）
- 执行：新开 Opus 会话；准入：能推 GitHub、能读 `origin/bench/pack-jars` 里的模组 jar 做反编译核对（jar 只读，绝不提交到主线）
- 审查：集成会话（Claude）
- 基线：`integrate-20261014@ac0ffb957`；分支 `feat/loader-compat-1`
- 部署：本卡不部署；合线后随下次构建
- 相关：[LOADER-OPEN-1](2026-11-23-loader-open-1.md)（§3.6 不变量全部继续有效）、`magazine/*`（弹匣系统已处理 More Shells 双联炮：`MagazineDualBore`、`MagazineBreechLoad`、`MagazineCannonFilter`、`MagazineAmmoFilter`、`MagazineAmmoSize`，先读、能复用就复用）、`ai/ground/gun/GroundGunLoader`
- 不许碰：Registry ID、存档键（只追加）、主通道；车组通道若必须改须在卡上写明并升版本；不改他卡文件以外的炮塔/AI 逻辑

## 1 目标（玩家看得到的）
装弹机（3×3 `crew_autoloader`、4×4 大型）下方挂着什么炮，就能装这门炮能打的**所有**弹药，不只 CBC 原版两种：
- CBC 大炮（速射炮闩）：CBC 原版全部大炮弹种 + 其他模组的 CBC 大炮弹（More Shells `big_cannon` 系列等）+ 对应药筒/装药；
- More Shells 双联炮、单管炮（各自的速射/弹匣炮闩）：它们自己的弹药（如 `cbcmoreshells:normal_ap_shot`）与药筒；
- 其他在包里、装在 CBC 炮架上的炮（自动炮、高射炮等）：逐一核对能否“车组定角装填”，能做就做，做不到的在卡上写明原因并给玩家准确提示。
放进不匹配的弹时提示要说清“这门炮打不了这种弹”，而不是“转盘满了”。

## 2 已知事实
- 现状：`CrewAmmoStore.kind` 认 CBC `ap_shot`/`he_shell`/满装 `big_cartridge`，12-02 起加了 `otherProjectile`：任何 CBC `ProjectileBlock` 方块物品（继承链含 Fuzed → HE，否则 AP）；`notRoundHint` 给出非弹原因（双联炮弹/药筒未满/非炮弹）。
- 装填只驱动 CBC 速射炮闩：`CrewQfBreech`（开闩/关闩/读膛）、`CrewBreech`、`CrewAmmoPort`；`CrewAutoloaderRules.accepts`：3×3 收全部、4×4 只收大弹（截面 ≥10 px）。
- `normal_ap_shot` 是 More Shells 双联炮弹（`...munitions.dual_cannon.InertDualCannonProjectileBlock`），CBC 速射炮闩打不了；More Shells 的 `big_cannon` 系列继承 CBC `ProjectileBlock`（Shelless 引信弹不继承 CBC `FuzedProjectileBlock`）。
- jar：`origin/bench/pack-jars` 的 `mods/createbigcannons-5.8.3edited.jar`、`mods/cbcmoreshells-0.3.7.jar`（另有 libs 旧版本，以 mods/ 为准）。

## 3 设计要求
- **兼容性按“炮闩/炮能不能吃这发”判断，不按物品 ID 白名单**：优先调用炮闩/弹药自身的接口或类型（CBC 的 BigCannonMunitionBlock / 炮闩的接收判断；More Shells 的对应类型），用类继承链或反射做软依赖，模组不在时整段安全跳过。
- 保留一个配置兜底（额外允许/禁止的物品 ID 列表），用于以后新模组。
- 转盘占用（1/2 单位）、AP/HE 分类、HUD 弹药计数、车内库存统计（`CrewAmmoStore.counts`）都要覆盖新弹种；HE/AP 之外的弹种（霰弹、烟幕、穿甲爆破等）在 HUD/选弹上要有合理归类，写在卡上。
- 每种炮闩一套装填驱动（开闩→入弹→入药→关闩，或该炮闩自己的方式），复用 `magazine/` 里已有的双联炮装填。
- §3.6 七条不变量逐条保持（尤其：弹离开弹匣的唯一条件是炮膛状态前进、不复制、中止时弹回弹匣）。
- 数据/事件类型顶层类；织进其他模组的 Mixin 不硬引 radaraddon 类。

## 4 验收（不许删改）
1. 离线测试：用 bench jar 的真实类层次，逐一列出 CBC 与 More Shells 所有弹药物品的判定结果（收/不收、归类、单位数、对应炮闩），表格写进卡；任何“不收”都有原因。
2. 回归：`test_crew_rules.py` 全过；新增测试至少一条在旧代码上失败。
3. 不复制：每种炮闩的装填各有一条“开火后炮闩递回空药筒/弹壳时不当成被拒”的测试。
4. 提示：放入不兼容弹时的提示文本准确（中英文）。
5. 游戏内检查清单（交整合）：CBC 速射炮、More Shells 双联炮、单管炮各装 3 种弹并开火；装弹机拆除/区块卸载中途中止不丢弹不复制。
6. 编译：本卡不能本机编译时写明，由集成会话安排 Windows 构建。

## 5 自检
- [ ] 已推送，提交号
- [ ] 第 4 段逐条结果，失败照实写
- [ ] 未提交任何第三方 jar

## 6 记录
- 12-02 用户改为“直接由你来做”，集成会话自做；炮型顺序（用户选“全部都要”）：双联炮 → 高射炮 → 鱼雷管/火箭架。
- 第 1 步（双联炮）：`CrewQfBreech` 兼容 More Shells 双联炮速射炮闩（同 API，隔离在 `CrewQfBreechDual`，未装该模组不加载其类）；读膛认双联炮弹；`fits` 保证双联炮弹只进双联炮闩、CBC 弹只进 CBC 炮闩；转盘接收双联炮弹（`CrewAmmoStore.dualRound`），选弹只挑当前炮能打的（`fitFor`）。已核：双联炮用 CBC 药筒（`DualCannonMountPoint.loadCartridge` 收 `BigCannonMunitionBlock`）。test_crew_rules 540/0；未编译未实机。
- 已知：`GroundTurretMount` 在 TAOV 炮架上直接强转 `MountedBigCannonContraption`，炮架上是双联炮时会抛 ClassCastException（既有问题，AI 炮手路径，未改）。
