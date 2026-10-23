# Create 传动：幽灵转速 / 虚空应力防护（复查 2026-10-23）

- 现象：世界与 VS 船上机械动力部件无源空转、显示虚空应力或过载、局部轴不转。
- 防护分层（`compat/create/`，mixin 一律反射调用，禁止硬引用）：
  - 出入库/蓝图贴放：`CreateKineticRedeploy` 剥 `Network/Source/Speed`（含 contraption 嵌套 NBT），读盘 `warnOfMovement`，部署后 1/8/20/40 tick 重接；`KineticPos` 写读比对坐标（Axiom #8700 做法）。
  - 船上：`clearIsolatedGhost` 每 8 tick 剪掉不在同船/不物理相连的旧 Source；`NoWifi` 只放行大齿轮对角、自定义连接、链传动；虚空桶在全船加载后清零；按物理连通拆误并网。
  - 传播环：`KineticPropagatorGuard` 只拦 A→…→A（栈里但非栈顶），合法"同一块再进"放行；入库捕获期间不传播。
- 10-23 根因修复：环防护取消时也压一个"没压"标记，取消那次 RETURN 不跑、标记永不弹，之后同 tick 每次退出错位，已退出块残留栈中，合法再进被当环拦掉 → 那段传动停在旧转速。改为取消时不记、退出只弹栈顶本块。`test_kinetic_propagator_guard.py` 含旧逻辑正对照。
- 其余同次修：幽灵检查在 mixin 内先错峰（不再每 tick 反射全世界转动块）；贴放标记改深度计数（嵌套不提前结束）。
- 无效/危险试法：在传播中取消 `handleRemoved/propagateMissingSource`（整服停转，曾回滚）；把"同一块再进"当环。
- 状态：替身测试通过，实机待验。
