# HUD 挂架实时弹药与分组（2026-12-12）

- 固定 VS 船上干扰弹清单正常，但 fire→MunitionLoad.canFire→slotAt 的通用 beOf 为避免旧版同步加载而跳过船坞。Countermeasure 分类依赖真实 BE，缺 BE 即计零，故与飞行速度无关。
- 修补限于 slotAt 的已加载固定干扰弹，复用 ExistingBlockEntities.get，与中型火箭巢既有回退一致；不能恢复全表扫描或同步加载，不改弹药库存/发射 CD。
- 四联 HUD 原先把地址和 rail 加入分组键，同型弹必然拆行。展示按种类与用户呼号合并，发射仍携带地址+rail+expectedKind。新快照选中管为空时转同组下一枚实弹，不能误转其他弹种。
- 证据：tools/ai/test_hud_combat_1212.py 的生产方法执行 18/18；--baseline 的旧源码 8 项失败，覆盖弹药、分组与连续选管。HMS 与相机分别有专项检查。
- 游戏验收仍待执行；没有把源码反例当成真实游戏全部通过。曾尝试把 AirborneRackFirePacket 直读提到扫描之前，但旧版已有扫描后回退，不能解释根因，该修改已撤销。

## 旋风 APU-6 首发后丢架、余弹和照射源（2026-12-26）

- 若第一发后直接变空挂架，先查 `FleetLauncherBlockEntity.advance` 提交后的换块分支。原来的 mask 已经正确清一位，随后整架被替换。可再装的六管架保留到 0/6，刷 AMMO 后让挂架扫描缓存失效。发射后复核原吊舱归属时，不能再要求挂架有弹，否则漏掉最后的 0/6。
- `isLaserCapable` 的 cruise 排除要放在旋风弹种识别之后。T 视角还需检查真正入场的投射物。零延时挂架也会经历序列化，恢复旧观察状态与新发射不同。先绑定实际实体、固定照射源，再确认生成并扣弹。不能只改类名判断或对已由 EO 接管的弹调用会提前返回的 `tagFromPod`。
- `test_vikhr_magazine.py --baseline 01f5e629b` 第一次发射后得到普通架。修后固定和移动架逐发、拒发、装回通过。`test_eo_weapons.py`、桥接及联合测试覆盖原照射源、首帧、同名异源、失照和末发同步。见[任务卡](../../docs/ai/tasks/2026-12-26-vikhr.md)，游戏内待验。
