## SCOPE-M1 轮（11-18 下午，feat/scope-m1 e21471c1）
- 编译清单 = 上面的 P3S 清单 + `scripts/m1list.txt`（真类：ModernScopeEye / ScopeAloneRules / ScopeAloneGuard / ScopeKeySwallow /
  ModernCannonScopeOps / CannonScope1Block / ModernCannonScopeBlockEntity / 现代炮镜 5 个包 / CannonScopeGps(+Hold) / ModernCannonScopeLase /
  CannonScopeClientController / CannonScopeHudRenderer / PeriscopeCameraEntity / SensorDisplayWrench / LaserPodFlirEffects / WorldOpticPass /
  WorldRenderState / ShaderPipelineCompat / PackEmissive / client/thermal/* / thermal/* / MixinGameRendererThermal）。
- 替身 `benchsrc/m1stub`（副本在 `drivers/stub-*.txt`）：IffRegistry、guidance/LaserIllumination*、rcws/RcwsStation*（Opener 计数）、CannonScopeShapes
  （无 RackVisualShift）、CannonScopeBlockEntity（worldPos 照抄）、GunnerSeatOps、client/display/* 与几个控制器（恒 false）、MitlFpv/NV/Norden、
  EoClientSession、WorldOptics（只做热像那一步）、ClientPacketHooks（现代炮镜 3 个钩子照抄）、CampaignIntel。
  改过的旧替身：RadarAddonMod（注册 cannonscope_1/2、BE 类型 cannonscope、periscope_camera）、主通道（加 5 个现代炮镜包；记录每包在哪个 game time 处理）、
  VS2ReflectionHelper（getShipId 等）、ExistingBlockEntities（forEach / sensorAt）、BenchGunBackend（heldMount、aim(..., velMps, tick)）、
  CrewP3SScope（`-Dcrew.p3s.timeout`）。
- 构建时的台上补丁：`CrewM1Hud.COOL_TICKS` 包内可见，`client/LaserPodFlirEffects:67` 跨包读 → 构建复制一份改 public（`NOPATCH=1` 复现 error）。
- 构建：`M1THERM=1 EXTRA="$(cat scripts/m1list.txt | tr '\n' ' ')" M1STUB="$B/benchsrc/m1stub $B/benchsrc/m1test" bash scripts/build_p3s.sh`
- 运行：`JVM_EXTRA="-Dcrew.p3s=m1 -Dcrew.m1=run -Dcrew.p3s.timeout=9000" TIMEOUT=900 bash run_xkey.sh testmods/m1.jar dl/cbc/createbigcannons-5.8.2-mc.1.20.1-forge.jar`（约 3 分钟）；
  摘录 `python3 -I scripts/m1excerpt.py game/logs/latest.log build/m1-excerpt.txt`；热像 ROI `scripts/roi.py`，分划稳定 `scripts/reticle.py`。
- 坑：射线只测它穿过的格子，栅栏 1.5 高的碰撞箱上半格测不到 → 多回波要把线压在栅栏自己那格顶下 0.03；ScopeAloneGuard 每人每 100 刻只记一行，
  释放占用时 forget 会清掉计数 → 驱动在每组伪造包前等 100 刻；台上客户端走远会自动 exit（真客户端行为），伪造“占着走远”要先本地 cleanupLocal；
  CannonScopeClientController / CannonScopeHudRenderer / LaserPodFlirEffects 要手动注册到 Forge 总线（真模组在 ClientSetup / 吊舱控制器里注册）。
- 第六轮（d2496cd4）：COOL_TICKS 已 public，`NOPATCH=1` 0 error，构建不再需要台上补丁；jar 为 testmods/m1np.jar。M1 场景 RESULT PASS；同 jar 的 P3S 回归 42/0 PASS。
  ROI 日志同时打出事件投影与 RenderSystem 投影的 fovY（均 23.33 = 70/3，已含 3× 倍率）；牛的身体朝向改成正对镜头（setYBodyRot），模型才填满包围盒。
