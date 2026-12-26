# 短 T 退出与光电回执

2026-12-26，适用于海猴鼠标飞行的短 T 观察相机。客户端生产类与边界替身验证，实机待验。见[任务卡](../../docs/ai/tasks/2026-12-26-flight-optics.md)。

- 过去 FlightPhotoView.routeKey 每次短 T 退出都 stopFlightFollow，导致丢失原挂架会话。旧视频方案的强制关闭规则仅适用于旧模式。保留有效跟踪时应隐藏画面、停止候选扫描和手动送向，复用原 UUID。未确认的捕获不能充当已锁。
- CraftClient 的飞行方向和观察方向已分离，取主画面眼位和方向。临时嵌套相机、阴影 pass 或过期眼位不能作为采样依据。
- AIM_WORLD 更新期望方向，服务端下一 tick 才转动。紧接着同 tick 发 TRACK 可能量到旧点。按序号及后续量测等待光轴对齐，回包再核对目标身份。MEMORY 不读实时船体和实体，改用最后估计。
- 同坐标也可能已换 nonce。取消原生 ENTER 后的迟到授权必须限于原世界和原船，单独释放，不能 end 新会话。T、F、L、G 的共享键只在归属当前视图时消费，保留后台飞控和发动机。
- 复核用 test_flight_photo_source.py 的迟到授权、下座和换会话，以及 test_flight_photo_optics.py 的错目标、旧 ACK、丢失、后台无扫描和手动清理。客户端冻结或网络断开时仍以服务端设备的权限和超时为准。

## 12 月 26 日终版补充

- [终版任务卡](../../docs/ai/tasks/2026-12-26-flight-tv.md)。EoStationRuntime.send 里委托源的 laser 与 selectedSource 来自物理吊舱，未固定时的 aim 可能仍是挂架瞄点。只读这一点会使近处遮挡的落点错误。用实际设备 UUID 关联已有 EoPosePacket，拒绝旧姿态和其他源，优先 laserHold。不要从挂架位置假造激光。主摄像机可能被视频捕获复用，要额外排除 feedCapturing。
- 机位、HUD 与会话共用同机选择，重选挂架前先处理取消键。用 test_flight_photo_beam 验两型吊舱、偏移和乱序，用 test_flight_photo_optics 验同刻 G 与换架。空间索引射线的横向限制不能直接套到远处已识别框，仍需在准星接近后复查可见性和服务端命中。
