# EO-T1 吊舱测试补证：修回编译失败的测试，给客户端那一层加真断言

> 给执行者：只加测试和测试桩，**不改任何生产代码的行为**；发现生产代码问题写进第 6 段，不顺手修。每条新断言交付时都要演示"改坏生产代码它会失败"。

- 状态：**停测**（用户 2026-10-16："直接做完、不测试了"；不再收集实测证据）
- 来源：Fable 2026-10-15 吊舱工程完整度审查（口头，记录见第 2 段）；不属于 PL-001/PL-002 编号
- 执行：Claude Sonnet 5.5 / 中（云，纯测试）；允许替代：Grok 4.7
- 准入：能在检出根目录跑 `python3 tools/ai/test_eo_*.py`，本机有 JDK 17
- 审查：Claude Opus 5.5 / 高（不是执行会话）
- 基线：`integrate-20261014@b1008b4`｜分支名：`eo-t1-tests`
- 部署：不部署（不出 jar）
- 相关技术卡：已查，无
- 不许碰：`src/main/java` 下任何文件的行为（允许为可测性加 `public static` 纯函数包装，但原方法不动、不改调用）；协议号；其他测试的已有断言不得放宽或删除

## 1 目标
吊舱"已验证"目前只覆盖纯数学和服务端状态机；客户端那一层（提示音、偏好、LASE 计时、发世界方向、天顶）零断言，而且有一个测试已经在整合树上编译失败。本卡把失败的修回来，给客户端层补上能抓回归的断言。做完后整合包实测若出问题，能分清是哪一层坏的。

## 2 已证事实（`b1008b4`，2026-10-15 本地实跑）
- `tools/ai/test_eo_field_client.py` **编译失败 5 处**：`FieldClientProbe.java:89/95/96/97` 缺 `client.hmd` 包、`nestedFeedCapture()`、`lookRoll`。原因：生产的 `LaserPodClientController.onCameraAngles` 在 f19e887 之后引用了 `HudWorldProjector.setViewRoll`、`nestedFeedCapture()`、`lookRoll`，测试用字符串切片拼出的桩没跟上。卡上"17 项，含吊舱视场不随玩家 FOV"当前为 0 项。
- 其余通过数可复现：tgp_feel 383、gimbal 1323、station 41、client_session 18、views 16、camera 2429、weapons 72+4。但 tgp_feel 约 286 项是同一个循环的采样，gimbal 约 1301 项是随机采样；独立行为断言几十项量级。
- `EoTgpCues`、`EoTgpClientConfig`、`EoTrackFollow`、`EoTgpHud` 在 `tools/ai/test_eo*.py` 里**一次都没出现**。`EoClientSession.aimWorld`（客户端发世界方向/落点的决策）无测试调用，`test_eo_client_session.py` 里 `EoIntentPacket` 是桩。
- 断言盲点（变异实验证实改坏仍全过）：`test_eo_station.py:124-125` 落点转方向（落点方向恰好等于默认方向）；闸门射线 16→8、确认 2→3/4 tick、记忆 60→45/63 tick、视场档 5°→7°、天顶一侧 `EoViewRoll` 去掉绝对值。
- 工程问题：station / client_session / views / access / tracking / field_client 把 Windows 的 `C:/Program Files/BellSoft/LibericaJDK-17/bin/javac.exe` 写成了相对路径，Linux 跑不了；station / client_session / tracking 用 `from test_eo_environment import …`，`python3 -I` 下 `ModuleNotFoundError`。
- 服务端 `EoStationRuntime.intent` 同时接受旧的 `AIM`（机体角度）和新的 `AIM_WORLD`；哪个客户端路径还在发 `AIM` 没有记录。

## 3 设计（定死）
**A. 修回 `test_eo_field_client.py`**：桩补 `client.hmd.HudWorldProjector.setViewRoll`、`nestedFeedCapture()`、`lookRoll`，让 17 项回到可跑；"吊舱视场不随玩家 FOV"（`:49`，`wide.fov=110` 仍输出 17.5）必须是其中一条。
**B. 新建 `tools/ai/test_eo_tgp_client.py`**，照 `test_eo_tgp_feel.py` 的方式用 javac 编译**真实**客户端类（MC 类型用桩，`Minecraft`/`SoundManager`/`ModConfig` 用最小桩），断言：
1. `EoTgpCues`：IDLE→TRACKING 响一次；TRACKING 连续 10 tick 不再响；TRACKING→MEMORY 响一次低音；激光假→真、真→假各一次；`cues=false` 时全部静音。
2. `EoTgpClientConfig`：写入 fullHud/blackHot/slewSensMul/cues → 重新加载 → 值一致；默认值与卡 G2 一致；进舱应用函数读到的就是这些值。
3. `EoTgpHud.laserSeconds`（或等价纯函数）：`s.laser` 假→真起算，真持续 N 秒显示 N，真→假清零，再真从 0 起。
4. `EoClientSession.aimWorld`：有落点时包里带落点且动作是 `AIM_WORLD`；无落点时带世界角；拨杆时 mode 含 `AIM_SLEWING`，不拨杆不含；**任何路径不再发 `EoAction.AIM`**（若发现仍有路径发旧包，不改代码，写第 6 段并把该断言标"待生产修复"）。
5. `EoIntentPacket`/`EoStatePacket` 编解码往返：含落点/不含落点、含 GPS/不含 GPS、sources 0/32/33（33 应抛）各一次，字段逐一相等。
6. `EoTrackFollow`：fresh TRACKING 用插值目标位置；ACQUIRING/MEMORY 只缓动到服务端 aim，不贴目标实时位置。
**C. 把盲断言补成能抓回归的**（只改测试）：
- `test_eo_station.py`：落点改成与默认方向不同的点（例如 (100,20,30)）；加"闸门射线数 = 1+8×2"和"确认恰在第 2 tick 而非第 1 tick"；记忆断言改成第 59 tick 仍 MEMORY、第 61 tick LOST。
- `test_eo_gimbal.py`：随机扫描加入 pitch∈(-90,-89) 的天顶一侧；加一条天顶过顶 `maxTurn<.2`。
- `test_eo_tgp_feel.py`：视场档改成对固定期望数组 {40,20,10,5,3.5} 逐一相等，不再用生产数组校验自己。
**D. 工程**：javac 路径改成"环境变量 `RADAR_JAVAC` 优先，否则 `shutil.which('javac')`，否则回退原 Windows 路径"；三个 `from test_eo_…` 改成按脚本目录定位导入，让 `python3 -I` 能跑。只改这六个测试文件的启动部分，不动断言。
**明确不做**：不修生产代码（含第 2 段最后一条的旧 `AIM` 路径）；不动 thermal_gpu；不改任何已有断言的阈值。

## 4 验收（不许删改）
1. `python3 -I tools/ai/test_eo_field_client.py` 通过 ≥17 项，含视场不随玩家 FOV 那条；贴输出。
2. `python3 -I tools/ai/test_eo_tgp_client.py` 通过，B 段 1–6 每条至少一个断言；**每条演示**：在副本里改坏对应生产逻辑（音效重复触发 / 不保存偏好 / 计时不清零 / 发旧 `AIM` / 编码少写一个字段 / MEMORY 贴实时位置）→ 该断言失败，贴失败输出。
3. C 段三处：改坏后失败的演示各一条（落点转方向删分支、射线 16→8、确认 2→3、记忆 60→45、天顶去绝对值、5°→7°）。
4. 全部 `tools/ai/test_eo_*.py`（thermal_gpu 除外）在 Linux 用 `python3 -I` 和在 Windows 用原命令都能跑；通过数不低于第 2 段记录的值；已有断言一条未改。
5. `python tools/ai/workspace.py check` 无新增失败。
6. 第 6 段列出：仍在发旧 `AIM` 的客户端路径（文件:行），或"无"。

## 5 自检
- [ ] 已推送，提交号：
- [ ] 验收 1–5 输出；验收 2、3 的失败演示输出
- [ ] `git diff --stat` 只含 `tools/ai/` 下文件（若为可测性加了 `public static` 包装，列出并说明原方法未动）
- [ ] 未放宽/删除任何已有断言（`git diff` 里没有删除的 `check(`/`assert` 行）
- [ ] 与整合线冲突：`git merge-tree --write-tree origin/integrate-20261014 HEAD`

## 6 结果（执行者填）

## 7 风险与未知
- 客户端类可能直接引用 `Minecraft`/渲染类型，桩的工作量可能比预期大；超过半天就停下报告，改为只做 B-1/B-2/B-3/B-5 四条纯函数部分，其余写"待生产代码拆出纯函数"。
- 若 B-4 发现仍有路径发旧 `AIM`，那是生产问题，归 PL-002 R2 或吊舱返修卡，本卡只记录。
- 这些断言仍不是游戏内验证；整合包实测清单不变。

## 8 审查结论（审查者填）
