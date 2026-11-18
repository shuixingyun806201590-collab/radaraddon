# CAM-1 容器真客户端（TK-017）

- 原始场景 `-Dcam.test=rock`（`build_cam.sh.txt`，替身 `stubs/`）：录像 `video/cam1-rock.mp4`，结论见卡 §6.2。
- 11-18 补录（用户要求，整合会话转达）：`-Dcam.test=shake|size|wall|exit`，构建 `build_cam2.sh.txt`，一次录四段 `run_cam1v.sh.txt`。
  - 底座：PA-2 测试台模组（`tools/ai/para/realvs/pa2/`）+ `client/vehcam`、分离镜头路径与 VS mixin + `stubs/` + 本目录驱动（去 `.txt` 放进 `selftest/`）。
  - 替身车轮 `camtest_wheel` 加了煤块贴图（`resources/`），并挪到车尾，不挡第一人称。
  - 测试账号 `Tester`，隐藏 HUD，画面里不出现玩家名。
  - 字幕由驱动的 `CAP` 行给出（`mkvideo.py`）；压到 CRF 30，每段 ≤ 1.7 MB。
- `CamShakeDemo`（只在测试台）：测试台没有履带，`TrackDriveFx.camera` 的路面抖动在这里重放，两半段用同一路面输入（rough 2.0，旧公式到顶）。
  - 旧：CAM-1（`d53e3a411`）之前的公式原文，≤ 1.2°、7.5 Hz。
  - 新：生产代码 `VehicleCamRules.roadBump` / `roadShake`，≤ 0.25°、2.6 Hz。
  - 车身晃动（VS 让座位镜头随车身转）两半段相同。

## CAM-1b 残余抖动（11-18，卡 `docs/ai/tasks/2026-11-18-cam1b-chase-steady.md`）
- 量：`-Dcam.test=jitter` 九段 J1–J9，每段 8 s。
  - J1 停车；J2 停车越野晃；J3 3 m/s 越野；J4 10 m/s 越野；J5 10 m/s 平路；J6 10 m/s 越野 + 车头摆；
  - J7 贴地擦碎石；J8 包围盒变；J9 起步 / 刹车。
  - 探针 `CamJitterProbe` 每帧写游戏目录下的 `cam-jitter.csv`。
- 分析：`python tools/ai/cam/cam_jitter.py cam-jitter.csv`（各分量的抖 RMS、主频、与 partial tick 的相关）；加 `--accept` 出卡上验收用的数。
- 修复前后用同一测试台：`build_cam2.sh.txt` 默认编整合线的 `client/vehcam`，设 `VEHCAM=<本分支检出>` 就编本分支的。
- 并排对比录像：`sidebyside.py.txt` 按两次运行的驱动字幕切出 J4、J7，左右拼接，得到 `video/cam1b-chase-before-after.mp4`。
- 修复后重录的三段第三人称：`video/cam1b-size.mp4`、`video/cam1b-wall.mp4`、`video/cam1b-exit.mp4`（`run_cam1v.sh.txt size wall exit`）。
- `CamRockInducer` 加了 `yawDeg`（J6 车头摆动）。
- 审查 8.4（11-18）：`-Dcam.test=events` 两段，探针同上。
  - J10：10 m/s 平路，客户端渲染线程人为卡 0.3 s、0.5 s（`CamTest.stallMs`，在 `CamJitterProbe` 的 RenderTick END 里 `sleep`）。
  - J11：10 m/s 平路后撞墙式急停（`CamRockInducer.gain` 40，一两个物理刻停住），再倒车 5 m/s 急停。
  - 分析 `python tools/ai/cam/cam_events.py cam-jitter.csv --accept`。修复前后各一遍用 `run_cam_events.sh.txt old new`，jar 由 `build_cam2.sh.txt` 加 `VEHCAM=` 分别编出，改名 `cam2-old.jar` / `cam2-new.jar`。
