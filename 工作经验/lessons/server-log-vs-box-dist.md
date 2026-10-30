# 专用服日志：VS 混合盒 / DISTXFORM / 工业票

- 状态：替身过、编译与游戏待验（LOG-1，10-30）
- 适用：Forge 1.20.1、VS 2.3、TAOV；专用服
- 检索词：`Collision box is too big` `returning empty list` `DISTXFORM` `invalid dist DEDICATED_SERVER` `cannot strip out-of-bounds tickets`
- 来源：[LOG-1 卡](../../docs/ai/tasks/2026-10-30-log1-server-log-errors.md)

## 事实与根因
1. 坐在 VS 载具座椅上的玩家，实体坐标在**船坞**。把他交给任何"按玩家坐标算"的代码（TAOV 选靶）就会产生"一角船坞一角世界"的盒，VS 直接返回空表。
2. 只比两个角是否在船坞**不够**：船坞点 (-2.7e7, z=1.2e7) 与世界点组成的盒，最小角拿到船坞 X、最大角拿到船坞 Z，两角都"像船坞"。要加"任一水平轴跨度 ≥ 1e5"。
3. `distanceManager` 在 `ChunkMap` 上；`ServerChunkCache` 上按任何名字都找不到。用 `chunkMap.getDistanceManager()`。
4. DISTXFORM 被吞且成串（每条 ~3 ms）＝某处在重复尝试加载客户端类；通用 mixin 的目标类首次加载时 Mixin 重算栈帧是首要嫌疑（推断）。

## 修复与无效尝试
- `VsEntityQueryBox` 纯规则 + `VS2ReflectionHelper` 委托；战役 `nativeTargets` 只交世界坐标内的玩家。
- 不要降日志级别、吞 VS 异常或改外部 jar。

## 下次如何验证
`python tools/ai/test_log1_server_log.py`；专用服坐船被 AI 盯 5 分钟无混合盒；拿 VS 那条 ERROR 的 `at` 行定调用者，DISTXFORM 用 mixin DEBUG 看织入目标。

## 定位入口
`vs2/VsEntityQueryBox`、`campaign/CampaignBodies.nativeTargets`、`industry/IndustryOps.stripForeignTickets`
