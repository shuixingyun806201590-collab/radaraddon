# PC-6 圆伞改成二战 101 空降师 T-5：胸甲栏伞包、静态拉绳挂钩自动开伞、跳伞灯和口令、着陆侧滚

> 给执行者：这张卡就是你的提示词。第 3 段的架构已定，照着做；第 4 段验收由卡头审查者逐条核对，不许删改。

- 状态：已审（Fable r1 "修后可做"，20 条已全部并入本卡，见第 8 段）→ 进行中
- 来源：用户 11-14 "radaraddon:parachute这个最好还是大量参考二战美军101空降师的伞包和流程 找照片和视频来大量参考"。参考页（私有 artifact）：https://claude.ai/artifact/8NCxz7xfWCUoEPGUMAz9Np（照片、1943 训练片 T.F. 31-1231 截帧、FM 31-30；3D 提案演示）。
- 用户选择（11-14，AskUserQuestion）：
  - 开伞："自动开伞 + 保留右键"——挂钩跳出去自动开伞；没挂钩时仍可空中右键开伞。
  - 伞包："穿在胸甲栏"。
  - 伞衣："深橄榄绿加浅边"（仍可染色）。
  - 可选项：着陆侧滚、跳伞灯和口令、拉绳和包盖留在门外。不做：有风拖人、备份伞。
- 执行：Claude Opus 5.5（代码 + 离线测试）；编译 / 实机 Grok 4.7。准入：能推 GitHub。
- 审查：Fable（卡 + 代码）。
- 基线：`integrate-20261014`@20dc4267d ｜ 分支：`feat/pc6-t5-static-line`
- 部署：本卡不部署；合并后由整合线编译、部署。
- 相关技术卡：TK-015（从船上方块画出去的东西，客户端每帧用渲染变换解析；绝不同步加载区块）。
- 不许碰：VS 物理线程 5 个类、`CraneLiftOps`、`ordinance_tel/OrdinanceTelNest*`、`wingman/*`；绳降 / 吊机爬绳行为；滑翔伞手感；旧测试断言；`ParachutePose.arms()` 的现有字面量；`ParachuteEntity.fly()` 里 `ParachuteMath.stepRound(flight, fwd, strafe, age);`；`ParachuteItem.use()` 的手持开伞写法；`ParachuteEvents` 的割伞写法。

## 1 目标与玩家可见结果
1. **伞包穿在身上**：降落伞包（`parachute`）可以穿进胸甲栏（地上右键、潜行点物品栏都行；滑翔伞不能）。穿上后第三人称看到整套 T-5：背后卡其色主伞包（系带封口，白色拉绳叠在包外，从左肩绕到胸前，挂钩别在胸前）、胸前横放的备份伞（印 TOP，橡皮筋，右手边红色 D 形拉环）、卡其色背带（胸扣、两条腿带）。开伞后主伞包只剩底板。
2. **静态拉绳**：新方块“伞兵钢索”（`static_line_cable`）装在机舱顶上（VS 船上也行，连着放成一条）。穿着伞包、空手对钢索右键 = 挂钩（再右键 = 摘钩）。挂钩后从钢索到伞包画一根白色拉绳，挂钩沿钢索滑。跳出舱门：连续离地 ≥ 4 tick、脚低于最后站的甲板 0.5 格以上、离挂钩点超过 4.5 格 → 自动开伞，伞包耐久 −1。舱内起跳、下台阶不会开。拉绳和伞包盖留在舱门外，按飞机速度往后飘（悬停时往下垂），30 秒后消失；空手潜行右键钢索立即收回。
3. **保留右键**：手拿伞包在空中右键照旧开伞（原代码不动）。穿着伞包在空中：空手右键、对着方块右键（贴着船体下落时）、或按“拉开伞包”键（默认不绑定，可在按键设置里设）都开伞；有冷却，割伞后不能立刻再开。
4. **开伞过程照训练片**：伞包打开（拉绳拉直）后约 0.15 秒伞衣出包，0.3 秒成长条，0.9 秒撑满（出舱算起约 1.5 秒）。打开时伞衣朝相对气流后方拖着张开，撑满后 0.5 秒内回正，人在伞下前后摆几下（开伞冲击，约 15 秒停住）。
5. **伞衣**：伞兵伞 28 片，伞边一圈浅色带（不随染色变），默认深橄榄绿。空投、集束、减速伞、反推伞不变（24 片、无浅边）。
6. **姿势**：开伞前半段弯腰低头、双手按在备份伞上、两腿并拢；撑开后照旧双手抓背带。挂钩后潜行 = 门口蹲身、双手按门框。自动开伞时若还按着潜行，要先松开再按才算割伞。
7. **着陆侧滚**：圆伞着地（不在水里、不是割伞）后第三人称看到约 1.1 秒的侧滚（向右侧倒下再翻回），第一人称镜头不动，玩家照常能动；物品栏里的人物预览不滚。
8. **跳伞灯**（`jump_light`）：挂墙，红石不通 = 红灯，通电 = 绿灯，发光 6。挂钩的人依次收到动作栏口令：挂钩完毕·检查装备！→ 报数！→ 站到门口！；钢索附近有跳伞灯时，红灯显示“红灯——准备”，绿灯显示“绿灯——跳！”（灯一变就出，不等扫描）。

## 2 已证事实（文件:行号）
- 圆伞物品：`parachute/ParachuteItem.java`，`use()` 只在空中开伞（`canDeploy`），`DyeableLeatherItem`，耐久 32，冷却 30；全模组没有 `Equipable` / `getEquipmentSlot` 覆写，也没有玩家 `RenderLayer`。
- 伞实体：`ParachuteEntity.deploy(Level, Player, int color, byte kind)`（:102）；`fly()` 圆伞 `ParachuteMath.stepRound(flight, fwd, strafe, age);`（:210，`test_parachute.py:684` 钉住）；客户端输入走 `DistExecutor`（:200）；着地 `setState(LANDED); ejectPassengers();`（:264-265）；割伞 `cutAway(gameTime)`（`ParachuteEvents` 调，`test_parachute.py:642` 钉住）；`CUT_HOLD` 20 tick。
- `test_parachute.py:645`：`ParachuteItem.use()` 里要有 `ParachuteEntity.deploy(level, player, getColor(stack), kind);` 和 `if (!level.isClientSide()) {`。
- `test_parachute.py` 第 15 条：列出的 parachute 类（Math/Shape/Entity/Item/Registry/Events/RoundShape/Cargo/Airdrop…）不许有 `net.minecraft.client`、`SimpleChannel`、`registerMessage`、`PacketDistributor`。
- `RoundShape.GORES = 24`；`test_parachute` 的 R10 用固定的片号列表 {0,3,7,12,18,23} 量摊平宽度，改成 28 片会失败（已试：122/123）。所以 28 片只给伞兵伞，走带片数的重载。
- `RoundShape` 时间线 `BAG 6 / INFLATE_FROM 5 / STREAM 4 / FILL 8 / FULL 26`；长条 `q = smooth((deploy − 5)/4)`（:95）。圆伞稳定下降 `ROUND_DRIFT 0.06 / ROUND_SINK 0.25`（`ParachuteMath.java:52`），`pitchGoal = 4·fwd`（`ParachuteEntity.java:224`）。
- `RoundCanopyDraw`：每片 `U=3 × S=8`，一个四边形一种颜色（:151-154），最后一行 `k == S−1` 是伞边；`DragCanopyRenderer:121`、`RetroCanopyRenderer:74`、`AirdropCrateRenderer` 也调它。
- VS：`VsPhysics.shipAt / isShipyardBlock / pointToWorld / pointToLocal / directionToLocal / pointVelocity / entityShip`。`entityShip` 只认当前踩着甲板（不在地上返回 null，`VsEntityShip.java`）。绳降锚点、吊机缆绳渲染器的写法见 `RappelAnchorBlockEntity:53-59`、`CraneCableRenderer:292-296`。
- 网络：主通道已满（`工作经验/lessons/network-capacity.md`）；独立通道样板 `DragChuteNetwork`（`RadarAddonMod` 的 `FMLCommonSetupEvent.enqueueWork` 里注册）。
- BE 同步样板：`LineChargeLauncherBlockEntity:30-37`。

## 3 设计（定死）
### 3.1 纯计算（无 import，javac 测）
- `RoundShape`（改，旧函数行为不变）：
  - `T5_GORES = 28`；`point / flat / place / riserOf` 加“片数”重载，旧签名委托 `GORES`。
  - `BAND_FROM = 0.875`（= 7/8，落在绘制网格的最后一行上）。
  - `t5Clock(t)`：伞包打开后的 tick → 形状时间线 deploy。[0,3]→[0,6]（出包）、[3,6]→[6,9]（长条拉满，q=1）、[6,18]→[9,26]（充气）、之后 t+8；负数原样。
  - `shock(t)` = `13.5·e^(−t/90)·sin(0.0625·t)`（度），t≤0 为 0：首峰约 10.4°，300 tick 后 < 0.5°。
  - `trail(fwd, side, sink, sinceFull)` → `{pitch, bank}`：`pitch = −atan2(fwd, max(sink, 0.05))`、`bank = −atan2(side, max(sink, 0.05))`（向左动 → 负 bank，伞顶偏右），各夹 ±80°，再乘 `1 − smooth(sinceFull/10)`（撑满后 10 tick 淡出；没撑满时 `sinceFull < 0` 按 0 算）；非有限输入 → {0,0}。
- `ParachuteShape`（改）：`landingRoll(t)` → `{roll, lift, pivot}`：22 tick；0–3 屈膝（lift → −0.15）；3–12 `roll = 80·smooth((t−3)/9)`（t=12 为 80°）；12–22 回 0；`lift = −0.15·give − 0.45·sin(roll)`；绕离脚 `pivot = 0.75` 的髋部转。之外全 0，连续。
- `StaticLineMath`（新）：
  - `LINE = 4.5`、`FAR = 32`、`AIRBORNE = 4`、`BELOW_DECK = 0.5`、`TRAIL_TICKS = 600`、`CMD_STEP = 40`、`LIGHT_RESCAN = 100`。
  - `snap(lo, hi, x)` 夹紧（非有限 → lo）。
  - `opens(dist, airborneTicks, belowDeck, canDeploy, onCableShip)` = `!onCableShip && airborneTicks ≥ AIRBORNE && belowDeck > BELOW_DECK && dist > LINE && canDeploy`。
  - `unhooks(dist, onGround, onCableShip)` = `dist > FAR || (onGround && !onCableShip && dist > LINE)`（踩在钢索那条船上时不按距离摘：服务端玩家位置落后船体变换，会误判）。
  - `command(ticksHooked, light)`：0 检查装备、1 报数、2 站到门口（每 `CMD_STEP`），之后红 → 3、绿 → 4、无灯 → −1；绿灯任何时候都是 4。
  - `sag(slack)` = 0.45·max(0, slack)。

### 3.2 物品、穿戴、开伞
- `ParachuteItem`：覆写 Forge `getEquipmentSlot(ItemStack)` → 圆伞 `CHEST`，滑翔伞 `null`。`use()`：开头加圆伞在地上（`!canDeploy`）→ 与胸甲栏互换（照原版 `Equipable.swapWithEquipmentSlot`：绑定诅咒不换、相同不换）；其余原样（手持开伞路径一字不动）。
- `ParachutePacks`（新，服务端）：`worn(Player)`；`pull(ServerPlayer, boolean auto)`：查 `worn`、`canDeploy`、`!isOnCooldown(PACK)`，否则什么都不做；开伞（`ParachuteEntity.deploy(... ROUND)`）、胸甲栏耐久 −1、冷却 `COOLDOWN`、摘钩（auto 时把钩转成拉绳）；auto 且玩家正按潜行 → `chute.holdCutUntilReleased()`。
- 客户端手动开伞（`ParachuteClientEvents`，新，`Dist.CLIENT` 顶层类）：穿着圆伞、本地判 `canDeploy` 时，`RightClickEmpty`（主手）、`RightClickBlock`（下落中 vy < −0.3，主手，发包并取消交互）、按键 `key.radaraddon.pull_chute`（默认不绑定）→ 发 `ParachutePullPacket`。服务端 `pull` 幂等（冷却 + 已骑乘挡重复）。
- `ParachuteEntity`：新增 `holdCutUntilReleased()`：标记后，`cutAway` 在看到一次超过 2 tick 的松开前一律返回 false（`cutAway` 原有写法保留，只在开头加判断）。

### 3.3 网络
- 新独立通道 `ParachuteNetwork`：`radaraddon:parachute`，协议 "1"，一个包：id 0 `ParachutePullPacket`（C2S，无字段；服务端主线程 `ParachutePacks.pull(sender, false)`）。在 `RadarAddonMod` 里和 `DragChuteNetwork` 一起注册（ready 防重入）。
- 钢索状态走原版方块实体更新包；口令用原版动作栏。不改主通道。

### 3.4 钢索、挂钩、跳伞灯（服务端）
- `StaticLineCableBlock`（新）：`AXIS`（X/Z，按玩家朝向）；形状顶部细条；`use`：先判 `isLiveMinecraftLevel`；手里有东西 → 不处理（原版潜行持物会跳过）；空手：穿着伞包 → 挂 / 摘钩；空手潜行 → 收回本格拉绳；没穿 → 动作栏“先穿上降落伞包，空手右键挂钩”。
- `StaticLineCableBlockEntity`（新）：
  - `hooks`：`UUID → StaticLineHook`（顶层类：`lo, hi` 沿轴的钢索两端，挂钩时沿轴只读已加载的相连钢索最多 32 格）；`trails`：`List<StaticLineTrail>`（顶层类：`start` 游戏时刻、`snap` 沿轴偏移、`sill` 船坞/世界坐标点）。
  - 只在挂、摘、生成、收回、过期时 `sendBlockUpdated`（不 `setChanged`，不存档）；更新标签新键 `Hooks`、`Trails`；`saveAdditional` 不写它们。
  - 客户端收到同步 → `StaticLineClient`（纯 `java.util` 状态）登记谁挂了钩；`setRemoved` 时注销。调用经 `DistExecutor`。
  - 服务端 tick（判 `isLiveMinecraftLevel`）：过期拉绳。
- `StaticLineHooks`（新，服务端静态索引）：`UUID → StaticLineRef`（顶层类：维度、钢索坐标、挂钩时刻、`deck` 甲板点、离地 tick 数、灯缓存 + 上次扫描时刻、上次口令）。`deck` 只在服务端，不同步。停服、登出、死亡、换维度时清理，并从钢索的 `hooks` 删掉、同步。
- 每 tick（`StaticLineEvents`，新，`PlayerTickEvent` END，服务端）：
  1. 钢索所在区块未加载（`getChunkNow` 为空）→ 跳过本 tick（不加载）；方块实体不在、`hooks` 里已没有这个 UUID、没穿伞包、骑着别的东西 → 摘钩。
  2. `isShipyardBlock` 为真但 `shipAt` 为空 → 摘钩。在船上：玩家世界点 `pointToLocal(ship, p, false)` 转成船坞坐标；`onCableShip` = `entityShip(player)` 就是这条船。
  3. 挂钩点 = 沿轴 `snap(lo, hi, …)`，高度钢索格中心下 0.4；`dist` = 挂钩点到伞包（脚 + 1.4）。
  4. 在地上：记 `deck`（船坞/世界坐标的脚下点），离地计数清零；不在地上：计数 +1。
  5. `unhooks` → 摘钩，动作栏“拉绳脱钩”。`opens`（`belowDeck` = deck.y − 当前脚 y，同一坐标系）→ `ParachutePacks.pull(player, true)`，成功则本格加 `StaticLineTrail`（sill = deck + 0.5 高）。
  6. 跳伞灯：挂钩时和每 `LIGHT_RESCAN` tick，在钢索附近（同一坐标系，x/z ±8、y ±4，只读已加载区块）找 `jump_light` 存位置；每 tick 只读这几个缓存位置的状态。口令按 `command` 变了就发，否则每 40 tick 重发一次。
- `JumpLightBlock`（新）：`FACING`（水平）、`GO`（=有红石信号，`neighborChanged` 更新，判 `isLiveMinecraftLevel`）；发光 6；红 / 绿两套模型。

### 3.5 客户端
- `T5PackModel`（新，`LayerDefinition`，贴图 `textures/entity/t5_pack.png` 64×64）：身体上的包盖组、绕肩拉绳组、其余（底板、背带、胸扣、腰带、肩上背带头、备份伞、红色 D 形拉环在模型 −x、挂环）；两条腿上各一圈腿带。
- `T5PackLayer`（新，玩家 `RenderLayer`，`AddLayers` 时加到 default / slim）：胸甲栏是圆伞包才画；`copyFrom` 身体 / 腿；骑着 FLYING 的圆伞 → 不画包盖和绕肩拉绳；挂了钩 → 不画绕肩拉绳。
- `StaticLineCableRenderer`（新 BER，判 `isLiveMinecraftLevel`）：在船的位姿栈里画，世界点一律 `pointToLocal(ship, w, true)`，世界方向 `directionToLocal(..., true)`：
  - 挂钩的人（客户端按 UUID 找玩家）：挂钩点 → 伞包左上角，松时 `sag` 下垂。
  - 拉绳：挂钩点 → sill 外 0.4 → 按相对气流（`pointVelocity` 取负，转成船内方向；< 2 m/s 用世界“下”转船内）飘，带抖动，末端画包盖。
  - 白色细带；`getRenderBoundingBox` 无限大，`shouldRenderOffScreen` true，视距 128。
- `ParachuteRenderer`（改，圆伞分支）：`deploy` 先过 `RoundShape.t5Clock`；pitch / bank 加 `trail`（客户端在实体 tick 里用位移差算速度、平滑 0.3、转到伞的朝向坐标，记撑满时刻）和 `shock`；画法改调新的 `RoundCanopyDraw.drawT5`（28 片，伞边那一行用固定浅色 `0xD6D0B6`，其余同旧 `draw`）。旧 `draw` 和其他调用方不动。
- `ParachuteEntity`（改）：客户端记平滑速度、撑满时刻、最后骑手 UUID 与时刻（不同步、不存档）；`onSyncedDataUpdated(STATE)` 变 LANDED、最后骑手在 5 tick 内、不在水里 → 经 `DistExecutor` 调 `LandingRoll.start(uuid, gameTime)`。
- `ParachutePose`（改，`apply` 内，`arms()` 不动）：圆伞 `inflation(t5Clock(deploy)) < 0.8` 时从“数秒”姿势（双臂 −0.78 内收 ∓0.4，双腿 −0.38，低头 0.45）过渡到抓背带；挂钩且潜行且没骑伞 → 门口姿势（双臂 −0.5 外张 ±1.2，左腿 −0.4）。`apply` 开头的条件扩成“骑 FLYING 的伞，或挂钩潜行”。
- `LandingRoll`（新，纯 `java.util` 状态：`UUID → 开始时刻`）+ `LandingRollRender`（新，`Dist.CLIENT` 顶层监听类）：`RenderPlayerEvent.Pre`（LOWEST，不收已取消）在有打开的界面时跳过；否则推栈：平移到髋部（`pivot` + `lift`），绕身体前后轴转 `roll`，平移回来；`.Post` 只在本帧推过栈时出栈。
- 清理：`ClientPlayerNetworkEvent.LoggingOut` 清 `StaticLineClient`、`LandingRoll`。

### 3.6 资源
- `tools/ai/gen_t5_static_line_art.py`：生成 `t5_pack.png`、钢索方块模型 / 贴图、跳伞灯两态模型 / 贴图、方块状态、物品模型、战利品表、配方（钢索：链 ×2 + 铁锭 → 4；跳伞灯：红石灯 + 红 / 绿染料 + 铁锭 ×2）、中英文语言条目（含口令、按键名）。`zfight_lib.fix_data` 后写出。

### 3.7 明确不做
有风拖人、备份伞、机舱座椅、口令语音、拉绳物理碰撞、存档挂钩状态（重进 / 区块重载要重新挂）。

## 4 验收（不许删改）
新测试 `tools/ai/test_t5_static_line.py`（javac 编纯类 + 资源 / 源码检查 + 变异）：
- A1 `t5Clock`：t=0 → 0；3 → 6；6 → 9；18 → 26；t>18 为 t+8；连续（相邻 0.01 tick 差 < 0.05）、单调；负数原样；t=6 时长条 q=1。
- A2 `shock`：t≤0 为 0；首峰 10–11°；300 tick 后 < 0.5°。
- A3 `trail`：静止下降 → 0；向前 1 格/tick、下降 0.25、未撑满 → pitch < −60°；向左动 → bank < 0；稳定下降（fwd 0.06、sink 0.25）且撑满 10 tick 后 → 0；夹在 ±80°；NaN → {0,0}。
- A4 `landingRoll`：0 和 22 tick 全 0；t=12 时 ≥ 75°；每 0.25 tick 变化 < 15°；滚到 80° 时身体中心离地 0.2–0.45（不埋进地里）。
- A5 `StaticLineMath`：`opens` 需要连续离地 ≥ 4、低于甲板 > 0.5、> 4.5、能开伞、不在钢索船上；舱内起跳（离地 6 tick 但不低于甲板）不开；踩在钢索船上不按距离摘钩；`FAR` 强制摘钩；`snap` 夹紧；`command` 序列 0/1/2 后按灯 3/4/−1，绿灯任何时候是 4。
- A6 `T5_GORES == 28`、旧 `GORES == 24`；`test_parachute` 原断言全过（含 JS 对比）；只有 `ParachuteRenderer` 圆伞分支调 `drawT5`，空投 / 集束 / 减速伞 / 反推伞仍走旧 `draw`；浅色带颜色不经染色（源码）。
- A7 T-5 模型：所有部件贴着身体 / 腿（每块至少一面贴住或嵌入 ≤ 0.6 px），没有两块共面重叠；红色拉环在模型 −x，备份伞在身前（−z），主伞包在身后（+z）；贴图 64×64，拉环区域红色、TOP 区域有字。
- A8 方块模型：钢索、跳伞灯两态 zfight 干净；跳伞灯两态亮灯颜色分别在红 / 绿色相。
- A9 源码：新类都是顶层类；`ParachuteNetwork` 协议 "1"、只有一个 C2S 包、服务端走 `pull`；`pull` 查 `worn`、`canDeploy`、冷却；钢索 `saveAdditional` 不写 `Hooks` / `Trails`、不 `setChanged`；`deck` 不进更新标签；`StaticLineHooks` 停服 / 登出 / 死亡 / 换维度清理并同步钢索；`StaticLineClient`、`LandingRoll` 登出清理；钢索 tick 先查 `getChunkNow`；方块实体、渲染器、`use`、`neighborChanged` 判 `isLiveMinecraftLevel`；无空 catch；`LandingRollRender` Pre/Post 成对；第 15 条列出的旧类仍不含客户端类和通道。
- A10 回归：`test_parachute`、`test_paraglider_lines_smoke`、`test_retro_chute`、`test_drag_chute`、绳降相关测试全过；`build_parachute_demo.py` 生成成功。
- A11 变异 ≥ 12 个全抓（例：`opens` 不要求离地 4 tick、不要求低于甲板、`t5Clock` 段错位、`shock` 不衰减、`trail` 不淡出、拉环放到左边、浅边进旧 `draw`、存档写挂钩、`pull` 不查冷却、割伞不等松开）。
- 游戏内（交整合线）：
  1. 伞包能穿进胸甲栏，第三人称看到整套 T-5；滑翔伞穿不上；穿着时胸甲不能同时穿。
  2. 机舱顶装一排钢索，空手右键挂钩，看到拉绳；舱内走动挂钩跟着滑；舱内原地跳、下台阶不开伞。手里拿着东西右键钢索没反应，提示里写明空手。
  3. 从悬停的直升机 / 飞行中的飞机跳出：约 4.5 格后自动开伞，长条 → 撑开 → 前后摆；拉绳和包盖挂在门外飘 30 秒；空手潜行右键钢索收回。高速飞行、专用服、有延迟时站在机舱里不会被脱钩或误开。
  4. 不挂钩：手拿伞包空中右键、穿着伞包空手空中右键、贴着船体下落对方块右键、绑定的“拉开伞包”键都能开伞；割伞后立刻再按不会再开（冷却）。
  5. 跳伞灯红石控制红 / 绿；挂钩后动作栏依次出口令，灯变绿当即出“跳！”。
  6. 落地第三人称看到侧滚，第一人称镜头不动，能马上走动；落水、割伞不滚；物品栏人物预览不滚。
  7. 自动开伞时按着潜行不会被割伞；松开再按住 1 秒才割。
  8. 伞包耐久用到最后一次：开伞正常，伞包碎了以后背包层不再画。
  9. 挂着钩退出重进、拆掉钢索、飞机飞出视距卸载：都自动摘钩，不报错。创造飞行 / 鞘翅 / 入水带钩：远了自动摘钩。
  10. 染成别的颜色：伞衣变色，浅色伞边不变。
  11. 专用服：其他玩家看到的背包、拉绳、侧滚一致；日志无报错。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 编译：本环境无 Gradle，只做 javac 语法解析；`compileJava` 交整合线
- [ ] 测试全跑，通过数照实写
- [ ] 新增静态状态清理（`StaticLineHooks`、`StaticLineClient`、`LandingRoll`）
- [ ] 协议：新通道 `radaraddon:parachute` v1；主通道不动；存档键：无新存档键（只在同步标签加 `Hooks` / `Trails`）；注册 ID 新增 `static_line_cable`（方块 / 物品 / 方块实体）、`jump_light`（方块 / 物品）
- [ ] `git merge-tree` 与整合线无冲突

## 6 结果（执行者填）
- 提交：`feat/pc6-t5-static-line`（基线 integrate-20261014@20dc4267d），提交号见推送记录。
- 做了：第 3 段全部（纯计算、穿戴、钢索与挂钩、跳伞灯与口令、独立通道、背包层、钢索渲染、T-5 伞衣、姿势、侧滚、资源）。
- 偏离：28 片没改共用的 `GORES`（旧测试 R10 用固定片号量宽度，改了会挂），改成只给伞兵伞的 `T5_GORES` 重载；`ParachuteRenderer` 圆伞仍调 `RoundCanopyDraw.draw(…, true)`（旧测试钉了 `RoundCanopyDraw.draw(`），由它转给 `drawT5`。
- 离线验证（编译通过 ≠ 本条）：`python tools/ai/test_t5_static_line.py` 109/109，变异 22/22（含代码审查 r1 的修正）；旧测试 `test_parachute` 123/123、`test_paraglider_lines_smoke` 22/22、`test_retro_chute` 124/124、`test_drag_chute` 93/93、`test_rappel` 54/54、`test_rappel_mp` 19/19、`test_rappel_topout` 13/13、`test_rappel_anchor_model` 15/15；`build_parachute_demo.py` 生成成功。回归：新测试在基线上 A0（`t5Clock` 等不存在）编译即失败。
- 编译：本环境无 Gradle / MC jar，改动的 30 个 Java 文件只做了 javac 语法解析。**编译待整合线 `compileJava`。**
- 运行：全部待实机（第 4 段游戏内 1–11）。
- 美术预览（按模型方块和贴图平均色渲染，非游戏截图）：`docs/ai/previews/parachute/pc6-t5-preview.png`。
- 代码审查 r1 后的修正（行为补充，第 3 段对应处照此理解）：
  - 自动开伞按着潜行：开伞后 `CUT_GRACE` 20 tick 内的空档不算松开（服务端往返期间潜行会被原版清掉）。
  - 割伞后该种伞包冷却 `COOLDOWN`（`ParachuteEntity` 进入 CUT 的服务端路径），不能立刻再开。
  - 对同一条钢索上任意一格（同轴、同行、在挂钩的 lo..hi 内）右键都算摘钩；坐着不能挂钩（提示“先站起来”）。
  - 服务端 `RightClickBlock`：刚开伞 10 tick 内的方块右键不在服务端执行（客户端已取消、原版仍会发包）。
  - 钢索每 20 tick 丢掉服务端已不持有的钩；渲染器对离钢索超过 `FAR` 的玩家不画拉绳。
  - 侧滚的成对标记每帧（AFTER_SKY）清空；名牌会跟着侧滚，属已知。
  - 只有站在地上才会把伞包换到胸甲栏（鞘翅滑翔、水中右键不换）。
  - `AddLayers` 先取 `LivingEntityRenderer<?, ?>` 再 `instanceof PlayerRenderer`。

### r2 跳伞灯模型（用户 11-14 截图 "灯的模型需要改"）
- 原因：v1 把 16×16 的灯片贴图整张压到 5×3 的面上（圆变扁椭圆）；外壳是平板箱子贴在大背板上；遮光罩是两片平板。
- 改法（分支 `fix/jump-light-model`，`gen_t5_static_line_art.py`）：
  - 窄背架上一个 8×14 的橄榄绿外壳，红上绿下两盏圆灯。
  - 每盏灯：灰黑金属灯圈（像素圆，两块）；灯片 4×4，按 1:1 贴图，四角画成灯圈颜色，读作圆形；三面遮光罩（顶 + 两侧），比灯片凸出。
  - 亮的那盏仍然全亮（`forge_data`），外壳贴图去掉了边线（小面上会显示成条纹）。
  - 选框随之改为 (4,0.5,0)-(12,15.5,6)。
- 验证：`python tools/ai/test_jump_light_model.py` 26/26（灯片 1:1、圆形、灯圈和三面遮光罩、连成一体、zfight、只有一盏全亮；v1 模型在 1:1 检查上失败）；`test_t5_static_line` --quick 100/100。前后对照图：`docs/ai/previews/parachute/jump-light-v1-v2.png`。运行待验（看外观）。

### r3 自由下落 50 格再自动开伞（用户 11-15 "我希望自动开伞能等人出飞机后 下降50多格再开伞或者玩家也能自己手动开伞"）
- 分支 `feat/static-line-freefall`（从 integrate-20261014@845361b41）。
- 改了什么：出舱（原 `opens` 条件不变）不再立刻开伞，改为“上保险”。
  - 拉绳在舱门脱开，留在门外，不带包盖。
  - 服务端记下出舱高度（`StaticLineFall`）。
  - 自由下落满 `FREEFALL` = 50 格时自动开伞；或者地面已进入 `safeHeight(下落速度)` = 12 + 10×速度 格内时提前开（低空跳也能软着陆）。
  - 下落中任何时候都能自己开伞（空手右键、贴船体对方块右键、拉开伞包键；手持伞包右键照旧）。
  - 开伞后、着地、入水、脱下伞包、换维度、登出、死亡都会取消保险。
  - 动作栏：出舱提示，每 0.5 秒倒数“再 N 格自动开伞”，开伞时显示“自动开伞！”。
  - 地面检测：从脚下沿自己这一列往下射线（`WorldShipRayClip`，含 VS 船甲板）；这一列就是玩家所在区块，已加载。
- 验证：`python tools/ai/test_static_line_freefall.py` 27/27，变异 8/8。
  - F1：0.1–3.92 格/tick（原版终端速度）每个下落速度下，`safeHeight` 都比 `ParachuteMath` 圆伞实际减速距离多 ≥ 7.6 格。
  - F3：从门下 20–600 格整跳模拟都是软着陆（0.25 格/tick），高空 50.3 格开伞。
  - 旧测试：`test_t5_static_line` 109/109（旧断言未改）、`test_jump_light_model` 26/26。
  - 改动的 Java 只做了 javac 语法解析，编译、实机待验。
- 实机待验：挂钩跳出去，动作栏倒数，约 50 格自动开伞；倒数时空手右键或按键能提前开；从 20–40 格低空跳出也来得及开伞、不摔伤；门外拉绳不带包盖。

### r4 俯冲出门（用户 11-18："玩家路径也要修"，照 PC-7 `feat/pc7-dive-exit`）
- 分支 `feat/pc6-dive-exit`（从 integrate-20261014@d492cc7e4）。
- 问题：解锁条件里"在门槛下方多少"（`belowDeck`）按钢索所在船的本地坐标量。飞机在出门时俯冲、比人掉得快，按本地坐标他一直在门槛上方，不解锁，到 FAR 摘钩，伞不开。
- 改法（`StaticLineHooks.tick`），与 NPC 路径同一条规则：
  - 在空中、脚下 `EXIT_CLEAR` 格内没有方块（含 VS 船）的第一个 tick，记下出门高度 `StaticLineRef.exitY`；站到甲板上清掉。
  - `belowDeck` 改为 `NpcJumpRules.belowAfterExit(本地坐标下的值, exitY, 当前 y)`，取本地坐标下的值和出门后在世界里掉了多少，两者中的大值。
  - `StaticLineMath.opens(...)` 的调用和其余判断不变。
- 离线：
  - `python tools/ai/test_pc6_dive_exit.py` 16/16，变异 5/5。
  - 俯冲：修复前一直不解锁，到 FAR 摘钩；修复后第 9 tick 解锁。
  - 平飞、爬升：解锁 tick 与修复前相同。
  - 俯冲中在舱内跳：不解锁。
  - 旧测试原样通过，旧断言未改：`test_t5_static_line` 109、`test_static_line_freefall` 27、`test_parachute` 123、`test_pc7_npc_parachute` 81、`test_pc7_dive_exit` 13、`test_pa2_hook_at_door` 11。
  - 用户允许把旧测试的钉死文本放宽成行为断言，结果用不上。
- 编译：容器 TK-017 底座，伞降包连同改动编译通过。
- 真 VS 运行（测试账号本人跳，详见 `tools/ai/pc7/realvs/README.md` 的"PC-6 玩家俯冲出门"）：
  - 甲板已记下（先在门槛上站着挂钩）：修复前后都在出门第 10 tick 解锁、开伞、落地伤害 0。原因是 VS 会把站过船的实体随船拖 20 tick，俯冲对他相当于平飞。
  - 甲板没记下（挂钩同 tick 出门）：修复前一直不解锁、不开伞（第一轮摔死，第二轮落地没扣血）；修复后第 12 tick 解锁、开伞、落地伤害 0。
  - 俯冲中在舱内起跳 3 次：修复后出门高度一次也没记，没有解锁。
  - 录像：`tools/ai/pc7/realvs/video/pc6-dive-*.mp4`。
- 结论：玩家正常站着挂钩出门时，VS 拖带已经掩盖了这个问题；修复补的是没被拖、或甲板没记下的情形，平飞、爬升行为不变。
- 运行待验：多人、高延迟；真 `WorldShipRayClip`（测试用的是替身加 VS 的 `clip_replace`）。

### 空中失去静力绳（玩家路径）：用户决定不做（11-18）
- NPC 那条路径已改：空中失去静力绳就上保险，`fix/pc7-line-lost`，见 PC-7 卡 §6。
- 玩家路径维持现状：钢索消失时只摘钩，玩家可以自己拉开伞包。
- 用户原话（经整合会话转达）："飞机在空中被删这个概率很小，其实不用考虑"。

### r5 用过的静力绳开伞后自动收回（用户 11-18）
- 起因：PA-3 录像里，伞兵全部出门后，几根用过的静力绳从舱顶钢索斜着拖出尾门，挂 30 秒（`TRAIL_TICKS`）。NPC 流程里没人去收。用户原话："那个线缆都被他们拉扯到飞机外了"。
- 用户的选择：开伞后自动收回。
- 分支 `feat/static-line-reel`，基线 integrate-20261014@1ca425ec7。
- 改法：
  - 每根用过的绳记下是谁的（`StaticLineTrail.who`，只在服务端）。`hookToTrail` 本来就收伞兵的 UUID，调用处被旧测试钉住，不用改。
  - 服务端每 tick 检查：伞兵已骑上 `ParachuteEntity`，就从这一刻开始收绳（`reelFrom`，经 update tag 的 `R` 同步）。如果伞兵一直没开伞（死了、走远了），出门后 `REEL_AFTER` = 200 tick 也开始收。
  - 收绳持续 `REEL_TICKS` = 40 tick（2 秒），之后服务端删掉这根绳。`TRAIL_TICKS` 的上限和潜行空手右键手动收绳都照旧。
  - 客户端只画还没收进去的那一段：从末端往回缩，带缓动，包盖跟着末端滑回。
  - 纯函数 `StaticLineMath.reelNow` / `lineLeft`。
  - 不存盘，不标脏，不加包。
- 编译通过：容器里用真 MC + Forge 编译伞降包，抓出并修好了一处 Java 17 不允许的写法（对已是 `Entity` 类型的值做 `instanceof Entity e`）。
- 离线：`python tools/ai/test_static_line_reel.py`。
  - 纯规则（javac）、源码检查，变异 7/7；
  - 旧测试原样通过：`test_t5_static_line`、`test_static_line_freefall`、`test_pc7_npc_parachute`（--quick）、`test_pc6_dive_exit`。
- 运行已验（容器真客户端 + VS，`tools/ai/pc7/realvs/` 的 `-Dpc7.reel=true`，镜头对着舱门，逐 tick 记钢索上的绳）：
  - 修复前：出门第 9 tick 拉出绳，第 36 tick 开伞；开伞后 300 tick 绳仍挂在门外。
  - 修复后：第 9 tick 拉出绳，第 36 tick 开伞，第 37 tick 开始收，第 77 tick 收完（开伞后 41 tick）。
  - 有录像。
- 运行待验：飞行中的 VS 机身（这里机舱静止，绳是垂着的，没有迎风飘）；多人时其他玩家看到的收绳。

### r6 舱内扣绳时画出静力绳（用户 11-18："钢索在飞机里面没渲染，但是在伞兵出去后才渲染"）
- 根因：PA-3 接手会话读码，本会话核对属实。NPC 只在出门那一刻挂钩（`ParaJumps.jump` → `NpcParachutes.hookAtDoor`）。舱内的扣绳、站门只是姿势（JUMP_ACT），钢索方块实体的 `hooks()` 里没有他，所以没有绳可画。另外，真挂钩那一路会跳过骑乘中的人。
- 决定：服务端挂钩时机不改，以免碰到 PC-7 的甲板、离甲板解锁语义。改为在客户端画。
- 分支 `feat/static-line-cabin`，以 `fix/chute-skip-draw` 为底。
- 改法：
  - 新增 `client.StaticLineCabinHooks` 和 `StaticLineCabinHook`，都是顶层类。调用方每帧登记"他在舱内扣着绳"，并给一个他身边的舱内方块（钢索所在坐标系）。
  - 在已加载的方块实体里，找 `LINE` + 1 格内最近的钢索格，归他；他换格或过了 `RELOOK` 才重新找。登记后 `FRESH` = 2 刻内有效。
  - 钢索渲染器从这一格的范围内（snap 限在本格）画到他的包顶，和真挂钩用同一种下垂的绳。一人只对应一格，不会画两次。
  - `StaticLineClient.hooked` 也把这类人算作挂钩，所以包上收着的那截绳会隐藏，和真挂钩时一样。
  - 出门后真挂钩接管，登记过期。
  - 调用方是 `para.client.ParatrooperPoses`：扣绳或站门、且骑着载体时登记。这一处在 `feat/para-p3-anim`。
- 编译通过：容器里用真 MC + Forge 编译。
- 离线：`tools/ai/test_static_line_cabin.py`，源码检查加变异；旧测试原样通过。
- 运行已验（容器真客户端，`tools/ai/pc7/realvs/` 的 `-Dpc7.cabin=true`）：舱内一个僵尸，服务端没挂钩，客户端登记。修复前没有绳；修复后一根绳从舱顶钢索垂到他的包顶。截图在 `shots/`。
- 运行待验：真伞兵骑载体扣绳、站门的情形，在 PA-3 测试台验。

## 7 风险与未知
- 出舱时 VS 是否把飞机速度带给玩家：带了，伞在身后拖着开；没带，就竖着开。两种都不出错，只影响观感。
- 服务端玩家位置落后船体变换（延迟 × 船速）：站在钢索船上时不按距离判；出舱后距离被高估，最多早开一点。
- 船上 BER 画到世界里的玩家：沿用吊机缆绳的做法（`pointToLocal(..., true)`，TK-015）。
- `RenderPlayerEvent.Pre` 被别的模组取消时我们不推栈；Post 只在推过栈时出栈。
- 其他模组改玩家模型（动作模组）时，T-5 层跟着身体 / 腿的姿势走，可能对不上，属已知限制。
- 多层机舱：从上层掉进下层且离钢索超过 4.5 格会开伞，属已知限制。

## 8 审查结论
### Fable r1（卡）：修后可做；20 条全部并入
- 阻断 1 `shock` 首峰与 A2 矛盾 → 振幅 13.5，A2 改 10–11°。
- 阻断 2 `stepRound` 字面量被钉 → 物理不改，`t5Clock` 只给画面。
- 阻断 3 手持开伞写法被钉 → 手持路径不动，`pull` 只管穿戴 / 自动。
- 阻断 4 甲板误开伞、高速船误脱钩 → `opens` 要连续离地 4 tick + 低于甲板 0.5 + `canDeploy` + 不在钢索船上；踩在钢索船上不按距离摘钩。
- 阻断 5 `trail` 稳态常偏 → 撑满后 10 tick 淡出；bank 符号写死并验收。
- 应修 6 侧滚触发顺序 → 记最后骑手，LANDED 5 tick 内才滚，割伞 / 落水不滚。
- 应修 7 A4 不可同时满足 / 埋地 → 写明缓动、t=12 ≥ 75°，绕髋转并下移。
- 应修 8 潜行割伞连锁 → `holdCutUntilReleased`。
- 应修 9 `deck` 每 tick 同步 → 只留服务端，结构变化才同步，不 `setChanged`。
- 应修 10 同步加载区块 / 僵尸钩 / 船坞无船 / 飞走 → `getChunkNow`、UUID 复核、无船摘钩、`FAR`。
- 应修 11 包路径没查冷却 → `pull` 统一查。
- 应修 12 `RightClickEmpty` 覆盖不全 → 加 `RightClickBlock` 兜底 + 按键。
- 应修 13 客户端类泄漏 → 状态类纯 `java.util`，监听类单独 `Dist.CLIENT`，实体走 `DistExecutor`。
- 应修 14 规则缺项 → 顶层类、`isLiveMinecraftLevel`、客户端清理、登出死亡删钩并同步。
- 应修 15 28 片波及减速伞 / 反推伞 → 改为只给伞兵伞的 `drawT5`，旧 `draw` 不动。
- 应修 16 验收缺口 → 游戏内 1、2、4、6–10 补齐。
- 小 17 长条顿挫 → [3,6]→[6,9]。
- 小 18 浅边锯齿 → `BAND_FROM = 7/8`，按网格行上色。
- 小 19 绿灯延迟、悬停方向 → 灯位缓存每 tick 读状态；“下”用 `directionToLocal`。
- 小 20 物品栏预览跟着滚 → 有界面时跳过。

### Fable 代码审查 r1（17b6be78d）：修后合；1–8 全部修正
- 1 有延迟时自动开伞按潜行仍会割伞 → `CUT_GRACE` 宽限。
- 2 割伞后可立刻再开 → 进入 CUT 时给该种伞包加冷却。
- 3 对同一钢索另一格右键重新挂钩、摘不掉 → `onSameCable`。
- 4 贴船体右键时服务端仍执行方块交互 → 服务端 `RightClickBlock` 取消（刚开伞 10 tick 内）。
- 5 僵尸钩 → 钢索按服务端索引清理；远处不画。
- 6 Pre 被后续监听取消时 `PUSHED` 错位 → 每帧清空。
- 7 坐着挂钩被静默摘掉 → 拒绝并提示。
- 8 鞘翅滑翔中右键会换下鞘翅 → 只在地上穿。
- 9 编译关注点：`getSkin` 改为先赋给 `LivingEntityRenderer<?, ?>`；其余签名审查者逐项核对无误。
- 新增检查与变异（A9 “code r1” 7 条、变异 5 个）全部通过；复审待整合线编译后一并看。
