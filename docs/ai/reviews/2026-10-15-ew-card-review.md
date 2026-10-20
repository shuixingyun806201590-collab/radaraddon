# EW-01 / EW-02 / EW-06 审卡记录（2026-10-15）

- 审查：Claude Opus 5.5（不是写卡会话）；依据 [REVIEW](../REVIEW.md)。
- 对照代码：`origin/integrate-20261014@b1008b4`（= 卡头基线）。
- REVIEW 第 1 步：origin 上没有 `ew01-identity` / `ew06-insurance` 分支，第 6 段全空——**无交付物**，所以这次是开工前审卡：核对第 2 段事实，把第 4 步"找真问题"用到第 3 段设计和第 4 段验收上。第 2、3、5 步等交付后再做。
- 严重度：阻断 / 高 / 中 / 低。每条格式：场景 → 错误结果 → 修法。

## EW-01 构建身份 + 正式化 —— 修后开工

第 2 段事实：`build.gradle:7/11/52`、`mods.toml:3/8/10`、8 个协议常量、`RadarAddonNetwork.java:503`、`WorldTelemetry.java:77`、`workspace.py:139/178`，全部属实。

1. **中 漏了一个通道。** `bread/MianbaosModernwarfareMod.java:61-66` 注册了第 9 个通道 `radaraddon:bread_mw`，`PROTOCOL_VERSION="1"`，是 private 常量 → 身份行少一个协议，以后这个通道升版本，三包能对上什么就又只能靠猜。→ 修法：加 `bread=1` 和对应 getter；验收 1 的期望行同步改。
2. **中 `writeBuildInfo` 可能被判 up-to-date。** Gradle 的规则：只声明了 outputs、没声明 inputs 的任务，输出没变就跳过。场景：提交 A 构建一次，再提交 B 重新构建 → `build.properties` 里仍是 A → D 段的核对会拒记，部署卡住（不会静默出错，但会挡住 EW-02）。→ 修法：第 3 段写死 `outputs.upToDateWhen { false }`（或者把 `.git/HEAD` 和它指向的 ref 当 inputs）；验收 3 加一条"连续两次提交分别构建，commit 都跟着变"。
3. **中 遥测里还有旧身份。** `debug/WorldTelemetry.java:289-290` 写死了 `"mod","1.5.5"` 和 `"proto","268"`。玩家一进世界，遥测头就报旧版本、旧协议，这正是本卡要消灭的"一个包好几种说法"。→ 修法：改成从 `BuildIdentity` 读 version/commit，主协议用 `RadarAddonNetwork.protocol()`；列进第 3 段 B。
4. **中（要用户确认）许可证的来源问题。** `bread/BREAD_PORT_README.txt:1` 写着 "Verbatim bread munitions … port"，`bread/init/*` 文件头是 MCreator 生成的。如果这部分不是 milukuT 本人写的，整包标 ARR、`authors="milukuT"` 等于把别人的代码一起声明成自己的，也不一定被原许可允许再分发。另外，已经按 MIT 发出去的旧版本没法追溯收回。→ **用户已答（2026-10-15）**：bread 移植自 jhf13 的模组「面包军火库」。修法：LICENSE 把 `bread/` 单列出来，写明版权归 jhf13、不在 ARR 范围内；mods.toml 加 `credits="Bread munitions ported from 面包军火库 by jhf13"`；README 署名。**许可已有（用户 2026-10-15）**：jhf13 在聊天中同意随意使用，并提供了源码。LICENSE 写成"`bread/` 经 jhf13 许可使用，版权归 jhf13"即可。聊天记录由用户截图或导出，自己离线保存（不入库），作为许可凭证。
5. **低** 第 3 段 A 只写了 git 不可用时 commit=unknown，没写 dirty 填什么。→ 同时写 `dirty=true`，和 `load()` 读失败时一致。
6. **低** "`commit` 与 `--commit` 前缀不一致"没规定方向。→ 写死：`--commit` 至少 7 位，判定为 `full.startswith(jar12)` 或 `jar12.startswith(arg)`。
7. **低** `AGENTS_DEV_ENV.md:24` 还写着"推断提交须写明「推断」"，和 `--commit` 改成必填冲突。→ D 段除了同步产物名，这条规则也一起改。
8. **低** 语言值是带后缀的，例如 `Radar Addon: Hull`、`雷达附属 · 舰体`（`en_us.json:996-1000,1322`，`zh_cn.json:1050-1054,1388`）。→ 写明只换前缀（`Early Warning: Hull` / `预警线 · 舰体`），不要整串替换。
9. **低** `settings.gradle:10` 里 `rootProject.name='radar-standalone'`，manifest 的 `Implementation-Title` 跟着它，所以仍是旧名。→ 写明是保留还是改。

TK-001 不变量：本卡按"身份行 + 部署日志提交号"判断版本，不靠类是否存在，符合"无效试法"一条。

## EW-02 构建部署 —— 修后开工（等 EW-01 合进整合线）

1. **高 在共享工作区 `D:/5` 里 detach checkout。** 多张卡记录过 D:/5 里有其他会话没提交的改动，例如 `2026-10-13-ds-learning-b2-fix.md:17` 写着"候选含共享工作区其他既有改动"。第 2 步 porcelain 非空时，执行者很可能 stash/reset 掉别人的工作，或者带着别人的改动构建。另外 `.gitignore` 是白名单，`libs/` 和 `tools/seal/` 都不入库（`git ls-files libs` 为 0），新开的 worktree 没法跑 sealCores，所以不能简单让执行者"换个干净目录"。→ 修法：写死"porcelain 非空就停，写进第 6 段；不准 stash/reset/`checkout -- .`"。或者给出专用目录方案：`git worktree add D:/5-ew02 <sha>`，再用 `mklink /J` 把 `libs`、`tools/seal` 挂进去。顺带在第 7 段注明：`dirty=false` 不覆盖封存工具本身的版本。
2. **中** 第 6 步在 detached HEAD 上提交 deploy-log，整合线如果已经往前走了，推不上去。→ 改成：拷完 jar 后先 `git switch integrate-20261014 && git pull --ff-only`，再跑第 5 步工具，只提交 `docs/ai/deploy-log.md`。EW-01 的 D 段让协议列读 jar 内身份行，切分支不影响记录内容。
3. **中** EW-01 验收 5 写着"交 EW-02 实测清单"，但 EW-02 只检查了日志行。模组列表显示 Early Warning 1.0.0、旧存档照常进、F3+C 10 秒后崩溃报告含 `Early Warning build` 段，这三项现在没有落点。→ 加进第 7 步，或者在第 4 段明确列入交给用户的实测清单。
4. **低** 验收写死了 `main=356 eo=4`。如果 EW-01 合并前整合线又升了协议（比如 G4 合进来），验收就和事实冲突。→ 改成"与基线源码常量一致（预计 main=356 eo=4）"。
5. **低** 第 4 步只删 `radar-standalone-1.5.5.jar`。如果 mods 里还有别的 `radar-standalone-*.jar`，EW-01 的同 modid 检查会报错。→ 写明遇到这种情况就停下报告，不要自己删。

## EW-06 保险刷船热修 —— 驳回（卡），重写第 3、4 段后复审

第 2 段行号核对：1021/1080/1099/726/598/690/876/801/1239/1301、`FullShipIO.java:148` 都属实。**`buy` 那条写错了**，见第 2 条。

1. **阻断 船换了 id，规则 6 就当它被击毁了。** 场景：投保 S → 出库得到 X（live=X）→ 再入库（`store`，`ShipYardOps.java:690` 生成新 storageId S2，`bp.sourceShipId=X`，X 被删）→ 再出库得到 Y → 理赔。规则 2 查不到 S；规则 3 live≠0；规则 4 找不到 source==X 的记录（S2 出库时已从库里移除）；规则 5 VS 里没有 X；走到规则 6 → `ALLOW_DESTROYED`，Y 还在，又白得一条船体。同类路径：S2 上架卖给小号（`buy` 直接在世界放出 Y）、离线自动回收 `reclaimWorldShipToOwnerVault` 后再出库、`vs2/PhysAutoRemediation.java:254-267` 排障（捕获→删→重放，船 id 变了）、`deadlystrike/DsRtbExchange.java:232` 删旧船。这个项目里"船还在、id 变了"的路径很多，规则 6 却把"查不到这个 id"当成"被击毁"。验收 1–10 全过也挡不住这条。
   → 修法（推荐 a，写死进第 3 段）：
   (a) **要正面证据才赔。** `VS2ShipOps.deleteShip` / `ShipDamageEvents.lost` 被调用时，如果某张保单的 live==id，就把 `ShipLostReason` 写进保单的新键（比如 `lost`）。规则 6 只在 reason=SUNK 时放行；DELETED_BY_SHIPYARD、UNKNOWN、DISCARDED 或者没有记录，一律拒。这样默认是拒的，所有换 id 的路径自动落进"拒"。注意 `ShipDamageLedger` 只在内存里，停服、卸载世界会清空（`ShipDamageEvents.java:102,107`），所以必须写进保单才能跨重启。
   (b) 在每条"捕获→放出"路径上转移 sid/live，船转到别人手里就作废。路径多、容易漏，不推荐。
   补验收："出库→入库→再出库后理赔 → 拒"；"出库→入库→上架→小号购买 → 拒"；"排障重放后理赔 → 拒"；"被击沉（SUNK）→ 允许"。
2. **高 第 2 段事实错误。** `buy`（966）并不把船放进买家库，而是直接在世界里放出、不绑定任何人（`ShipYardOps.java:965` 注释、`:1004-1005`，提示"已生成在头顶上方（未绑定）"）。所以验收 3 的"买家库里有 sourceShipId 记录"这个场景根本不存在，测的是一条假路径。→ 修法：改正第 2 段；验收 3 改成"上架卖给小号 → 小号得到世界船 Y → 理赔拒"（第 1 条的修法 a 能覆盖）。
3. **高 `ALLOW_WRECK` 能刷方块。** 原船在世界里且归本人时，理赔会删掉它，换一条按投保时冻结的蓝图生成的完整空仓船体。场景：投保 → 出库 → 拆下炮和贵重方块自己留着 → 理赔 → 得到一条完整的新船体，等于把拆下的方块复制了一份。→ **审查者定（用户 2026-10-15 授权"看你自己决定"）**：
   - 删掉 `ALLOW_WRECK`：原船还在就拒，和第 1 段目标"原船在世界里就拒赔"保持一致。
   - 只赔"被别人击沉"：`ShipDamageEvents.lost` 命中保单的 live 时，往保单写入 `lost`（原因）、`lostBy`（攻击方船 id / 开火玩家，取 `ShipDamageLedger` 600 tick 窗口）、`dmg`（`damageRatio`）。规则 6 必须同时满足：原因 = SUNK；攻击方存在，且其船主或开火玩家不是投保人（AI 船算外人）；`dmg ≥ 0.3`。
   - 这样"先拆再自沉"、自己打自己、换 id 都会被拒。剩下的风险是找小号来击沉，成本是每 2 天只能赔 1 次加上保费，可以接受，写进第 7 段。
   - 补验收："原船在世界里且归本人 → 拒"；"SUNK 但没有攻击记录 → 拒"；"SUNK 且攻击方是本人的另一条船 → 拒"；"被 AI 击沉、dmg≥0.3 → 允许"。
4. **高 先放出、后删除。** 现在的理赔先放出新船体（`:1114`），再删残骸；删除失败只记一行审计"删失败已解绑"（`:1159`），保单照样消耗 → 原船解绑后留在世界里，新船体也发出去了，就是刷船。卡上"删船失败沿用现有审计"把这个问题原样保留了。→ 修法：`ALLOW_WRECK` 改成先删（含伴生船）再放出；删除失败就拒赔，保单不消耗。删除成功但放出失败时，保单记一个"待放"标记，下次直接补发，不再重新判定。
5. **中 "VS 未加载"这个分支其实不存在，而且查询失败会被当成"船没了"。** `VS2ShipOps.findOnServer` 调的 `VS2ReflectionHelper.getShipById` 会查 `getAllShips`，里面包括未加载的船，所以返回 null 只说明"查不到"。但 VS 反射失败时，`getAllShips` 返回空表（`VS2ReflectionHelper.java:1171-1191`），规则 6 会把它当成"已无此船"直接放行，等于出错时默认赔。→ 修法：规则函数的输入区分"存在 / 不存在 / 查询失败"三种，查询失败一律拒。
6. **中 验收 4 和设计对不上。** 转让给小号后小号出库，`retrieve` 只更新库主（这时是小号）的保单，原主保单的 live 还是 0 → 先被规则 3 拒掉，而卡上写的是"规则 5 归属已变"。去掉规则 5 这条用例照样通过，"去规则即失败"的演示做不出来。→ 按修法 a 重新确定每条用例由哪条规则负责。
7. **低** 真实 MC 里 `CompoundTag.getUUID` 遇到缺键会抛异常，所以 `load` 要先 `hasUUID("sid")` 再读。测试桩的 `getUUID` 缺键时也要抛，否则"旧档读入不抛"这条验收证明不了什么。
8. **低** 规则 1 退保费：先作废保单并 `setDirty`，再退费、记审计，防止中途出错后能重复退。

终审（代码）仍由卡头写的 Fable 5.1 做；本记录只管卡。

## 改卡记录（2026-10-15）
- 用户指示由本审卡会话按以上意见改 EW-01 和 EW-06。
- EW-01 已改定，按原结论不再复审。
- EW-06 v2 有一处和上面不同：玩家船被打沉不会产生 SUNK（`AiCombatMass.java:71` 只给 TAOV AI 船发），所以第 3 条的"只赔 SUNK"做不到，改成"船已不在（ShipPresence=ABSENT）+ 本模组没删过它（gone=false）+ 外人打碎 ≥30% 方块（订阅 `ShipDamageEvent` BLOCKS）"。代价是 CBC、TAOV 鱼雷造成的击沉暂时不赔，已写进卡第 7 段。
- EW-06 v2 由本会话写成，要另一个会话复审卡。
