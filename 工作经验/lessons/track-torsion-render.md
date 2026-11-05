# 履带扭杆画面：臂对准画出来的轮轴、枢轴在安装板上（M1）

- 状态：离线几何 / 三份同式已过；游戏待验
- 适用范围：`client.TrackRenderer.preRender`、`vehicle.wheel.TrackBones / TrackPose`、`art/track/geometry.py render_pose`、预览；2026-10-30
- 检索词：扭杆 摆臂 曲柄 撑臂 悬空 断轴 打坏 歪 对不上 安装板 枢轴 支柱
- 来源：[TR-6 卡 M1](../../docs/ai/tasks/2026-10-29-tracks-tr6.md)

## 事实与根因
- 渲染器在 TrackPose 把臂对准轮心之后才改轮子骨骼（打坏负重轮挪到履带上、打坏轮子绕轮心歪），臂没重新对准：
  负重轮打坏臂端在轮轴下 轻 1.68 / 重 2.24 px（加歪 2.50 / 3.27），诱导轮打坏歪后曲柄 0.89 / 1.11、撑臂 1.47 / 1.69 px。
- 重型 armDy −3：端头 −2.2..0.2 px 挂在安装板下面，液气 0 又不画支柱。诱导轮座随 dz / dy 出板（马克外形十几 px 在半空）。
- 端轮掉了的断轴本来对得上（0 px）。内侧轮片离扭杆臂只有 0.1 px：绕轮心的刚体歪总有半边往里，固定外倾 / 前束切臂 0.5–1.3 px。

## 修复与反例
- 有效：纯 Java `TrackBones` 算全部骨骼（含覆盖），渲染器照搬；臂对准画出来的轮轴接点；Python / JS 同式逐值核对。
- 有效：两型 armDy −0.3；诱导轮座夹在安装板面里，出板时曲柄从板边拉长（同撑臂）。
- 有效：打坏的轮子绕沿臂方向的轴歪 0.22 rad（上沿往外，ZYX 分解，Δ 并进滚转相位）+ 顺轴外滑 0.2 px。
- 无效：按臂在哪头翻前束 / 外倾符号（过枢轴高时跳变，仍切 0.1 px）。
- 未修：马克外形端格负重轮打坏，斜段拉直扫过枢轴（环带缺格形状 0.4 px）；甩带后打坏负重轮照全伸陷地 1.7 / 2.2 px。

## 验证
`art/track/animcheck.py`（mount_sweep + 损伤格穿模）、`tools/ai/test_track_assets.py`（生产 TrackBones 逐值 + 模型几何 ≤ 0.5 px、JS 同式）。

## 定位
`TrackBones.of/tilt/joint`、`TrackPose.seatZ/seatY/armDy`、`geometry.render_pose/dead_tilt`、`animcheck.Mount/mount_cases`。
