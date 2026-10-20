# 审卡记录：EW-09 / EW-07 / EW-14 / R6 / EW-12（Fable 5.1，2026-10-15）

按 [REVIEW](../REVIEW.md) 审卡，顺序按 Opus 的建议 EW-09 → EW-07 → EW-14 → R6 → EW-12。事实核对在 `integrate-20261014@b1008b4` 的本地 worktree 逐行看；PR #1 事实看 `origin/claude/audit-fixes-1@0ef9155`；UI-002 现状看 `ui002-rcws-screen@286340d`。

## 结论
| 卡 | 结论 | 要改什么（作者改，改完不复审，除非注明） |
|---|---|---|
| [EW-09 C10 返修](../tasks/2026-10-15-ew09-c10-rework.md) | **通过，可开工**（作者改两处文字） | ① 演示用例钉到提交 `158780c` / `eed529e`，不写分支名（`cr-c10-rest` 头已动到 `d4158bc`「Withdraw the no-signal AGM lock return」，头上已经没有要演示的错误代码）；② 第 3 段 B 的 `DsShipBrain.tickShip` 续租位置写死到行：放在 `DsStagingGate.blocks`（`:62`）之后、`DsV2Bindings.engaged`（`:63`）之前——被 V2 接管的船也是活动 AI 船，雷达不该关；待命台的船不续租 |
| [EW-07 G4 返修](../tasks/2026-10-15-ew07-g4-rework.md) | **修后开工**（三处，改完我看第 3 段 B/E 和第 7 段一眼） | ① 冲突清单现为 9 个文件：多了 `network/ExtNetwork.java`（EW-01 加了 `protocol()`，本卡又改 `"1"→"2"` 并加包）；第 3 段 B 补 `ExtNetwork` 的解法：保留 EW-01 的 `protocol()`，常量改 `"2"`，加 `PeekCamRequestPacket` 注册；② 第 7 段"与他卡冲突"补 **EW-09**：PR #1 改了 `FighterAirPilot.java`，EW-09 第 3 段 A 也改它的 AGM 块（`:1006-1010`）；定合并顺序 EW-09 先（小卡）、EW-07 后合并时以 EW-09 的 AGM 块为准；③ 验收 23/24 的"编译真实包类 + MC 桩"可行性没证（`LockShipPacket.handle` 牵 `NavalFcSlewBridge`、`TrackingRadarBlockEntity`、`NetworkEvent.Context`），作者改成"允许把距离门抽成顶层纯函数（如 `network/SensorC2SGate.allow(playerPos, sourcePos, nearestPos)`）测纯函数，包类必须调它（审查者读 diff 核）"；23 同理允许对 `MagazineZones.absorb` 与 `MagazineItemView` 单测、`load/migrate` 走游戏项 31a |
| [EW-14 封存工具](../tasks/2026-10-15-ew14-seal-tool.md) | **修后开工，复审第 3 段 C/D 与第 4 段**（我是本卡审查者） | ① **K1/弹药内核测试会被打断**：`test_radar_k1_golden.py` 和 `test_munition_kernel.py:215` 都把 `seal/SealLoad.java` 复制出来单独编译；设计 C 让 `SealLoad` 引用生成的 `SealKeyParts` 后，这两个测试在没有 `build/generated` 的干净目录里编译失败。改法二选一：`SealLoad` 用 `Class.forName("…seal.SealKeyParts")` 反射取段、类不存在时抛 `IllegalStateException("sealed kernel needs a key build")`（源码不依赖生成类，首选）；或两个测试改成也复制生成文件。验收加一条：`test_radar_k1_golden.py`、`test_munition_kernel.py` 在本分支仍 PASS；② **验收 4 比错了对象**：`sealCores` 在 `reobfJar` 之后处理 jar（`build.gradle:41,86`），`.dat` 里是 **reobf 后**的 `Work.class`；`build/classes/java/main` 里是 Mojmap 名字的 class，字节未必一致。改成：同一次编译跑 `reobfJar -x sealCores` 取未封存 jar 里的三个 `Work.class`，和解密的 `.dat` 比；③ **设计 D 不要在启动时把三块内核都解开**：现在 `FlightSeal/RadarSeal/PropSeal` 都是各自外壳类静态初始化时才加载（`FlightKernel.java:10`、`RadarKernel.java:17`、`PropagationChannel.java:17`），启动时强制初始化等于把"第一次用才解密"改成"启动必解密"，失败从首次使用崩变成启动崩，还改了类初始化时机。改成每块内核首次加载时各打一行 `Early Warning sealed kernel <f|r|p> key=<前 8 位>`，验收 7 改成"三行都出现过"；④ 验收 1 的"32 个元素的字节数组"扫描范围限定 `seal/` 与 `tools/seal/`，或按元素数精确计数并说明 `RadioNatoCatalog.java:196`、`OrdinanceMissileEntity.java:46` 不在范围——别让无关数组误报 |
| [R6 命名](../tasks/2026-10-15-r6-rcws-naming.md) | **修后开工**（一处，改完不复审） | 验收 3 的命令永远不为空：`grep '^[-+] ' \| sed 's/:.*//'` 之后，同一个键的 `-` 行和 `+` 行带着不同的符号，`uniq -u` 不会消掉。我用样本试过，输出是 `+ "a.b"` 和 `- "a.b"` 两行。改成 `sed 's/^[-+]//; s/:.*//' \| sort \| uniq -u`（先去符号再去重），值改键不改时为空、键增删时列出 |
| [EW-12 类加载复测](../tasks/2026-10-15-ew12-classload-retest.md) | **通过，可开工**（准入已满足：EW-02 第 7 步通过 `7f97e89`） | 无 |

## 已核事实
**EW-09**
- `DsAgmLock.java:29-34`：`detect<=0 && echo<=0 → q=1.0`，否则 `detect*max(0.15,echo)`；`need = max(20, round(sec/qClamped*20))`。
- `FighterAirPilot.java:989-991` `BvrRadarGate.of`；`:1006-1010` `lockRange` 为假时既不 `tick` 也不 `clear`；`:2902` `fireAgm` 要 `held`。`BvrRadarGate.java:31-32` 无回波圈/未烘焙/非雷达涂层 → `NONE`；`BvrRadarShot.java:8` `NONE` 的 `hasRing=false, quality=0`。
- `SensorIdlePower.java:37` `IDLE_TICKS=12000`；`tickIdle(sl,pos,be,inUse)` `:76-94`，`inUse` 真则 `touch`；`sleep` `:128-137` 八种 BE。`SearchRadarBlockEntity.java:285` 先 `tickIdle`，`:288` 才 `shouldRun`，`:298` 辐射登记在门后——卡的推理成立。`SensorTickGate.shouldRun :66-75` 末尾 `anyPlayerNear(…, 96)`。`DsShipBrain.tickShip :60-67`：`:62` 待命台、`:63` V2 接管、`:65` 空战脑三处提前 return。
- `origin/cr-c10-rest` 头现在是 `d4158bc`，不是卡写的 `e0849bc`。

**EW-07**
- `0ef9155` 直接父提交是 `41d4bb8`；`git diff 17de0c6 0ef9155 -- src/main/java` 162 个文件。对整合线现头 `merge-tree` 冲突 9 个：卡列的 8 个 + `ExtNetwork.java`。
- `RadarAddonNetwork.java:21` 356、`:496-498` 注释与 PeekCam 注册；文件里 `registerMessage` 257 处，去掉 PeekCam 正好 256。PR #1 的守卫 `if (id > 256) throw`（`0ef9155:RadarAddonNetwork.java:497`）：循环后 `id` 等于包数，256 个包不抛、257 个抛，**是对的**，不用改。`ExtNetwork` 现注册 3 个包，加 PeekCam 后 4，验收 26 的数字对。
- PR #1 含 `MagazineItemView`、`MagazineStackNbt`、`ShipYardLifecycle`、`migrateLegacyItems`（2 处）、`AIArtilleryBlockEntity.getUpdatePacket/readSyncFields`（`:424,435`）、`LockShipPacket` 的 `allowSensorC2S(sender, pkt.sourcePos)`（`:44`）。PR #1 上 `锁定模弍` 0 处、`锁定模式` 5 个文件（卡写 6 处，差一处不影响结论：都排除）。
- 整合线：`MagazineBlockEntity.java:102,497` `LazyOptional.of(() -> items)`；`:478-486` 成员转控制格 cap；`:200-203` `getItems` 返回区库存；`:79-81` `isItemValid`；`:506` 存 `Items`；`:531-538` 有 `ZoneId` 的 `load`。`MagazineZones.absorb :151`，`other.rack.clear() :173`，`LIVE.remove :95`。`MagazineAmmoSize.stackLimit :55-58`，`MAX_STACK_PER_SLOT=1024`。
- `LockShipPacket`、`SetIffCodePacket`、`ToggleJammingPacket` 三个文件里没有任何 `allowSensorC2S/isPlayerNear/requireNear` 调用；`NetworkGuards.allowSensorC2S :67-71` 存在。`AIArtilleryBlockEntity` 五处 `markUpdated()`（`:73,85,90,105,116`），无 `getUpdatePacket`。`LaserTargetingPodBlockEntity.isUserInRange :584-591`，`WingmanPilotIndex.localPodOf :56` 存在。
- PR #1 与 EW-09 重叠文件：`ai/FighterAirPilot.java`（卡第 7 段没列）。

**EW-14**
- `SealLoad.java:10` 是钥匙字段（本记录只写行号）；`open :19-39` 魔数 `RKSL`、nonce 12、`AES/GCM/NoPadding` 128。`FlightSeal.java:10-28` 先 `Class.forName`，找不到才 `defineClass(SealLoad.open(...))`；三块外壳在各自静态初始化时取 `WORK`（`FlightKernel.java:10`、`RadarKernel.java:17`、`PropagationChannel.java:17`）。
- `build.gradle:35-39` `sealtool` 源集；`:41-62` `sealCores` 依赖 `reobfJar`，参数是 reobf 输出 jar；`:86` `reobfJar finalizedBy sealCores`。`.gitignore:24-25` `/tools/*` + `!/tools/ai/`。`AGENTS_DEV_ENV.md:15` 有 `GRADLE_USER_HOME`。
- `test_munition_kernel.py:215` 复制 `seal/SealLoad.java` 单独编译；K1 卡第 2 段同样做法。
- `src/` 里另有三处 `new byte[]{`（`RadioNatoCatalog.java:196`、`OrdinanceMissileEntity.java:46`、`OrdinanceBuild.java:126`），元素数未数。

**R6**
- `RadarAddonMod.java` 注册行号全部对上；语言文件 zh/en 的行与值全部对上。`RcwsStationOpener :26` 两参构造，`:63-74` `openFromBlock`，`:77-80` `getDisplayName` 固定 `container.radaraddon.rcws`。`RadarAddonCreativeTabs :58` 列了旧吊舱物品，`:253` `appendLeftovers`，`:266` `hidden`，`:315-318` `add` 跳过隐藏。`LaserTargetingPodBlock :111-115` 弃用提示；`ElectroOpticalPod2Block :29` 继承、`:83` 重写 `appendHoverText`。
- UI-002 `ui002-rcws-screen@286340d` 的 `RcwsStationScreen.java:649` 仍写死 `"机炮吊舱" / "重型机炮遥控" / "机枪遥控"`，没画 `this.title`。R6 第 7 段说的"UI-002 补一句"还没落实，R6 合入后界面标题仍是旧字面量，验收 6d 只能靠调试输出看 `this.title`。

**EW-12**
- 七个类在 `b1008b4` 都在；四个 Mixin 引用行号对上；`WorldTelemetry.java:77` 崩溃段、`AgentDebugLog.java:28`、`workspace.py:250-255` `log` 子命令对上。整合线现头 `RadarAddonMod.java:293` 已注册 `Early Warning build` 崩溃段（EW-01），卡的第 2 步①③可用。

## 其他小记
- EW-07 第 7 段自己写明"范围比 PL-001 大、PR #1 没经 B 档审"，用户已批；审查工作量按大卡，建议 B 段搬运提交单独先审（REVIEW 第 4 步），再审 D2–D4。
- EW-09 与 PL004-W5 的边界（闲置关机表 `IDLE_SLEPT` 只记闲置关的）写得对，W5 的主动关机不会被 `wakeAiShip` 打开。
- R6 验收 6c 要用开工基线的 jar 建旧档，这是本机 `runClient`，不是部署，不违反"只从 integrate-* 部署"。
