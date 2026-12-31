# 远景步兵服装、持枪姿态与光照

- 适用 SoldierProxyRenderer、SoldierWardrobe 和 FarFxDepth，2026-12-31。证据见[任务卡](../../docs/ai/tasks/2026-12-31-soldier-proxy.md)。
- 原路径在 CPU 给纯色盒乘固定亮度曲线，缺少制服、武器和光图。旧版持枪骨架与 dress_far 的节点不匹配，drawDressed 会返回 false。复用近景的 LOW_READY，静态合并上下身、蹲姿或髋部放平，每种姿态缓存两层网格，重载时释放。
- 客户端判断列是否存在用 getChunkSource().hasChunk，不能依赖 ClientLevel.hasChunk。已加载列读眼位光照，未加载列按维度使用露天光图坐标。在 Sampler2 取当前帧光图，不再乘一次昼夜因子。地形占 Sampler1，不能再绑受击叠加层。
- 主视角 AFTER_ENTITIES 早于水面发布最终深度。取当帧不透明地形附件和相应投影面，独立地形深度比较仍以未截断的 clip.w 为准。嵌套视角不复用主镜头深度。
- 试验要同时核对真实追踪、缓存和实际光图。首轮测试点两名近处士兵都采到零天光，不能用作露天对照。换到无遮挡露天，保证近、远光图坐标一致，再比较昼昏同角度截图。遮挡另测实墙和独立深度开关。
