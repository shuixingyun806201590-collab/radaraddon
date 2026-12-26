# T 视角运镜、取景和持续光学跟踪

- 执行、构建负责人为用户指定的本会话 Codex，审查由独立 Codex 交叉复核。来源为 12 月 26 日用户给定的 Gemini 三批施工方案。
- 源码提交以 integrate-hall07-20261226@c4bda093edfc 为基线，含 forest99、armor99、hall07。施工于 D:/CodexBuilds/radar-optics-1226 的 integrate-optics-20261226。开工现装 A2FE88F2，清单 100/100。
- 范围为 FlightPhoto*、CraftClient、HMD、RackSeekerTile 和 EO 客户端会话、按键入口及回归。TK-018、光电输入权和定点经验已查。保留光电协议、服务端观测权、原生独占视图、存档、DH 与补帧。

## 实施与验收

1. 低头 -25° 至 -45° 时机位锚定本机，避开机体与座椅，进出、鼠标及滚轮平滑。原 FlightPhotoView.position 以视线而非机体求偏移。
2. 亮云及地面交界无硬方框，宽画幅、渐进暗角、细准星、边角读数、按住进度条及旧版回退可用。
3. 主 HMD 中央线条降权，长按 1.5 秒仍进原全屏。
4. 短 T 复用已有光电会话，按帧读取镜头、限频送实际指向，非友方且可见的载具/实体吸附，地表可确认。只有服务器确认后显示 PT/AREA，纯相机不阻塞飞行。
5. 旧 routeKey 短 T 无条件关闭子会话。改为有效跟踪或标记留后台，有角标和投影，短 T 返回同一对象。失联只用最后观测，记忆结束退搜索。
6. 解除、离座、换世界、死亡、断线、超时和独占冲突清理。位置加会话号确认所有权，旧回包不能复活旧任务。

证据需分开说明生产类回归、封存检查和游戏实测。部署只对本次海猴目标，合线前后核对共享清单和安装哈希。

## 参数与操作

| 入口 | 默认值和行为 |
|---|---|
| 画面 | 2.0∶1，上下软边和四向轻渐变。宽屏已超过该比例时不裁高。按住 1.5 秒进原全屏。 |
| 镜头 | 机鼻外 1.25 格，右偏不超过 3 格，机腹净距 0.25–1.20 格。切换 420 ms，临界阻尼时间常数 55 ms。 |
| 输入 | 鼠标 45 ms、跟随 60 ms、对数缩放 110 ms，1–4 倍。滚转 12%，上限 6°，160 ms。连续划动 2.5° 可解除当前跟踪。 |
| 取景 | 混合量超过 0.2 后压低航向和俯仰梯至原亮度 15%，不抹去弹射告警。AGL 只查已加载高度，未知显示 --。 |
| 识别 | 2 tick 一次，半锥角 atan(tan(2°)/倍率)，横向不超过 60 格，3–5000 格。每次最多取 512 个实体、128 个空间索引船体和 3 个候选，最多 4 条世界射线。 |
| 会话 | 普通方向更新间隔 100 ms，确认时立即补发参考点。等服务器后续测量对齐，最多 32 tick，ACQ 最多 100 tick。连接或已确认会话连续静默 5 秒释放。 |
| 回退 | 客户端 JVM 参数加 `-Dradaraddon.legacyFlightPhoto=true` 后重启，恢复原机位、方框与挂架交互。移除参数恢复升级。 |

| 输入或事件 | 相机 | 跟踪和标记 |
|---|---|---|
| 短 T | 切入观察，鼠标不写飞控 | 优先已选本机光学挂架，其次关联或本机已加载吊舱。无设备、拒绝或超时保留自由相机。 |
| 扫过非友方目标 | 四角括号收拢 | 停留 8 tick 或 F 确认，等待服务端命中相同对象才显示 PT。空地须 F 确认 AREA。远景未加载或射线无地面命中不造点。 |
| L 再 F | 固定观察点 | 按现有真实吊舱规则固定，挂架不模拟发光。F 再按解除跟踪，G 完全释放光电，镜头保留。 |
| 短 T 返回 | 恢复飞控 | 已确认 PT、AREA、MEM 或已开启标记后台保持，角标和可见目标菱形随动。未成立的普通捕获撤销。再按 T 复用会话和倍率。 |
| 遮挡、销毁或超距 | 不跟读隐藏目标 | 服务端 MEMORY 时只用最后估计，最长 60 tick。LOST、连续失效或错误目标回搜索。后台 SRCH 角标 30 tick 后消失。 |
| G、换座、换机、失去挂架、死亡、换世界、断线、超时、独占镜头 | G 只结束光电，离座等重置相机 | 核对方块与 UUID 后释放，拒绝旧回包。I 可切换光电，螺旋桨同键时发动机优先。菜单与失焦只暂停输入。 |

## 文件与验证

- 9ddba0fc6 调整 FlightPhotoView、Motion、CraftClient、CraftFlightHud、FlightPhotoFrame、AirborneHmdHud、HmdSymbology，新增 FlightPhotoMount、Gimbal。
- a45ca7f32 增加 FlightPhotoPick、PickCone、Optics、Source、Tracker。接到 EoClientSession、EoTrackFollow、EoKeyLatch、RackSeekerTile、ClientPacketHooks、LaserPodClientController、HeadTrackRenderer 与飞行相机。ee9b61947115 接入后台保持、回看和提示。未改网络包、optical 10、服务端判断、存档、蓝图、附件或 DH。
- FlightPhotoCheck 含 100 种轮询间隔。FlightPhotoGimbalCheck 覆盖 30/60/144 Hz、缩放恢复、旧样式与解除。旧 c4bda093e 的切入 210 ms 混合量 0.5，未过 >0.85，本轮 0.898。
- FlightPhotoPickCheck 32 项，额外 22 个模拟场景。test_flight_photo_optics.py 38 项、test_flight_photo_source.py 43 项、test_eo_client_session.py 20 项、test_eo_camera.py 2429 项、test_eo_tracking.py 33 项均通过。使用真实控制器和计算类，世界、输入或网络为替身。独立交叉检查后补了同键冲突、迟到授权、挂架 X 入口、光轴对齐及旧回包保护。HUD 1414 组几何条件为公式复算。
- 仅离线验证。原机低头座椅、白云可读性、主 HMD 避让、高速跟踪、5 km 遮挡、换座和多人均需实机验证。未操作玩家存档。workspace.py check 提示之前已有的交接及经验索引超预算和历史链接问题，未改动他人条目。

## 合线与封存

已推送 integrate-optics-20261226@ee9b61947115，登记共享清单并通知 hall07、city54、guard-50。前两批分别以同一游戏基线独立编译改动类通过。验证用本机整合线 integrate-optics-check-20261226@998d4e6dc6ee 合入装甲 100 的 53960300b3f9，仅交接首行冲突，双方条目已保留。后者带 radionet 22，光电协议未变。

默认 768 MiB 堆构建抖动退出，离线改用 2048 MiB。首个封存候选的构建号为 unknown，已废弃。Gradle 子进程实际报 missing config value GIT_CONFIG_VALUE_0。仅离线构建进程设置 GIT_CONFIG_COUNT=0 后检查 Git 实际输出，未改生产构建脚本或包内标识。最终 reobfJar、sealCores、CRC、三核心、21 个改动类及装甲类检查通过，dirty=false。候选 0.1.7.0，SHA256 0448C8C84919E3655757D3F3DCA033A553D75E1337A59496DB142EAC3E1B6BDE，与海猴原包 A2FE88F2 及队列合查 103/103。

## 12 月 26 日海猴部署

用户追加要求立即覆盖。与 hall07 核实由本会话接手这轮覆盖，首个分层电台和远景 101 改动仍在开发。刷新远端并复核现装哈希、队列和进程后，08:57:46 原子替换大冒险海权论V2.3 海猴V1.0 下的 mods/early-warning-0.1.7.0.jar。实际安装构建 998d4e6dc6ee，121845354 字节，SHA256 与上文封存包完全相同。安装前含旧包 103/103，安装后清单 102/102，另查 HEAD 与安装包 103/103。读取已安装文件复核 CRC、构建标识、协议与封存通过。

原包 21a9e52dc8e7 备份至 `C:/Users/3k9s/CodexBuilds/haihou-backups/20261226-before-optics-21a9e52dc8e7-A2FE88F2.jar`，SHA256 `A2FE88F28512A078B1724CAB1E554D41D9462BD808F80E4C105335FC0931FA12`。已向 hall07、guard-50、city54 回填安装指纹。下一次由 hall07 合入本次安装提交并重查 --installed。仅覆盖海猴客户端，未改其他包、专服、存档或补帧附件。联机需双端同步本版，重启生效，无需重新入库。实机待验。
