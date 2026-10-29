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

## GV-4 扩展（`"ext": "gv4-tactics-1"`，由 `tools/ai/ground/GroundTacBench.java --replay=DIR` 写出）

格式-1 的全部字段原样保留（`v`、`routes`、`cand`、`platoon`、`events`），查看器不认识扩展字段时照旧能画。头部多 `"ext"` 与 `"targets"`，每帧多四个数组：

```json
{
  "format": "radaraddon-ground-nav-replay-1", "ext": "gv4-tactics-1",
  "targets": [{"id": 1, "kind": 0, "radius": 0.4, "height": 1.8, "exempt": false}],   // kind：0 步行 1 车辆 2 船 3 低空直升机
  "frames": [{
    "t": 0.0, "v": [...], "cand": [...],
    "tac": [[mode, "why", targetId, fire, firePosX, firePosZ, hullDown, "MODE"], ...],
      // 每车：mode = GroundMode 序号（0 IDLE 1 PATROL 2 MARCH 3 FOLLOW 4 CLOSE 5 ENGAGE 6 SCOOT 7 FLANK 8 HOLD 9 SEARCH）；
      // fire 1 = 本拍允许开火；firePos 为选定射击位（null = 无）；hullDown 1 = 该位车体掩蔽
    "tgt": [[id, x, z, y, vx, vz, kind, hits], ...],            // 当前在场的目标真值（y 为盒中心）
    "los": [[veh, targetId, losState, shared, trackX, trackZ], ...],   // 每车每条记忆：losState 0 未知 1 有视线 2 被遮挡；shared 1 = 排内共享来的
    "shells": [[veh, x, z, y], ...]                              // 飞行中的炮弹
  }],
  "events": [{"t": 3.2, "veh": 0, "what": "shot 298 m"}, ...]
}
```

- `events.what` 新增：`target <id>`、`firepos <r> m[ hull-down]`、`scoot <r> m`、`flank <r> m`、`search`、`search given up`、`march N waypoints`、`march done`、`mode <MODE>`、`shot <r> m[ NO-LOS]`、`hit target <id>`、`HIT FRIEND <veh>`、`track shot off`；导航事件前缀 `nav `。
- 画法建议：`tgt` 画目标盒（步行 0.8×1.8、车 7×3.5）；`tac.firePos` 画空心圆并与车连线，hullDown 时实心；`los` 为 2 的车–目标连线画虚线、1 画实线；`shells` 画小点。
- 样例：`replays/tac_platoon2_flank.json`（2 车包抄）、`replays/tac_hulldown.json`（山脊前车体掩蔽 + 换位）。
