# BREAD-B2A-2 APS 发射器外观随弹药数 / 开机状态变化

> 给执行者：这张卡就是你的提示词。小卡，只动外观，不动 [BREAD-B2A](2026-11-24-bread-b2a-rpg-aps.md) 的拦截判定、性能、存档数据。第 4 段验收不许删改。

- 状态：已推待对验收（整合会话）
- 来源：用户 11-24（B2A 终审后）："有些 aps 模型是可以动的注意哦"。B2A 只接了"开 / 关"两套模型，jar 里另一套会变化的模型没用上
- 执行：新 Opus 会话（云端）或 B2A 原实现会话；允许替代：无
- 准入：能推送 GitHub；能跑 TK-017 容器真客户端并截图
- 审查：整合会话对验收清单（外观卡，策划会话不审）
- 基线：含 B2A 的整合线 `integrate-20261014@10cd09c57`（开工时写死）｜分支名：`feat/bread-b2a2-aps-models`
- 部署：本卡不部署；合线后由 Grok 部署
- 相关技术卡：TK-ART-001（只看验收方式）；TK-017
- 不许碰：`bread/hardkill/BreadApsRules`、`BreadApsEngage`、`BreadApsThreats`、`BreadApsEligibility`（判定 / 性能一行不改）；方块实体 NBT 键；已有方块状态属性 `facing`、`powered` 的名字与取值；网络协议

## 1 目标与玩家可见结果
看 APS 发射器就知道还剩几发、开没开机：装一发多一枚弹，打掉一发少一枚，打光是空架子；开机和关机外观不同。

## 2 已证事实
- 面包 jar（SHA256 `1642fbd6…`）的方块状态只按 `facing` + `powered` 切两套模型（`models/block/aps_type_N_色[_0]` → `custom/aps_xing_on/off…`、`apser_xing_on/off…`、`apssan_xing_on/off…`）。**jar 里没有 APS 的方块实体渲染器，也没有转向 / 追踪动画**；"会动"指的是外观随状态换模型。
- jar 里另有一整套**没被任何方块状态引用**的细模型（元件数 39–87，比在用的 22–27 细，能看到弹）：
  - 一型（容量 2）：`apswu_dan_yao_色`（无弹）、`aps_fa_色`（1 发）、`apsliang_fa_色`（2 发），后两者有 `…qi_dong_色`（开机）版。
  - 二型（容量 4）：`er_xing_apswu_dan_yao_色`（无弹）、`er_xing_aps_{1,2,3,4}fa__色`，各有 `…色qi_dong_`（开机）版。
  - 三型（容量 2）：`aps_san_xing_wu_dan_yao_色`（无弹）、`aps_san_xing__fa_{wei_qi_dong,qi_dong}_色`（1 发 关 / 开）、`aps_san_xing_{wei_qi_dong,qi_dong}_色`（2 发 关 / 开）。
  - 色 = `lu_se_`（绿）/ `sha_se_`（沙）。另有 `apsdan_yao_`（弹药物品）、`apshitbox` 等。
- B2A 已把这些 `models/custom/aps*` 文件全部搬进 `assets/radaraddon/models/custom/`，但方块状态仍只接两套（`blockstates/aps_type_*.json`）。
- 细模型的高度（最高 14–14.6）与在用模型（15–18.5）不同；贴图引用是否齐全没核。

## 3 设计（定死）
- `BreadApsLauncherBlock` 加一个整数方块状态属性 `rounds`：一型 / 三型 `0..2`，二型 `0..4`（两个 `IntegerProperty` 常量，按容量选）。默认 0。旧档里没有这个属性的方块读入后是 0，由下一条纠正。
- 同步：`BreadApsBlockEntity` 在弹药数变化处（装弹、`spendRound`）和 `onLoad`（服务端）把 `rounds` 设成物品栏实际数量（`setBlock(…, 2)`，值没变不设）。物品栏仍是唯一真相，`rounds` 只是外观镜像，判定代码不读它。
- 方块状态 JSON：`facing × powered × rounds` 全部写出，映射到上面的细模型；`rounds=0` 不分开关都用无弹模型。给每个细模型补一个 `models/block/` 包装（parent + 贴图 + `render_type`），照现有 `aps_type_N_色.json` 的写法。
- 碰撞 / 描边盒按细模型高度核一次，差得明显就改 `getShape`（只改外形，不改放置规则）。
- 细模型缺贴图或在游戏里明显是废稿（破面、错位）→ 该型退回现有两态模型，并在第 6 段写明哪一型、截图为证；不自己补画。
- 物品模型不变。单兵部署型不动。
- 明确不做：朝来袭方向转动 / 追踪动画、发射瞬间的动画帧、方块实体渲染器（jar 里没有，另议）。

## 4 验收（不许删改）
- 容器截图（每型绿 / 沙各一组）：关机 0 发、关机满弹、开机满弹、开机拦掉 1 发后——四张外观两两可分辨，弹数与物品栏一致。
- 装弹 / 拦截后外观在同一刻更新；退出重进世界外观仍对。
- 用 B2A 版本存的世界（方块没有 `rounds`）读入 → 弹药数、开关状态不变，外观在加载后变成正确弹数，日志无方块状态解析错误。
- 回归：B2A 容器 B1（正面拦 2 发后关机）、B4（船上转向）各跑一次仍过；`BreadApsRulesTest` 不变。
- 四个朝向模型朝向与 `facing` 一致（弹口朝前）。
- 本机实机：光影下看得清弹；船上（VS）外观同样随弹数变。

## 5 自检
- [x] 已推送，提交号：见交付消息
- [x] 编译通过（容器台 javac）；截图 `docs/ai/tasks/evidence/bread-b2a2/`
- [x] `不许碰` 列表文件 diff 为空；协议 / NBT 未改；方块状态属性只新增 `rounds`
- [x] 退回两态的型号：无

## 6 结果（执行者填）
执行：B2A 原实现会话 session_01AcTM7Qutj3gfnbPZcJ9prU，分支 `feat/bread-b2a2-aps-models`。
**改动**：`BreadApsLauncherBlock` 新增方块状态属性 `rounds`（`ROUNDS_2` 0..2 给一型 / 三型，`ROUNDS_4` 0..4 给二型；属性在 `Block` 构造里建表时还拿不到字段，用 `ThreadLocal` 把容量从构造参数递进去），默认 0，放置时 0。`BreadApsBlockEntity.syncRounds()`：装弹（`addRounds`）、扣弹（`spendRound`）当场把 `rounds` 设成物品栏实际数量（`setBlock(…, 2)`，值不变不设）；`onLoad`、`setChanged`（漏斗 / 命令改槽位）以及"别人用旧副本写了方块状态"（`setBlockState` 覆写里比对）三种情况用 `server.execute` 推迟一拍再对齐——后者是 `BreadApsEngage` 打光后用 tick 开头的旧状态写 `powered=false`，会把 `rounds` 写回旧值，`BreadApsEngage` 在不许碰名单里，所以在方块实体侧纠正。判定代码不读 `rounds`。`BreadApsRules/Engage/Threats/Eligibility` diff 为空；NBT 键、`facing`/`powered`、协议未动。
**模型**：jar 里细模型没有贴图引用、jar 也没有对应贴图；仓库里此前已有一套 128 像素贴图和 `models/block/aps*_roundson`、`second_aps_*`、`third_aps_*` 包装（他人所做，被本模组自有 APS 用）。为不动别人的文件，新写 38 个包装在 `models/block/bread_aps/t{型}_{色}_r{弹数}[_on].json`（parent 指 `custom/` 细模型，贴图照那套现成包装的配对，`render_type: cutout`），6 个 `blockstates/aps_type_*.json` 改为 `facing × powered × rounds` 全写出（一型 / 三型 24 条、二型 40 条），`rounds=0` 不分开关用无弹模型。物品模型、单兵型、基座不动。碰撞盒没改：细模型最高 14.1–14.6、旧模型 15–18.5，都在整格内，差不明显。没有退回两态的型号。`python tools/ai/check_model_textures.py` → `model textures: ok`。
**编译通过**：容器台 javac（同 B2A），零错误。整模组未编。
**运行已验（容器 TK-017）**：`TESTS=-Dapslook.test=true` → `APSLOOK_TEST done: 8 pass, 0 fail`；截图 `docs/ai/tasks/evidence/bread-b2a2/apslook-{t1,t2,t3}_{green,sand}.png`（每张从左到右：关机 0 发、关机满弹、开机满弹、开机满弹后扣 1 发；关机红灯、开机绿灯，无弹空架，满弹 / 少一发可分辨）、`apslook-facings.png`（二型满弹，北 / 东 / 南 / 西，弹口朝向与 `facing` 一致）。同刻更新：放置、装弹、扣弹当刻 `rounds` 与槽位一致（6 型色全过）；打光后旧副本写回 → 下一拍纠正为 0；人为写 `rounds=0` 盖在 2 发上 → 纠正为 2。**旧档**：用 B2A 终版源码（`7eeb99b52`，无 `rounds`）编测试模组写一个世界（六台不同弹数 / 开关），再用本分支读同一存档 → `APSSAVE_READ done: 6 pass, 0 fail`（弹数、开关不变，`rounds` 加载后等于弹数，日志无方块状态解析错误）——同时覆盖"退出重进外观仍对"。**回归**：B2A 容器整套 `APS_TEST done: 15 pass, 0 fail`（含 B1 正面拦 2 发后关机、B4 船上转向）；`BreadApsRulesTest` 27/0、`BreadApsEligibleTest` 14/0 不变。
**运行待验**：本机实机——BSL 光影下看清弹；VS 船上外观随弹数变（容器 B4 的船上 APS 走同一套同步，但没截图）。容器日志里 `aps_basic_green` 的父模型 `create_no_touching:custom/aps_auto_yaw` 缺失警告是 B2A 前就有的他人文件问题（第 7 段），本卡未动。

## 7 风险与未知
- （执行者）`models/custom/apsji_zuo_lu_se_.json`（绿基座）父模型指向未安装的 `create_no_touching:custom/aps_auto_yaw`，容器日志有 `Unable to load model` 警告；元件仍由子模型给出、截图里基座正常显示。他人文件，未改，需要的话另开小卡。
- 细模型在 jar 里没被引用，可能是作者没做完的稿；以容器里实际样子为准。
- "会动"若用户指的是别的（例如发射器转向来袭方向），本卡不覆盖，需要用户再说明。

## 8 审查结论
