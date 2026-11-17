# ROT-2b 巨型转管机炮游戏实现（单独搭接轴 / CBC 火炮底座 / TAOV 结构炮塔）

- 状态：P1、P2（CBC 火炮底座 + TAOV 开火 / 补弹）已推；容器真游戏 P1 12 + 3、P2 10 + 2 项过；未 Gradle 编译
- 来源：用户 11-17 看完第 9 轮两种用法后说“开始实现”；又说用的炮和炮弹（CBCMS 炮管、标准炮弹）在包里很早就有了。设计与规则见 [ROT 卡](2026-11-17-rot1-rotary-cannon.md) §第九轮、`docs/ai/assets/cbc_rotary_cannon_20261117/giant/README_CN.md`、`kit_rules.json`。
- 执行：Claude Opus 5.5（本会话）
  - 准入：能推 GitHub；容器有 TK-017 真游戏（Forge 47.2.0 + Create 0.5.1.j + CBC 5.8.2 + VS 2.3）；
  - 没有 Gradle 依赖（无 `libs/`），也没有 1.20.1 版 CBCMS：容器测试用替身方块和替身炮弹，只证明我们自己的代码路径。
- 审查：整合会话 `session_01SwoeVDMmcxhb1tnsJRg9fP` 指定（11-17 转达用户：独立审查改开 Opus 5.5 子会话，不再开 Fable）；新增 Registry ID、P2 混入 CBC 炮座，按 B 档最高或 A 档。
- 基线：`feat/rotary-cannon`（自 `integrate-20261014@0ef60b5f`）｜分支：`feat/rotary-cannon`
- 部署：不部署（交整合会话合线、编译）。
- 相关技术卡：[TK-013 CBC 大炮](../../../工作经验/tech/TK-013-cbc-cannons.md)、[TK-010 TAOV 结构炮塔](../../../工作经验/tech/TK-010-taov-tank-turret.md)、[TK-017 容器真游戏](../../../工作经验/tech/TK-017-real-game-test-in-container.md)
- 不许碰：
  - 主通道 `RadarAddonNetwork`（不加包，同步走方块实体数据和 `blockEvent`）；
  - 已有 Registry / NBT / SavedData；
  - CBC / CBCMS / TAOV 弹体；
  - 光矛。

## 1 分期
- **P1 单独搭**（本期）：
  - 方块和成型：方块注册；按 `kit_rules.json` 的规则扫描结构并给中文提示；成型 / 拆散（CBCMS 炮管换成占位方块，拆散时原样放回）。
  - 驱动和弹药：动力输入是 Create 应力消耗者，4:1，转子封顶 30 rpm（原 45，见 §3c）；弹药库每块 4 发，CBCMS 标准炮弹；供弹器到击发位按列装填、击发；红石当扳机。
  - 客户端：成型渲染（我们的 OBJ + CBCMS 方块自己的模型）；特效只用 CBC 粒子和自画贴片。
- **P2 火炮底座 + TAOV**：
  - 炮座接触：混入 `CannonMountBlockEntity.getContraption`（照 `MixinCannonMountRackAssembly`）认炮座接口，返回自己的装配体；
  - 装配体里：画成型炮，开火走底座信号 / TAOV `ICannonAccess`；
  - TAOV：补弹钩子照 `MixinCannonMountRackControl`（不硬引本模组类）。
- **P3**：配方、语言、音效、掉落细节。

## 2 新 ID（P1，只追加）
- 方块 + 物品：
  - `rotary_giant_casing`、`rotary_giant_drive`（动力输入）；
  - `rotary_giant_spine`、`rotary_giant_clamp_spine`；
  - `rotary_giant_feeder`、`rotary_giant_mount_adapter`；
  - `rotary_ammo_box`（弹药库，ROT-1 普通版也用这个 ID）。
- 只有方块：`rotary_giant_barrel_slot`（成型后 CBCMS 炮管的占位，存原方块状态）。
- 方块实体：`rotary_giant_casing`、`rotary_giant_drive`、`rotary_giant_barrel_slot`、`rotary_ammo_box`。
- P2 Create 装配体类型：`radaraddon:mounted_giant_rotary_cannon`（`GiantContraptionTypes`，在 `GiantRegistry.register` 里登记）。

## 3 验收（P1；容器替身跑过算“运行已验（容器）”，CBCMS 真炮弹仍是运行待验）
1. 放满 36 格外壳 + 主轴 + 炮管 + 供弹器 + 后面接轴的动力输入 → 成型；少东西 → 提示和 `kit_rules.json` 同一句话。
2. 拆任何一块 → 拆散，炮管原样放回，不复制、不丢。
3. 创造马达 180 rpm → 转子 45 rpm；256 rpm 也不更快。两个动力输入转速不同 → 不转，并提示。
4. 有红石、弹药库有弹 → 每列转到击发位打一发，弹药库逐发减少；没红石只空转；没弹不打。
5. 存档重进：成型状态、弹药库里的弹、已装进炮膛的弹都在。
6. 画面：成型后炮管在圆上、四角斜 45°，转子转，闭锁机前后走（截图逐张看）。
7. Java 规则和美术脚本的 Python 规则对同一批示例给出同样的提示（离线对照）。

## 3b 验收（P2，写在跑之前；容器 CBC 5.8.2 真炮座 + CBCMS 替身）
1. 炮座横着放（和炮管不同轴）→ 不装，提示转 90°（CBC 自己静默）。
2. 炮座朝向对、背面给红石 → 整门炮（成型格 + 弹药库）成一个装配体，世界里不剩方块、不掉东西。
3. 正面给红石 → 不接轴也自己转到 45 rpm，按列开火，一发一弹，炮座上的弹药库按“打出 + 装进炮膛”减少；水平时弹朝炮口方向。
4. 底座俯仰 +30° → 弹朝上约 30°，从抬高的炮口出。
5. 停火（炮里和弹药库都留弹）、撤背面红石 → 炮原样落回、仍成型、弹数不变；再给红石能再装。
6. TAOV 火控器那样同一刻 15→0 的脉冲 → 从静止打一段点射（4 发）后停；TAOV 补弹调用 → 弹进炮座上的弹药库，模拟和实际一致，装配体里存的方块数据同步（拆下不丢）。
7. 炮在炮座上存档重进 → 仍在炮座上，方块数、炮膛和弹药库弹数不变，还能开火（提交前补的）。

## 3c 用户 11-17 改射速（追加，不改上面原条）
用户看 P2 录像觉得“发射速度跟不上转速”。实测射速和转速是对上的（8 管每转一圈各打一发，45 rpm = 每秒 6 发，客户端每发都看到），看着跟不上是：起转约 1.5 s 才出第一发、每发焰和烟连成一条、替身弹头两刻只有一半速度、录像 10 帧。用户定：每秒最多 4 发左右。
- 转子上限改 30 rpm（轴 120 rpm），8 管每秒 4 发；P1 第 3 条、P2 第 3 条里的“45 rpm”按 30 验。
- 判据：创造马达 100 rpm → 转子 25（4:1）；256 rpm → 30；炮座上不接轴也到 30；规则对照仍 0 处不同。
- 结果（容器真游戏，全部重跑 27/27）：
  - P1 12/12：100 rpm → 25，256 → 30；扳机 5.5 s（转子已在转，头一发要从供弹器转半圈 1 s）打 18 发 = 4 发/秒；
  - 重载 3/3；炮座 10/10（不接轴到 30 rpm，4 s 打 10 发含起转 1 s）；炮座存档重进 2/2；
  - 规则对照 600 组 0 处不同；美术脚本重跑只变 `kit_rules.json`、`validation.json`、`modes.png` 标注。
- 用户看录像又说“炮弹发射角度和炮管模型角度不一样”。实测（`GIANT_PROBE=1`）仰 30° 时：服务端出膛 29.8°，客户端画的炮管 30.2°，替身弹头 44.7°。是测试替身用原版同步，速度每轴被截到 3.9 格/刻；真 CBCMS 弹继承 CBC `AbstractCannonProjectile`，速度精确同步，不受这个影响（运行待验）。替身改成照 CBC 发精确速度后，弹头 28–30°，出膛头两刻航迹都在 3° 内；炮座 10/10 仍过，录像已换。炮本身不用改。

## 3d 用户 11-17：弹药库可以放侧面、后面（追加）
- 规则：弹药库只在装弹机和炮管的 3×3 里不许放（z < 4）；装弹机后面连 3×3 正后方都能放；仍要一块挨一块连到供弹器（供弹器原本就能装在四个面任一面）。单独搭时堵住动力输入后面的轴位，照旧提示“这个角不出力”。
- 判据：侧面供弹器 + 沿侧面接到后面的弹药库，单独搭和上炮座都成型、能打、弹数对得上；顶部布局回归不变；规则对照 0 处不同。
- 结果：
  - 规则对照 800 组 0 处不同（新增侧面 / 后面的合法、堵轴位、断开、压在前面 3×3 五组）；
  - 容器 `GIANT_LAYOUT=side_back`（右侧供弹器，17 箱 68 发：侧面 5 + 后面 3×2×2）：单独搭 12/12（18 发，68 → 46 = 18 + 炮膛 4）；炮座 10/10（装上 82 块，拆下炮膛 4、弹药库 44 不变）；
  - 顶部布局回归：单独搭 12/12、炮座 10/10；
  - 第一次跑侧面布局单独搭有 2 项失败：测试的红石扳机放在 (2,0,3)，正好换掉一个侧面弹药箱，掉出 4 发并把后面的弹药库和供弹器断开；扳机改到左面后过。炮代码无改动。
  - 截图 / 录像：`giant/ingame_magazine_side_back.png`、`.mp4`。

## 3e 音效（P3 的一部分，用户 11-17 问到；追加）
- 自己合成的原创音效（`tools/ai/rotary/gen_giant_sounds.py`，CC0，单声道，记进 `sounds/ATTRIBUTION.txt`），新声音事件 `rotary_giant_spin / _feed / _dry`：
  - 转子循环（2 s 无缝：低频机器声、齿轮啸叫、每圈 8 下闭锁机咔哒）：客户端在转子转时播放，跟着装弹机走（炮座上经装配体），音量 = 转速 / 30，音调 0.5 + 0.5 × 转速 / 30，起转、停转能听出来；
  - 进弹：客户端在同步来的“炮膛有弹”位多出一位时，在供弹器处播放；
  - 空击：服务端（原版声音包，不加我们自己的通道）在扳机开着、空炮膛转过击发位、且上一次供弹发现弹药库空了时播放，起转那半圈不会响；
  - 开火声仍用 CBC 大炮的。
- 结果（容器，运行已验逻辑；容器没声卡，听感待验）：单独搭 14/14（含 S1 空击：6 发打完后才有空击 48 下，扳机关了没有；S2 客户端循环声存在、音量 / 音调映射对）；炮座 10/10；日志里新声音无缺文件警告。

## 3f 音效换成 GAU-8（用户 11-17，追加；替换 3e 里的转子循环声）
- 用户不要合成音效，也不要 DVIDS 公有领域录音，指定用 GPT 从 War Thunder 提取的 GAU-8 素材（提交 `ba78f6560`，已摘到 `docs/ai/assets/warthunder_gau8_audio_20261117/`）。商业游戏音频，按用户对 ROT-1 Forts 音效的同一决定直接进 jar，写进 `sounds/ATTRIBUTION.txt`（公开发布前要换掉或取得许可）。
- 用户要求：GAU-8 自己的连射太快，每一发仍要放 CBC 大炮声，听得出每秒 4 发。
- 接法（客户端，不加包）：
  - 转子：循环声换成 GAU-8 `rotor_loop`（音量、音调照旧跟转速）；开始转放 `spin_start`，停下放 `spin_stop`；
  - 开火：一轮的第一发放 `fire_start`，4 刻后接 `fire_loop` 循环；超过 1.6 倍发射间隔没有新的一发（满速 8 管 = 8 刻）放 `fire_end`、停循环；
  - 每一发：CBC 大炮声 + 冲击波照旧；
  - ~~进弹咚声、空击咔声仍是合成的~~：用户看带声音的录像后说“怎么还有你做的音效”，已全部删掉（事件、文件、字幕、署名、`gen_giant_sounds.py`、服务端空击逻辑）。巨型炮现在只有 GAU-8 + CBC 的声音。
  - 用户又说“收尾声收慢了”：原来要等“一段时间没新的一发”（满速 0.4 s）才放收尾。改成主外壳把扳机状态（`GiantTrigger`，我们自己的新方块实体字段）随原有同步发给客户端，一松扳机就停循环、放收尾；扳机按着但打空了仍按“没新的一发”收。结果（容器）：单独搭 16/16（S4 松扳机 0.2 s 后循环已停、客户端扳机为关）；炮座 11/11；带声音录像里松扳机后 0.25 s 内开始回落，`giant/ingame_p2_mount.mp4` 已换。
- 文件：`tools/ai/rotary/install_gau8_sounds.py` 把 12 段转成单声道 ogg（采样率不变；Ogg 长度 = 原长；两段循环首尾跳变在第 17、0.8 百分位，本来就能无缝循环）。新音效事件 `rotary_giant_spin_start / _spin_stop / _fire_start / _fire_loop / _fire_end`。
- 结果（容器）：单独搭 17/17（S3 客户端解析到全部 9 个事件；S4 开火中有循环、松扳机后结束）；炮座 11/11；日志无缺文件警告。没有声卡，听感以用户试听 GPT 的混音预览为准。

## 4 进度
### P1（11-17）
代码在 `cannon/giant/`（规则、扫描、成型、方块 / 方块实体、转子、渲染、特效），CBCMS 相关只在 `compat/cbcms/CbcMsGiantShell`。共享文件只追加：
- `RadarAddonMod` 一行注册；
- `zh_cn` / `en_us` 8 个方块名；
- `mineable/pickaxe` 标签 8 个 ID；
- 7 个掉落表。

资源由 `art/cbc_rotary_cannon_20261117/build_giant_kit.py` 的 `export_game` 生成（`models/block/rotary_giant/`、`textures/block/rotary_giant/`、方块状态）；炮口焰贴图在 `textures/fx/rotary_giant/`。

| 验收 | 结果 |
|---|---|
| 7 规则对照 | `tools/ai/rotary/giant_rules_check.py`：600 组（53 组能成型），Java 与 Python 提示 0 处不同 |
| 1–4、6 | 容器真游戏（`tools/ai/rotary/realgame/giantimpl/`，CBCMS 用替身）12/12 PASS：<br>• 少一块不成型（提示“还缺 1 块”），补上成型；<br>• 180 / 256 rpm → 45；<br>• 打 29 发 = 造 29 发，引信交到 9 发上，弹药库 44 → 11（打出 29 + 装弹机里 4）；<br>• 关红石不再打；转速不一致停转、恢复后再转；<br>• 打破炮管 → 23 节恢复、掉 1 个炮管和 4 发弹，放回重新成型。<br>截图和录像看过：<br>• 成型后炮管上圆、四角斜 45°；<br>• 转子、闭锁机、托弹槽里的弹可见；<br>• 炮口焰、冲击环、CBC 烟和碎屑烟正常（`giant/ingame_p1_test.png`、`ingame_p1_test.mp4`） |
| 5 存档重进 | 重进世界 3/3 PASS：仍成型、8 管；装弹机里 4 发、弹药库 8 发都还在；转子仍 45 rpm；炮管占位仍记着 CBCMS 炮管 |

录像里发现并修了一个渲染 bug：缓冲拿旧了，画面里出现大块黑色多边形，见 [经验](../../../工作经验/lessons/ber-stale-vertex-consumer.md)。改后复跑录像无黑块。

仍是运行待验：
- 真 CBCMS 0.3.7：炮管 / 标准炮弹的 ID、`getProjectile(Level, ItemStack)` 是否存在（没有就走实体类型，引信会丢）、初速、弹体模型朝向；
- 整合包编译（容器只编了本包，没跑 Gradle）；
- 多人同步、光影。

P1 已知未做：
- 供弹器里等待的那发不画；
- 弹药库没有 GUI（右键装、潜行取、漏斗 / 漏斗口可用）；
- 没有配方。

### P2（11-17）
- 炮座：`mixin/cbc/MixinCannonMountGiantAssembly`（`getContraption` RETURN，认炮座接口）→ `MountedGiantContraption`：
  - 从接口收整门成型炮 + 弹药库，锚在接口，CBC 绕接口中心俯仰；
  - 转子 / 供弹 / 击发和单独搭共用 `GiantMaster.step`，经 `GiantHost` 分两种：`GiantWorldHost`（世界里）、`GiantMountHost`（装配体里取弹；炮口和方向经装配体实体转到世界，在 VS 船上再走 `VsPhysics`）；
  - 底座正面红石按住连射；上升沿 / `fireShot` / TAOV 脉冲 = 4 发点射（冷炮约 1.6 s 出第一发；原想的 20 刻点射模拟出 0 发，已改）；
  - 主外壳、弹药库的方块实体在装配体两端都有，装填 / 开火后 `writeAndSyncSingleBlockData` 写回并发客户端（不加包）。
- 客户端：
  - 炮口焰的相机从当前姿态矩阵的逆推（世界、炮座、VS 船通用）；
  - CBC 粒子经装配体实体转到世界；
  - 装配体客户端按“炮膛里的弹没了”认开火。
- 方块实体 `ITransformableBlockEntity`：别的 Create 装置绕 Y 转着放下时转 master 偏移、朝向、占位炮管；镜像 / 侧放不处理（P3）。CBC 炮座拆炮总是原朝向放回。
- 装配时先查炮座朝向和炮管同轴，不同轴给提示。
- TAOV（不硬引本模组类）：`MixinCannonMountRackControl` 的本模组装配体名单加一项（可自动控制、散布、射程估计、补弹）；`MountReload.insertAtMountImpl` 遇到巨炮走 `insertShells`。
- 共享文件只追加：
  - `mixins.radaraddon.json` 一项；
  - `MountReload` 4 行；
  - `MixinCannonMountRackControl` 名单一项。

| 验收 | 结果 |
|---|---|
| P2 1–6 | 容器真游戏（`GIANT_MOUNT=1`）10/10 PASS：<br>• 横放提示“炮座朝向和炮管不在一条轴上”；<br>• 装上 76 块（含 11 个弹药库），不掉东西；<br>• 不接轴 45 rpm；15 发 = 造 15 发；弹药库 44 → 25（15 + 4）；平射方向 y 0.00、z −1.00；<br>• +30° 时 y 0.50，出膛高 2.97 格；<br>• 拆下炮里 4 发、弹药库 10 发不变，24 个炮管占位、接口都在；再装 76 块；<br>• 脉冲 4 发后停；补 6 发：模拟 / 实际都剩 0，6 → 12，装配体方块数据里也是 12。<br>截图、录像看过：炮在炮座上照样画转子、炮管、炮口焰；俯仰时焰和烟沿炮膛（`giant/ingame_p2_mount.png`、`.mp4`） |
| P2 7 | 第二次运行读第一次存下的世界 2/2 PASS：76 块、炮膛 4 发、弹药库 12 发不变；一个脉冲打 4 发；截图照样画在炮座上 |
| P1 回归 | 同一套改动下 P1 12/12、重载 3/3 仍过；单独搭的炮口焰、烟截图正常 |

P2 仍是运行待验：
- 整合包 Gradle 编译：`MountReload`、`MixinCannonMountRackControl` 的改动容器里没编（依赖全项目）；
- TAOV 实机：结构炮塔里装、火控器脉冲、AI 控制、补弹（容器没有 TAOV）；
- VS 船上的炮座：`VsPhysics` 换算；
- 有转速的底座：76 块 × 2.5 的重量会不会压爆应力；
- 包里的 CBC 5.8.3edited、多人、光影。

P2 已知未做：
- 粘在炮身上的方块不跟炮走；
- 镜像 / 侧放落地不处理；
- 倒挂炮座不支持（接口只在炮下面）。
