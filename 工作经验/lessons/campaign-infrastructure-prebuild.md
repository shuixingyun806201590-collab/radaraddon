# 公路/城市提前施工

2026-12-12；关键词：未探索道路、FULL、非ticking、城市池塘依赖、MSPT。

## 2026-12-12 实际基础设施预建
道路的逻辑图/验证不等于方块已铺：RoadBuilder 原 getChunkNow 门槛使其等待玩家。新增 CampaignConstruction 将实际施工需求与DH观察需求分离，单个物理FULL请求、有限施工片、完成即释放；城市及池塘依赖同任务但独立租户，防止排队互等。异步请求取消不归还仍运行的MC许可；半径0避免ticking。截止只在协作点检查，不能称硬1ms或零FPS成本。未落位可能迁移的节点不可跳过稳定性门槛。参见 [任务与验证](../../docs/ai/tasks/2026-12-12-infrastructure-prebuild.md)。

验证：22项准备服务/实际异步边界回归；城市370+14+18+214及无DH订阅路由；池塘86761项；reobf/seal已部署海猴D254C08A。真实Forge性能仍待验。

实证修正：池塘子租户必须与主施工片同组，分别释放共享块；逐块释放最后一块时必须清理family映射，300次循环抓到旧遗漏。暂停需同时挡住城市总入口的近城回退路径；显式undo保留。

测试环境：纯Java启动Forge库不会完成后续水/岩浆BlockState缓存烘焙，可能出现Fluid本身LAVA标签true、Blocks.LAVA流体标签false。旧源码对照同样失败；只在测试初始化state.initCache，不为测试改生产流体判定。
