# 翼侧观察

Codex 实施并自查。integrate-render-20261212 从 1631ba9bd 经 637d001b1 到 7e2fe1aa6。仅客户端，不改网络协议和服务端。

驾驶员在鼠标飞行时短按原视角键切换右后上方观察，长按 1.5 秒沿用旧入口。HeadTrackRenderer 分派按键，FlightPhotoMotion 和 FlightPhotoView 管理时间、焦距和失焦清理，CraftClient 按机体尺寸偏移，CraftFlightHud 保留指向环。复用 EoCameraMath 滚轮累积和对数平滑、原界面文字与角标。FlightPhotoFrame 遮暗边缘，方框为构图辅助，全屏变焦 1 到 4 倍。无挂架关联、锁定或热成像改动。

tools/ai/FlightPhotoCheck.java 验证长短按边界、100 种轮询间隔、失焦复位、反向切换、滚轮及透视，均通过。离线 reobfJar 和 sealCores 成功，核验封装、注册、CRC、旧条目和部署哈希。516 个 campaign 类含 56 个道路类均未变。海猴已覆盖 410d4db32bc0415c1e0a340b8ef6f26362fcc93f578e1950ebd838fcebacf332。备份 D:/CodexBuilds/releases/flight-photo-7e2fe1aa6/previous-991269fcd-early-warning-0.1.7.0.jar。未启动游戏，待验不同机体的遮挡、手感及画框。
