# BREAD-HMG-2 重机枪子弹：容器真游戏自测

借用炮塔容器台的环境（[turret/realgame](../../turret/realgame/README.md)「一次性准备」做完即可，`$RG` 同一个），另编一个小测试模组 `hmgtest.jar`：

- **真源码**：`BreadHmgBulletEntity/Rules/Fx`、`ModelBreadHmgBullet`、`BreadHmgBulletRenderer`、`CastingparticleParticle`、两种枪口火光粒子、`BreadHmgFire/Aim/Rules/Gun`、`HeavymachinegunBlockEntity`、`BreadHmgRenderer/Anim`、`BreadHmgSeatEntity`、`sfx/hit` 的枚举与 `HitSfxProbe/Rules`。
- **替身**（`build.sh.txt` 内联）：破坏服务（记录 `damageCell`，数值 ≥10 且立即时移除方块）、`HitSfxService`（记录）、网络（记录 `ScreenShakePacket`）、枪方块（只有 FACING，不上机不 tick）、`TurretFrames`（无炮塔）、VS 的 5 个辅助函数（直接调 VS API）、各注册表（真 ID）。
- 炮塔测试 jar 在跑时被移开、跑完放回。

```
RG=... bash tools/ai/bread/realgame/build.sh.txt
RG=... bash tools/ai/bread/realgame/run.sh.txt     # 约 1–2 分钟
```

结果：`$RG/game/hmg-test.log`（末行 `HMG_TEST done: N pass, M fail`）、`$RG/game/screenshots/hmg-*.png`。

场景：G 地面打木板/玻璃/石砖；E 打无 AI 铁傀儡；S 静止 VS 船上一块木板，先本船船号子弹、再船外子弹；慢速子弹平飞/斜上两张截图；真枪方块实体仰 30° 截图并用 `BreadHmgFire` 实发（红石模式扣弹、无震屏；上机模式震屏 0.12/2、子弹归射手）。

没覆盖（运行待验）：炮塔上的枪、行驶/倾斜的船、上机操作与按键、TAOV/整包里按名字认弹药的共享类、专用服、真实破坏服务。
