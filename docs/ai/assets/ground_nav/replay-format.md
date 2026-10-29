# GV-2 回放 JSON 格式（给 GV-6 查看器）

由 `tools/ai/ground_nav/GroundNavHarness.java` 导出（`--replay=DIR [--frame=N]`，N = 每 N 个 AI tick 记一帧，默认 4 → 5 fps；排错时加 `--trace=车号:秒` 打印那一刻该车的位姿、路线头与每条局部候选）。`python tools/ai/test_ground_nav.py` 把 `hills_gentle`、`platoon_bridge` 两个样例复制到本目录 `replays/`。一个文件 = 一个场景，纯 JSON，坐标单位米（= 方块），`x` 向东、`z` 向南，航向 `h = atan2(dx, dz)`（弧度，0 = +z，π/2 = +x，与 `GroundNavMath` 一致）。

```json
{
  "format": "radaraddon-ground-nav-replay-1",
  "scenario": "hills_gentle",
  "dt": 0.25,                       // 帧间隔（秒）
  "vehicles": 1,
  "hull": {"length": 7.0, "width": 3.5},
  "map": {
    "x0": -64, "z0": -96, "w": 320, "h": 320,   // 地图左上角（最小 x/z）与尺寸（格）
    "classRows": ["1x320", "1x100 2x8 1x212", ...],   // 每行一串 "类别x游程"，类别见 GroundCell：0 未知 1 开阔 2 道路 3 软地 4 水 5 树 6 硬障碍 7 岩浆
    "heightRows": ["64x320", "64x12 65x3 ...", ...]   // 每行一串 "高度x游程"，高度四舍五入到 1/4 格；未加载列为 -1
  },
  "frames": [
    {
      "t": 0.0,
      "v": [[x, z, y, h, speed, mode, "why", intentSpeed, intentCurvature], ...],   // 每车一条；mode 0 停 1 驶 2 原地转；why 为意图原因串
      "routes": {"0": [[x, z, vCap], ...]},        // 只在该车路线变化的那一帧出现：路线折线与每点限速
      "cand": [[[x, z], ...], ...],                // 每车：局部层本次选中的轨迹采样（每 0.8 s 一点，最多 11 点）
      "platoon": {"lambda": 1.0, "cap": 8.4, "slots": [[x, z], ...]}   // 有编队时：展开度 λ、领车建议限速、各跟随者当前站位
    }
  ],
  "events": [{"t": 3.2, "veh": 0, "what": "route FOUND"}, ...]   // 规划完成 / 重规划原因 / 卡住 / 到达 / 失败
}
```

- `why` 取值：`idle`、`planning`、`route`、`seek`、`pivot`、`pivot-escape`、`escape`（卡住后倒车）、`reverse`、`yield`（给优先车让路）、`wait`、`blocked`（无可行轨迹）、`hold`、`arrived`、`failed`。
- 画法建议：先按 `classRows`/`heightRows` 画底图（高度做灰度，类别上色），再逐帧画车体矩形（长 7 宽 3.5，按 `h` 旋转）、路线折线、`cand` 点列、编队站位小圆。
- 文件体积：320×320 地图约 60 KB 底图 + 每车每帧约 60 B；`--frame=5` 时 60 s 场景约 150 KB。

## GV-6 查看器与扩展字段（可选；格式名不变，旧文件照读）
- 查看器 `tools/ai/ground_viewer/index.html`（双击离线开）；数据 `python tools/ai/ground_viewer/build.py` 打包成旁边的 `data.js`（真车闭环台 11 场景 + 本目录样例；`--nav-all` 加 GV-2 全部场景，`--from DIR` 加任意目录的 *.json）；也可在页面里「打开…」/ 拖入单个 JSON。
- 真车回放：`python tools/ai/test_ground_chain.py --replay=DIR`（`ChainReplay`，GV-3 T-72 + GV-1 + 履带物理；顶层多 `"source":"chain"`；`v` 的位姿已换回 GV-2 航向约定）。不加参数时闭环台行为与门不变。
- 帧级扩展，缺了不报错（查看器读到就画）：
  - `"drv"`：每车 `{"st": "IDLE|DRIVE|PIVOT|ARRIVED|ESCAPE|STUCK|NO_HEARTBEAT", "gear": 档, "att": 脱困次数, "roll"/"pitch": 度, "brake": 0..1}`（GV-1 驾驶员）。没有时状态由 `mode`/`why` 推。
  - **GV-4 预留** `"tac"`（别名 `gv4`/`combat`）：每车一个对象或 null：`target:[x,z]`（别名 `tgt`/`aim`）、`los: bool`（`sight`/`visible`）、`turret: 弧度`（与 `h` 同约定 atan2(dx,dz)；`turretH`/`turretHeading`）、`fire: bool|次数`（`fired`/`shot`）；其余键原样列在车辆详情。帧级 `"targets": [[x,z] | {x,z}, ...]` 画敌方目标。
  - `"fan"`：每车若干候选轨迹 `[[x,z],...]` 或 `{"pts":[[x,z],...], "ok":false}`（不可行画红）。没有时查看器按 GV-1 偏航极限推算示意扇面（标"DWA 扇面"，只画选中车）。
