# OBS-05 回放：服务器补录远处载具/导弹/干扰物、视角按钮、全屏

- 状态：待审（编译通过；回归通过；游戏待验）
- 来源：用户 2026-10-27 实测 GPT 回放（OBS-03/04）：“有些载具有时候会消失一段……UI 会消失”“导弹轨迹非常短，离人远了就没了”“还是有部分地图是缺的”“还能显示干扰物就更好了”；本会话：“那些视角按钮根本没有用”“加一个全屏看回放的功能”“看他代码有没有什么bug”。
- 执行：Claude Opus（本会话）；审查：GPT 或 Fable（不是本会话）。
- 基线：`origin/fix/replay-recording-map-20261027@4446d3f9`（已含 `integrate-20261014@2fe5560f`）｜分支：`fix/replay-claude`，合入 `integrate-20261014`。
- 部署：本卡不部署；合并整合线后由 Grok 4.6 部署。**观战通道协议 2→3，双端须同 jar。**
- 前卡：[OBS-03](2026-10-27-replay-polish.md)、[OBS-04](2026-10-27-replay-recording-map.md)；经验：[服务器补录](../../../工作经验/lessons/replay-server-feed.md)。
- 不许碰：录像文件格式（仍 v4）、主通道、存档键、注册 ID、弹药/物理。

## 1 目标与玩家可见结果
观战录像时，远处（客户端未加载）的载具、导弹和热诱饵/箔条也录进去；回放里载具不再整段消失，导弹轨迹不因离观察者远而截断。战术视图 1–7 号机位相对所选载具，各不相同。Z 键或“全屏 Z”按钮全屏看回放，Esc/Z 退出。“干扰 开/关”单独显示或隐藏干扰物。

## 2 已证事实（审查 GPT 代码发现的问题）
1. **远处载具/导弹缺失**：`ReplayRecorder` 只读客户端（`VsPhysics.loadedShipById` 和 `world.entitiesForRendering()`）。VS 船和实体跟踪只到几百格，所以远处载具“消失一段”，导弹离人远了轨迹就断。
2. **干扰物录不到**：热诱饵/箔条是服务端 `DecoyCloudIndex` 里的 `DecoySim`，没有实体，客户端永远看不到。
3. **视角按钮无效**：旧战术相机为 `heading=orbit+yawOffset`，是世界固定方位，不跟载具朝向。2/5、3/6 的 yawOffset 相同，俯仰都是 25°，所以画面一模一样；1/4/2/3 也只是绕世界转，和载具的“尾后/机翼”无关。
4. **UI 整片消失**：`seek` 会清空 `lastSelected`。如果所选载具在该时刻没有样本，旧绘制条件 `lastSelected!=null||freeCamera.active()` 不成立，整张画面都不画。
5. **容量上限提前结束录像**：同屏载具 >128、弹药 >256、种类、实体扫描预算任一超限都会 `finish(...)` 结束整段录像。这和 OBS-04 的“录几秒就停”同类。
6. 远船外观采样会占用光标，并把它的格子记成“未加载”（几何必须由本机已加载的块提供）。
7. 地图缺块：后台测绘只围绕玩家，远处被录下的载具周围没有底图。

## 3 设计（已实现）
- **服务器补录（新，顶层类）**：
  - `observer/ObserverFeedServer`：ServerTick END，每 2 tick（10 Hz，与录像同频）给每个“录像中”的观战者发一次 `ObserverFeedPacket`。内容：
    - 本维度已加载船，8192 格内最近的 128 艘：船坞 AABB、AABB 中心的世界坐标、三根局部轴的世界方向，与客户端录像算法同一基准；
    - 观战期间登记的发射弹药（`ObserverServer.launchedIn`，`ChaseableMunitions`），包括 UUID、类型 id、位置和速度；
    - 干扰物，最近的 128 个，kind 为 `radaraddon:decoy_flare|chaff|both`。
  - 只读不改世界，不加载区块。
  - `ObserverFeedShip`、`ObserverFeedShot`、`ObserverFeedOrder` 是 record 或顶层比较器。
- **协议**：观战通道 `radaraddon:observer_v1` VERSION 2→3：
  - 新包 id 2 `ObserverFeedPacket`（S→C）：船 ≤128、弹 ≤256、kind 调色板 ≤64；先校验数量再分配；尾字节和索引越界都报 DecoderException；
  - 请求新增 `RECORD_ON=6`、`RECORD_OFF=7`（shipId 必须为 0）。它们只改已有会话的 `recordFeed` 标志，不新开会话，不经过限频（和 STOP 一样）。
  - 主通道不变。
- **客户端**：
  - `ObserverController`：开始录像时清空 Feed 并发 RECORD_ON，每秒随心跳重发；停止或异常结束时发 OFF。`acceptFeed` 存入 `ReplayFeed`，1.5 s 无新包视为过期。
  - `ReplayRecorder`：
    - 本机已加载的船仍用自己的渲染姿态。否则用 Feed：首次见到时用 Feed 的 AABB 建 body，之后每帧把 Feed 中心沿船自身轴移到冻结锚点（`p=c+ax*dx+ay*dy+az*dz`），所以船坞框变大也不漂。
    - 弹药先取客户端，再合并 Feed 的同 UUID（客户端优先）；速度不可信时置 0。
    - 名单或各种上限超出时，裁掉多余部分，不再结束录像。
    - 远船外观等它进入本机加载范围再采。
    - 每帧把载具坐标交给 `WorldMapSurveyFocus`。
  - `WorldMapEngine`：后台测绘槽隔次以录到的载具为中心（轮转），否则以玩家为中心。
  - `ReplayScreen`：
    - 战术 1–7 号机位用 `ReplayTacticalView`（纯函数，相对载具朝向 F、左 L=(fz,−fx)）：1 尾后、2/3 左/右翼后下方、4 正前、5/6 左/右正侧、7 尾后高俯视（机头朝屏幕上方）；8 号环绕保持世界自由环绕。
    - seek 到无样本时刻，用 ±600 帧内最近的已录姿态取景，绘制条件放宽为“有任何载具”。
    - 全屏：只保留“退出全屏 Z”按钮和一行时钟，场景铺满。Z 切换；全屏时 Esc 先退出全屏。切换会清空输入，但按着的 Z/Esc 仍记为按下，长按的重复事件不会来回闪，也不会误关回放。
    - 干扰物：独立开关，用自己的颜色和图形（箔条为三轴星，热诱饵和复合为菱形），悬停显示中文名，不可点选追踪。
  - `ReplayTrailWindow`：干扰物轨迹 bodyId=`DECOY(-1)`，按类型着色。`ReplayChase.flying()` 跳过干扰物。
- **明确不做**：
  - 录像格式不变（干扰物就是 kind 不同的弹，旧版本能读，显示为普通弹）；
  - 远船外观不从服务器拉方块（大且涉及隐私），远船在本机从未加载时，战术视图画符号，模型视图画包围盒；
  - 不推定命中。

## 4 验收
- 4.1 补录包编解码/边界：`test_observer_network.py`（1542 项）——往返、调色板只写一次、所有截断、尾字节、128/256/64 上限及 +1 拒绝、重复 id、NaN/超宽/零轴、线上计数先校验、kind 越界、反转包围盒。
- 4.2 RECORD 标志：同上——ON 标记、重发不重复、无会话不开启、OFF 停止、结束会话即停；launchedIn 按维度。
- 4.3 录像合并：`test_observer_recorder.py`（171 项）——远船来自 Feed 成为 body，姿态/轴正确；船坞框变大时锚点沿船自身 x 轴移动（世界 −Z）；Feed 过期远船消失而录像不停；客户端同 UUID 优先；热诱饵 kind/速度；不可信速度置 0；干扰物熄灭记为消失而不是命中；远船外观诚实标“不完整”；测绘焦点；停止后清空；名单超 128 继续录制。
- 4.4 机位：`test_replay_tactical_view.py`（774 项，新）——东向载具 1 在西、4 在东、5 在北、6 在南，2/3 镜像；1–7 两两不同；任意朝向旋转不变；竖直和 NaN 朝向有兜底；源码核对屏幕使用该函数和同一相机公式。
- 4.5 全屏输入：`test_replay_screen_input.py`（39 项）——Z 进入全屏、重建控件、清掉移动；长按 Z 不闪；全屏 Esc 只退出全屏；退出后继续长按 Esc 不关回放；重新按 Esc 才关。
- 4.6 干扰轨迹：`test_observer_trail_fade.py`（108 项）——热诱饵/箔条/复合三种颜色、DECOY id；弹药仍为 0 号和橙色；标签。
- 4.7 回归：其余 observer/replay/GPS 测试全部通过（见第 6 段）。
- 4.8 旧代码反例：见第 6 段（变异演示）。
- 游戏内检查（交整合卡清单）：
  1. 双端同 jar，观战 → Ctrl+R 录 ≥30 s，期间远处（>500 格）有船和导弹交战并放干扰弹；
  2. 退出世界看回放：远船全程在，导弹轨迹到命中或消失为止，干扰物可见且可开关；
  3. 1–7 号机位在载具周围各不相同；Z/按钮全屏，Esc 退出；
  4. 录像 HUD 显示“服务器补录”；
  5. 服务端 TPS 无明显下降。

## 5 自检
- [x] 已推送：`fix/replay-claude` 并合入 `integrate-20261014`（提交号见第 6 段）
- [x] 编译通过：Forge 类路径整树 javac，本卡 21 个改动/新增文件 0 错误（其余错误是缺可选模组 jar 的基线错误）
- [x] 相关测试全跑并通过，数量见第 4、6 段
- [x] 回归测试在旧代码上失败（第 6 段）
- [x] 无吞异常：Feed 发送失败记 WARN 后跳过该玩家；静态 Feed 在开始、停止录像时清空，过期 1.5 s；测绘焦点停止时清空；服务端标志随会话移除
- [x] 协议：观战通道 2→3（新包 id 2、请求 6/7）；存档键、注册 ID、录像格式均未改
- [x] 无顶层类违规；新 tick、网络路径无新匿名类（`enqueueWork` 与按钮回调沿用现有写法）

## 6 结果
- 编译通过（Forge 类路径 javac，见第 5 段）；回归测试通过；**游戏未验**。
- 测试数：network 1542、recorder 171、tactical_view 774（新）、screen_input 39、trail_fade 108、replay_v3 1348、tactical_replay 60、map_layer 21、weapon_chase 4682+622、gps_engine 206，其余 observer/GPS 测试原数通过。全量 `tools/ai/test_*.py` 结果见下。
- 全量 `tools/ai/test_*.py` 285 个：67 个失败，全部在 10-26 基线失败清单内（ACM r2/r3、ds_*、build_identity 等，与本卡无关）。`test_munition_terrain` 在全量里失败一次（当时同机在跑变异演示），单独重跑 173 项通过。新增测试全部通过。
- 变异演示（在独立 worktree 里把行为改回旧代码，跑对应测试，11/11 按预期失败）：
  - 录像忽略 Feed → recorder「recorded far hull is posted to the GPS background survey」；
  - 名单超限结束录像 → 「a crowded roster keeps recording」；
  - 不合并 Feed 弹 → 「client round + far round + two decoys…: 1」；
  - 远船用框中心不移锚点 → 「grown shipyard box…」；
  - 世界固定机位 → tactical_view「1 tail…」；
  - 左右互换 → 「5 left side…」；
  - Z 切换不保留按键 → screen_input「holding Z… cannot flicker」；
  - 去掉全屏 Esc → 「Esc in fullscreen only leaves fullscreen」；
  - 干扰轨迹当弹药 → trail_fade「flare trail…」；
  - 忽略 RECORD_ON → network「RECORD_ON marks the session」；
  - 去掉尾字节检查 → 「trailing feed byte」。
- 提交：`e88ad009`（主体）、`059f797e`（服务端改用直接 shipToWorld），以及本卡结果提交；已合入 `integrate-20261014`（快进）。

## 7 风险与未知
- 补录带宽：满载一包约 33 KiB（128 船 + 256 弹），10 Hz，只发给正在录像的观战者（旁观/OP）。实际一般只有十几艘船、几十发弹。
- 远船在本机从未加载过时，回放没有方块外观（战术视图画符号，模型视图画包围盒）；进入加载范围后会补采。
- `LAUNCHES` 只登记有人观战期间发射的弹药；开始观战前已在飞的弹不补。
- 服务端用 `pointToWorld(..., true)`，即服务端船的物理 shipToWorld（服务端没有渲染变换），每点一次变换。它与客户端渲染姿态之间有一帧级插值差，同一船在补录和本机姿态之间切换时可能有小跳动。待实机看。

## 8 审查结论
（审查者填）
