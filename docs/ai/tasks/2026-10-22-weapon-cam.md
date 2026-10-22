# WC-01 武器跟随视角实测（进游戏验收）

> 给执行者：这张卡就是你的提示词。代码已写完，本卡只做编译、进游戏验证和录像；发现问题记录现象和日志，不要改设计。第 4 段验收不许删改。

- 状态：草稿
- 来源：用户 10-22（"和战雷或者战舰世界差不多的导弹跟随视角"；选定：B 切换 + 可选自动、本机照常操作、制导导弹 + 航弹/制导炸弹、B 键）
- 执行：Grok 4.7 / xhigh；允许替代：无
- 准入：执行者必须能本机 `reobfJar --offline` 并进游戏（隔离/复制实例，不碰三个整合包）
- 审查：Claude Opus 5.5 / 高；专责验收：无
- 基线：`feat/arm-seeker`（本卡提交）｜分支名：`feat/arm-seeker`
- 部署：本卡不部署 ｜ 合并整合线后由 Grok 4.6 部署
- 相关技术卡：已查，无
- 不许碰：协议号（本改动只在客户端）、MITL 弹头视角（吊舱 V 键）

## 1 目标与玩家可见结果
发射导弹或投弹后按 B：镜头平滑追在弹后，鼠标环视（停手 1 秒回正后方），滚轮调远近，镜头不穿地形；键盘仍操作本机。命中/引爆后停在原地看爆炸 1.5 秒（"命中"），自动回本机。底部显示速度、高度、距本机、下落中的预计落地时间。Shift+B 开关"发射后自动跟随"（默认关）。演示：`docs/ai/previews/weapon-cam.html`。

## 2 已证事实
- 改动只在 `MissileChaseCamController` 的普通跟飞模式；`isFollowView()` 排除 MITL 与雪花屏，二者代码路径未改。
- 普通跟飞不再 `setCameraEntity` 到本地假实体：原版 `LocalPlayer.serverAiStep` 只在玩家是镜头实体时应用移动输入，所以"本机照常操作"必须保留玩家为镜头实体，镜头位置在 `ComputeCameraAngles` 每帧改。
- B 同时是头瞄锁定（`HEADTRACK_LOCK`）、声呐、指示器 RTS、无人机站吊舱拒绝开火的键；这些界面打开时 `WeaponCamKeys.free()` 不触发跟随。
- `python tools/ai/test_weapon_cam.py` 27 项全过；EO 相关回归（eo_field_client/eo_reset/eo_tgp_client/eo_wingman_controls/tel_gunner）通过；far_lock_fixes 的 D9 一项在本改动前就失败。

## 4 验收（不许删改）
1. 编译：`reobfJar --offline` 通过（含 sealCores）。
2. 驾机发射一枚制导导弹，按 B：镜头追在弹后、无抖动/跳变；鼠标拖动可环视，停手约 1 秒回正后方；滚轮改远近。录像。
3. 跟随期间 WASD/油门等仍控制本机（飞机/船继续按键盘操作，不急停）；按 B 返回时本机视角不被拉回发射时朝向。
4. 命中：镜头停在原地看爆炸，显示"命中"，约 1.5 秒后回到本机；B/ESC 可提前返回。
5. 导弹飞出客户端实体追踪范围（>256 格）后镜头仍连续移动（服务端位姿插值），不卡顿到每 0.1 秒一跳。
6. 投航弹/制导炸弹按 B：可跟随，底部出现"落地 ~N s"。
7. Shift+B 打开自动跟随后，发射即自动进入；再 Shift+B 关闭；重启游戏后保持设置。
8. 头瞄 HUD / 声呐 / 吊舱打开时按 B：仍是原功能（锁定/拒绝开火），不进入跟随。若 B 完全无反应（Forge 同键只派发给一个绑定），在按键设置里给"武器跟随视角"换键后复测并记录。
9. 吊舱 V 键 MITL、雪花屏行为与之前一致。
10. 回归：`test_weapon_cam.py`、`test_eo_reset.py`、`test_eo_tgp_client.py`、`test_eo_field_client.py` 全过。

## 5 自检
- [ ] 已推送（若有日志/截图提交），提交号：
- [ ] 编译通过（命令 + 输出末几行）
- [ ] 第 4 段逐条结果（通过/失败/现象），附录像

## 7 风险与猜测
- 骑乘 VS 船时，VS 相机 mixin 已由 `DetachedWorldCamera` 跳过；若镜头仍被钉回座位，记录船/座椅类型。
- 视角晃动（view bobbing）与受伤抖动仍按玩家本身生效，若干扰明显只记录。

## 10-22 回报：“视角还在原地”（HUD 速度在变，镜头停在发射处）
- 未定根因。已改：服务端位姿（每 2 tick）新鲜且与客户端弹体相差 >8 格时，镜头跟服务端位姿。
- 诊断：每次跟随前 15 秒每秒一行 `[WeaponCam] id= src=client|server|stale client= server= fresh= drift= target=`。`src=stale` 说明两路都没位置；`drift` 大说明客户端弹体停住。
