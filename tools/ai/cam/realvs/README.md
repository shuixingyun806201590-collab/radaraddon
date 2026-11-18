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
