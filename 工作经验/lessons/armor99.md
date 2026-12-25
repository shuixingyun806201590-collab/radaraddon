# 海猴 Forge 1.20.1 的激光塔和友车排队

- 识别边界。cbcmoreshells 0.3.7 的 dual_cannon、flak_cannon 基类直接继承 AbstractCannonProjectile。只查 CBC 大炮和机炮两类会漏来源记录，按整个模组名收取又会误计挂载炸弹、火箭和鱼雷。BeamPdAi 在塔内统一筛选并记录阵营，不修改全局追踪规则。BeamPdBlockEntity 每次扫描独立按 UUID 去重，原有目标、ECS 与普通搜索也须复核窗口，单改自主索敌会被其他入口绕开。窗口按 ServerLevel 和车体共享。
- 停车回传。GroundDriver 让车停车只清驾驶计时不够，GroundRouteFollower 原本仍会在 8 秒后报无进展。GroundNavBridge 传递 waitingForTraffic，导航和行军层暂停相应超时。等候不等同于 ESCAPE，避免放行后导航继续挂起。
- 回归。运行 tools/ai/test_beam_pd.py、test_beam_pd_salvo.py 与 test_ground_spacing99.py。分别覆盖跨索引重复、身份和视线、时窗边界、等车 30 秒及释放。物理台架的同层对手必须用同一地面高度，误设 y=0 会被高架过滤。上述为离线验证，实际玩家环境的外力碰撞未测。
