# 已武装水雷接触检测续修

- 执行/构建负责人：GPT；状态：实现，独立审查未执行，游戏待验。
- 来源：用户报告投放尚未结束时碰船，此后所有水雷不炸；右键确认已武装。
- 基线/分支：feat/naval-weapons-integration@628c7270；源码提交见发布记录。
- 交付：仅GitHub，不部署、不启动游戏/测试套件；继承用户明确限制。
- 技术卡：此前索引无命中，新建[TK-003](../../../工作经验/tech/TK-003-mine-contact.md)。
- 范围：fleet/NavalMineEntity与新增顶层NavalMineContact；不改他人VS查船、破坏、武装时间、伤害和投放动画。

## 已证事实与不变量
运行jar内commit=b8e19b494c53，之前已发布轨道修复628c7270尚未安装。日志7338–7486行有此前power=8爆炸，没有本次水雷异常或爆炸取消的直接证据。
旧检测在move后每4tick发26条射线；射线不覆盖体积，而且粗筛拿到船之后仍重复ID查询。已武装并持续存在说明不能仅归因于等待武装或spent。
必须保持真实碰撞形状确认、已加载数据、不绕过正常武装/爆炸授权、各实体独立状态。未证实的全局失效原因保留为未知，不填写根治。

## 实现
- 触发式水雷移动前逐tick检查，防止碰撞分离后错失检测；MK62仍每4tick检查。
- 直接从候选船得到当前模拟坐标变换，触发球对附近真实VoxelShape最近点检测。含旋转/缩放，不以空AABB起爆；每次最多8192个已加载体素，缺块/无变换/超工作量返回未知并下次重试。
- 未武装接触不新增锁定标记；继承原武装计时和一次起爆逻辑。不改已获得肯定反馈的下落/浮力。
- 空手右键仅附加服务端诊断日志，玩家原状态提示保留。没有新增存档键/同步字段/网络消息；fleet仍10、主通道不变。

## 验收与未知
- 待游戏：早碰撞后武装/正常接触、薄壳擦边、两艘船/多颗雷、空AABB不触发、数据恢复、单人与专服。
- 用户曾明确不用测试：不运行自动化与游戏，不填回归或独立审查通过。
- 单纯修改漏判算法尚不能证明用户报告的全部后续水雷失效已消除；新版右键日志可继续收敛根因。
- 极端缩小船体导致局部体素量超过预算会返回unknown，不凭空授权爆炸，需实测关注。

## 发布记录
- 源码：feat/naval-weapons-integration@e1bc730b3695。
- 完整reobfJar --offline --init-script build/legacy-seal.init.gradle成功（1分36秒），包含compileJava、sealCores；沿用上轮隔离旧封存工具，无共享工具修改。
- jar为58955951字节，SHA-256 `8d24b5cc86fa3f172a1bc37410aff0c8cd4d5444d88982dfdf452a796262c975`；内嵌commit=e1bc730b3695、dirty=false，f/r/p.dat齐全，无Work.class，NavalMineContact.class在包内。
- 本地候选：D:/5-naval-integration/build/release-candidates/mine-contact-e1bc730b/early-warning-1.0.0.jar。
- git diff --check通过；文档检查仍仅报基线naval-model-integration.md超过3KiB，未扩大该文件。
- GitHub交付源码和诊断文档；未合整合线、未覆盖三包；无游戏/测试套件或独立审查通过结论。
