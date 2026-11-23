# 伞兵说"没门"：运输机蓝图地板是半砖、机身没开口（PA-5，11-23）

- 症状：电台/命令空投，伞兵一直提示 `para.radaraddon.jump.door_no_door`，不起身。
- 证据：`tools/ai/para/check_pa5_transport_door.py` 把 jar 蓝图按 `HullSnapshot.code` 分格后跑真 `ParaDoors.pick`：`entries 0`、"no way out of the hull"。
- 根因：IL-76 外壳用 copycat 上半砖/倒置楼梯做舱地板 → 记 `H`（部分碰撞）；`ShipCells.floor` 只认整格 `#`（K5），舱内无可站格；机身也没有任何开口。
- 修：改蓝图（`fix_pa5_transport_blueprint.py`）：舱地板整格、左舷开侧门（门洞格本身是"舱内格"：要整格门槛+门楣；外侧格顶上到机顶不能有方块）、门旁加钢索支线（门槛到钢索 ≤4.5）。
- 不变量：伞降门＝舱内可站格 + 相邻格两格空、脚下无地板、头顶到机顶全空；侧门的"门洞"必须是舱内格，否则机身壁挡住 `clearBehind`。任何新运输蓝图先跑 `check_pa5_transport_door.py`。
- 无效试法：在机身壁上开到顶的竖槽当门（门后同一列是机身壁 → `NO_CLEARANCE`）；整条钢索降一格（破坏 PA-4 验收的舱长判定）。
- 运行待验（容器无 TAOV/copycats）。
