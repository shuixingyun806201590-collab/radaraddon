# 卡车移动测试 / 云影探针 / 道路生成边界

执行：本会话 Codex。用户要求先用提交的卡车.vschem 验证轮胎地面 AI，完成后给测试版本；随后追加无雷云下阴影约每秒闪亮、未探索道路如何提前建成的问题。

## 卡车
- 原始 VMod 单船、无实体，归档 tools/ai/fixtures/truck.vschem；原用户文件不改。
- 复用 GroundDriver 汽车模式、GroundDriveOverride、GroundNavGoto / GroundNavPilot 寻路与物理轮胎，未增加瞬移/外力代替轮胎驾驶。
- 保留全部原始车体、Copycat 材质、容器/轮胎调校 NBT；仅移除旧船坞 Create 运行时引用。在空格 (2,-2,-1) 加地面核心。
- 驾驶室与独立前轴在 +X，原轮胎 facing=west 会选后双轴转向；导入时 facing 改 east 并交换 side，轮胎挂点不动。模型轴距臂6m、轮距5.25m、外形12x6格。速度上限6m/s、坡度/刹车为保守原型估计，尚未卡车实测标定。
- DriveModel=truck 保存于核心，重进世界仍用卡车车型。旧核心继续自动识别履带/IFV轮胎。
- 新无武装建造分支不装炮、不挂 CBC 火控。只由 OP /radar_ai truck spawn 显式生成；不加入随机刷新池。
- 测试：开阔平地 spawn，等落地，站到附近目标点执行 /radar_ai ground goto ~ ~ ~ 4；status 查速度/转向/寻路，stop 刹停。范围256格，选择最近地面AI车。
- 已跑原地面驾驶闭环289门（--no-mutants）；蓝图单独验证原始方块/NBT及轮胎挂点、转向轴。卡车真实MC移动、障碍/坡地仍待用户验证。

## 云下闪亮
目前未确认根因，未改天气参数。现有 /radar_farmesh trace start → stop 的 CSV 增加11列：cloud_active、shadow_ready/layer/started_tick/completed_tick/fade_permille/sun_angle_micro、sky_flash_ticks、storm_event_count、weather_game_tick/partial_milli。只在记录时读CPU状态，无GPU读回、逐帧日志或新增扫描。
站在能复现处录10–20秒即可先分辨天空闪光、阴影缓存失效/重启与时间跳变；纹理采样本身问题仍需后续证据，不能凭缓存状态断言已经修复。

## 道路/城市（代码核对与待定方案，未改生成系统）
- CampaignRoadBuilder 当前只铺所有相关区块已加载的路段，不主动加载；规划路网与建成路面是两层。
- CampaignCityFarWork 已借用 DH 全局 non-ticking 预备队列逐块远建，但 allowed/observed 与玩家观察范围有关，并非全大陆预生成。
- 方向：规划先行；远处车队仅虚拟沿图运行；实体化前小窗口短租约生成/铺路/验证再放车，完成后释放。长期静态道路/城市建筑可迁到新块生成阶段，动态防御/容器初始化留服务端加载阶段。
- 首次生成挂钩不会凭空让从未生成的区块落盘；要求玩家到达前真实建成仍需预算化预生成。已有存档必须走增量施工及保护/日志路径，不能用新世界生成逻辑覆盖玩家建筑。当前没有承诺零区块票或后台建造零成本。

构建/部署：源码 fb52ddc7f，reobfJar/sealCores 成功（2m39s），已快进合入 integrate-20261014。检测游戏退出后已备份旧 B1DFB107、部署海猴 2C817B95，复制回读 SHA256 一致。发行及备份目录 D:/CodexBuilds/releases/truck-movement-20261212-013135。未启动游戏；实机与专服待验。卡车未加入车队任务、奖励或战区自动实体化。


## TAOV 纠正与云影修复（同日追加）
用户要求改包，并指出必须参照坦克完整 TAOV 流程。参考 Claude 的 `工作经验/tech/TK-026-ai-enemies-guide.md`、GV-9、GV-16 和 `ground-reuse.md`：上一版仅 VS 造船是错误接线，现予以纠正。
- 卡车增加 ai_schematic / ai_manager（沿用 T-72 管理设定），独立 radaraddon:truck TAOV 蓝图；truck_test 独立手动类别，未接入随机生成器。注意 TAOV 的 weight=0 不等于禁止随机抽取，隔离依靠类别。
- GroundTankSpawner 对 truck 必须走 TAOV，不允许缺模板时退回 legacy。TAOV 池分配→加载→按核心车头旋转→等待核心与物理质量→管理器满血质量重置→无武装完成。轮胎仍由既有 GroundPilots/导航驱动，无新增战斗或运输调度。
- 回池先停止 goto，再删除整个 pilot，避免池船号复用继承旧车型锁定/驾驶意图。
- 用户 farmesh-flight-1797010821066 样本 3888 帧，sky_flash_ticks 与 storm_event_count 均为 0；51 次时间小幅回退。旧云影计划器遇负时间差直接使 ready 失效，阴影归零再渐入。改为本地单调调度时钟，保留云密度冻结的原始时间；超过20tick大回退、过期、夜间/位置/太阳变化继续失效。未修改闪电或雷声频率。
- 检查：原生产计划器在小回退断言失败，新版通过；3888帧/51次回退重放无回退导致的缓存丢失。复现工具 `tools/ai/weather_immersion/lighting/check_shadow_clock.py`，精简原采样时间/太阳字段同目录 CSV；这是 CPU 调度重放，非游戏画面验收。
- 蓝图两项测试逐格对照源 NBT/轮胎挂点、TAOV 坐标/调色板/BE数据往返与索引注册；jar AI 34份检查无错误（truck 不在 bundled 自动列表为预期提示）。完整构建/部署结果待追加。


### 本轮交付
源码 ac959d0915fe4617f6eb825fc30f11b310854e87 已快进合入 integrate-20261014，保留先前R1–R4/HUD/PAC修复。
reobfJar 与 sealCores 全部成功；附加 classpath 导出首次误用相对目录失败，修正临时脚本后重跑成功，未影响已封存 jar。完整云影四生产类/真实MC Vec3/GL记录边界255项通过（不是完整Forge运行），回放3888帧51次回退通过，旧源在小回退断言失败。
海猴游戏退出后已备份并覆盖 early-warning-0.1.7.0.jar，SHA256 01A888980D7B2A851CB78A5EB1C013101F5E8AB46551D760973DFA9BD67553B0；旧2C817B95在 D:/CodexBuilds/releases/truck-taov-shadow-20261212-015606/previous-early-warning-0.1.7.0.jar，复制回读一致。主385/ext16未改，专服未同步。
测试：开阔平地 `/radar_ai truck spawn`，等落地后走到目标点 `/radar_ai ground goto ~ ~ ~ 4`；`/radar_ai ground status`、`/radar_ai ground stop`。新生卡车才具有TAOV管理器，上一版已生成的普通VS车不会自动转换。卡车真实移动/损毁回池与云影画面仍待实机体验。
workspace check：经验索引本次新增后已收缩到预算内；历史交接超限与6份既有lesson超限未擅自改其他任务，sense guard通过。
