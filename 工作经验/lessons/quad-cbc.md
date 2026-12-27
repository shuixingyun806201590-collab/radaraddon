# 四联装 CBC 炮架连片与拆架

海猴 2026-12-27，63b5a614fd87，Forge 单实例已验证。[任务与实测行号](../../docs/ai/tasks/2026-12-27-quad-cbc.md) · [构件快照](quad-moving-inventory.md)

- Create 的移动行为负责库存和渲染。CBC 通过 CannonContraptionProviderBlock 取得挂载结构，静态方块的邻格更新不会替它转发开火。沿用炮架的安装轴和锚点，先在真实世界检查整片六邻框架及区块，超过 256 拒装。用 addBlock 配合 startMoving 保留各格交互和移动行为。仅填 blocks 会漏掉后两项。
- 炮架走 onRedstoneUpdate 和 fireShot。TEL 会先广播通用载体，再对 CBC 乘客调用 fireShot，两个入口需分开。每架按实体实例去重，队列只保存局部地址和校验信息。每一发重读目标与姿态，原生接受后才清槽。不要把首发方向缓存到整轮，也不能让移动 BE 对局部坐标调用世界写入。
- 回归先用 test_quad_salvo.py 检查卸载、改目标、断道和复触发。实机用 TK-017 双层双列六节，验证接收开火当刻出弹、成功间隔 14 刻、随动、尾翼和半途拆架。烟尘可能遮住框架，须同时核对客户端零件数、发射实体和回填 NBT。多人和行驶中的嵌套船仍需单独验证。
