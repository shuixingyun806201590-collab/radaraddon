# 吊舱手感与显示（战争雷霆风格）：Grok 收尾与实测

- 状态：runtime-pending｜owner：Grok（下方 G1–G6 实施 + 实测）｜reviewer：Claude 或 GPT（非本卡作者）
- 基线：已合入 main（分支 `eo-tgp-feel` 的 `3c7a06e`）；Grok 从 main 开分支实施。**未构建、未部署**；本机无 Forge 依赖，客户端类只做了语法解析和纯函数测试。
- 预览（非游戏截图）：<https://claude.ai/artifact/62yRfAiPtBvF2mkH8BoL3g>
- 边界：只改吊舱镜头、显示和热像画面。**不改**服务端观测/跟踪判定、发射合同、导引头、弹药制导与瞄准解算；跟踪平滑只影响画面。`radaraddon:optical` 协议、NBT、注册 ID 均未改。

## 已完成（Claude）
1. 云台：`POD_GIMBAL_RATE` 540°/s（原 120°/s + 停手 0.1 s 丢弃余量，快速甩鼠标“指哪不到哪”）。角度限位不变。
2. 跟踪平滑：`client/eo/EoTrackFollow`。仅 fresh TRACKING 时用客户端插值的目标实体/船位置（规则同服务端：实体位置+偏移）；ACQUIRING/MEMORY 只缓动到服务端 aim，不显示被遮挡目标的实时位置。原来锁实体时镜头按 10 Hz 跳。
3. 光学：吊舱自带 5 档视场 40/20/10/5/3.5°（`EoCameraMath.POD_FOV`），不再跟玩家 FOV；滚轮一格一档（触控板小数累计），对数空间 0.11 s 平滑。线上 `zoom = fov/70` 含义不变，旧存档值吸附到最近档。
4. 键位：F 一键锁定/解锁（跟踪/捕获/记忆中按 F 即解锁，G 保留）；N 循环 电视→白热→黑热（黑热仅本地显示，`LaserPodFlirEffects.setBlackHot` 只重建后期链、不清表面缓存）；新增 X 精简/完整显示。
5. HUD：`client/eo/EoTgpHud` + `EoTgpText`。白色描边符号；全屏细十字（避开航向带和下方文字）；跟踪框贴在平滑后的目标上：PT 四角括号按目标角尺寸缩放、AREA 方框加十字、ACQ 虚线由大到小、MEM 琥珀闪烁；左上 TV/IR WHT/IR BHT、视场档、PT/AREA/MEM、LSR 代码与 LASE 闪烁；右上视场档位格；下方距离/TOF/所选武器；右下万向节位置（近限位琥珀 GIMBAL）。RWR/ESM/挂架/在途弹仅 X 完整显示；按键提示进入后 8 秒。僚机未就绪时仍走旧显示。
6. 热像：`program/flir.fsh` 重写（GLSL 已用 glslangValidator 通过）：发热物体用自身可见光明暗调制、天空最冷、高通保留纹理、热源光晕（邻点也须通过深度检查，不透墙）、24 Hz 颗粒；`post/flir_bhot.json` 为黑热（Polarity=1）。
7. 测试：新增 `tools/ai/test_eo_tgp_feel.py`（340 项）；`test_eo_field_client.py` 桩补 `EoCameraMath` 并加“吊舱视场不随玩家 FOV”断言（17 项）；`test_eo_camera`、`test_eo_client_session`(18)、`test_eo_views`(16) 通过。

## G1–G6：交给 Grok（简单、范围明确）
- **G1 编译与构建**：本机 `compileJava --offline` 修类型错误（不得改上面行为）；`reobfJar --offline` 含 sealCores。
- **G2 客户端偏好保存**：用 Forge `ModConfig.Type.CLIENT` 保存 完整/精简、黑热、鼠标灵敏度（`slewSensMul`），进入吊舱时读取；不存服务端。
- **G3 提示音**：仅客户端、原版音效即可：进入 TRACKING 一声短音、跟踪丢失（→MEM/LOST）一声低音、激光开始/停止各一声；同一状态不重复响；可在 G2 配置里关闭。
- **G4 激光计时**：状态区 `LSR 1688 LASE` 后显示本次照射秒数（客户端从 `s.laser` 由假变真开始计时）。
- **G5 界面缩放**：GUI 缩放 1–4、16:9/21:9/16:10 下检查 HUD 元素不重叠不出屏；必要时按 `w/h` 比例调整 `EoTgpHud` 中的固定偏移（只改位置，不改元素）。
- **G6 僚机吊舱显示统一**：`LaserPodHudRenderer` 中 `wingmanEntityId != 0 && !EoClientSession.ready()` 的旧路径改用 `EoTgpHud` 风格（白色描边），保留僚机专属的模式行与按键提示。不改僚机控制逻辑。

## 实测清单（每项写 通过/失败/未运行 + 帧率 + 截图或日志）
1. 宽视场快速甩鼠标 90°，镜头跟到位，停手后不漂、不回弹；撞限位时右下 GIMBAL 变琥珀。
2. 点跟踪横穿的载具/生物：30/60/144 FPS 下画面连续无 10 Hz 跳动；目标被烟遮挡时跟踪框不贴在烟后的真实目标上（只停在记忆点）。
3. 跟踪船：船体转向时跟踪框稳定。
4. 滚轮一格一档，5 档都能到；Shift+滚轮仍切挂架；不同玩家 FOV（70/90/110）下吊舱视场一致。
5. F 在 搜索/跟踪/记忆 各状态的切换行为；G 仍能解锁；锁定空地为 AREA。
6. N 循环三态；黑热切换无闪烁；关光影/开 Oculus 光影各一遍，记录热像是否正常、帧时间变化。
7. 热像观感：人物/载具有明暗不是剪纸；天空最暗（白热）；墙后热源无光晕透出。
8. X 切换完整显示；精简模式屏幕中央无多余面板。

## 部署
- 未部署。构建通过后按环境说明三包同 jar，双端全退再进；无需重新入库。
