# 飞机音爆跟随凝结云

Codex 执行及自查，integrate-render-20261212，基线 9707f2de6，代码 991269fcdc43。
- SonicBoomClient 原来独立检查速度过线和历史航迹，音速附近抖动和超过云带时可能重复播放。现由 SonicVapourRenderer 和 SonicVapourState 记录实际提交批次，ImmediateMeshGuard 保留原接口并提供成功返回值。按上一 tick 的有效云提交触发，淡出不能触发。绘制成功不保证相机可见或无遮挡。
- SonicBoomTrack 按每架飞机锁定，保留 6 秒最短间隔，需连续 20 tick 低于 Mach 0.97 才可再次触发。SonicBoomFx 延迟到期时确认同一云仍在更新且未淡完。保留驾驶舱衰减、距离传播和独立飞越来源。未改音频素材、飞行速度、服务器或协议。
- test_sonic_boom.py 通过，含两分钟闪烁、短暂减速、完整减速、未提交、失效及消散。test_bomb_whistle_pcm.py 离线通过。build/boom-audio 以实际队列方法和替代播放端点核查本机、150 米、提前消散、无云四组，声音与震动次数均为 1/1/0/0。整包实机听感待验。
- reobfJar --offline 与 sealCores 通过，覆盖海猴并核对 SHA256 EC049ECB0055DDB524B127B3B1E7441D85ABC1B1FF51DEC359D8353295DB3ABA，旧包 E81CEC79 已备份到 D:/CodexBuilds/releases/sonic-991269fcd。重启客户端生效。
