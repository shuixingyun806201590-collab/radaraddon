# BE-1 大诱导轮 / 大主动轮（新方块）

- 状态：`feat/track-bigend`（含 VV-1 / VV-2，叠在 `feat/reverse-brake` 上），未合整合线；编译通过（全源码 javac，改动文件 0 错），运行待验
- 来源：用户 11-10「做更大的履带主动轮和诱导轮，大概半径 0.75，不用做侧裙之类的，只需要悬挂和轮主体」；选「单独的端轮方块」「物理同重型履带」「主动轮玩家自定义，想放哪放哪」；追加「其实也不需要内侧的那个板子」
- 执行 / 审查：协调会话（Claude Opus 5.5）；用户「不需要太多审查 / 测试」→ 编译 + 关键回归
- 基线：`feat/track-vvss`
- 部署：不部署；合入后由 Grok 4.6 构建
- 不许碰：已有 Registry ID / NBT 键（只新增 ID `track_big_idler` / `track_big_sprocket` / 方块实体 `track_big_end`，不加 NBT 键、不加包）

## 1 结果
- 新方块 **大诱导轮 / 大主动轮**：放在重型履带排（任何样式）车头格正前方 / 车尾格正后方一格、同朝向同侧（放下时点在履带格上自动抄朝向 / 侧），
  那一头的端轮换成大轮（`TrackBlockEntity.bigCode`，每次现读世界里的方块，不存盘）。角色按方块：车头放大主动轮 = 前驱、车尾放大诱导轮。
- 尺寸（`TrackBigEnd`，art/track/bigend.py 同式）：节圆 21 齿 × 4 / 2π ≈ 13.37 px，轮缘 / 齿尖 ≈ 11.8 px ≈ 0.74 格；轮心在大轮方块中心（离端格中心 16 px，
  再加扳手 dz 往排外）、高 12.5 px（+ 扳手 dy）；端格的负重轮刚好让开（端格照画负重轮）、履带底比地面高 ≈ 5.6 px。
- 端轮参数按端可换（`TrackPose.endRho / endY / endDz0 / endIsIdler`、`geometry.end_*`、预览同式）：环带端圆、物理接地外形（`shoe` / `shoeCaps`）、
  端格画不画负重轮（`endRoad`）、越障高度、IL-1 交错轮位都按大轮算；大轮随端格减震上下，跟负重轮一起下移（TU-1 / VVSS 自带下移；`loopDy` 不加下移）。
- 画法：不画静态方块模型，只有轮子 + 不转的轮毂座 + 曲柄（端轮座在轮心下 6 px，随 dy / dz / 下移挪，曲柄只随减震伸缩）+ 端轮座。
  大主动轮 = 双片 21 齿齿盘；大诱导轮 = 双片钢缘轮 + 6 根辐条。端格原来的小端轮 / 曲柄 / 撑臂不画。
- 装上大端轮的排强制拆侧裙（大轮高过挡泥板；扳手装侧裙回显 `radaraddon.track.skirt_big`）。
- 损伤：大轮不挨打（命中按端格算，端格没有小端轮时那一圈算负重轮 / 履带板）；CBC 不打坏（按 ID）。
- VV-2 VVSS 排：装了大端轮的端格（有负重轮）也参加成组 → 6 格一排 + 两头大端轮 = 谢尔曼式三组 VVSS。

## 2 文件
`TrackBigEnd`（新）/ `TrackBigEndBlock`（新）/ `TrackBigEndBlockEntity`（新）/ `client/TrackBigEndRenderer`、`TrackBigEndGeoModel`（新）/ `TrackPose`（端轮参数按端）/
`TrackLoop`（端圆按 code）/ `TrackBlockEntity`（`bigCode`、接地外形 / 环带 / 块数带 code）/ `TrackDamage.part` / `TrackAdjust`（侧裙）/ `TrackBones`（端格）/
`client/TrackRenderer` / `RadarAddonMod` / `ClientSetup` / `MixinPartialBlockDamageManager` / 语言；`art/track/{geometry,bigend,build,animcheck}.py`、`preview/template.html`。

## 3 验证 / 已知
- `animcheck.py --be`：3 / 4 / 6 格 × 两头大 / 小端轮组合 × 扳手偏移 × 减震 × 相位 × 左右 × 液气 × 普通 / VVSS，0 穿模 0 闪烁（允许：大轮轮轴插进轮毂座、曲柄根部在端轮座里）；
  `mount_sweep` 端格挂大端轮（含 VVSS 端格参加成组）两臂远端离轮轴 0.000 px。
- 大端轮几何常数 / 配对函数放在 `TrackPose`（`BIG_*`、`pairMate`；离线测试只编译 TrackPose 一族），`TrackBigEnd` / `TrackBogie.mate` 引用它。
- 回归：`test_track_assets`（Java = Python = JS 逐值 + 资源）、`test_track_loop_cache` 362/362、`test_track_wheel_debris` 233/233、`test_track_drop` 77/77（源码字面核对的几处改成带 opts / code 的新调用）；全源码 javac 0 新错；原有方块的物品图标逐字节不变。
- 那头小端轮早先被打掉（`endGone`）时装上大端轮 = 换了新端轮，清掉 `endGone`。
- 已知：端轮掉了（`TrackSlackEnd`）/ 断带甩出（`TrackUnwind` / `TrackChain`）那几版环带仍按小端轮算（大轮不挨打、不掉，只有断带时那段环带形状差一点）。
- 运行待验：放一排重型履带 + 两头大端轮，看大轮位置 / 转动 / 曲柄随减震、履带绕大轮、越障；拆掉大轮后恢复小端轮；VVSS 排装大端轮后三组成组。
