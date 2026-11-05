# VS船体低伤害、不拆块与排队停止

2026-10-26；代码接缝回归通过，原存档游戏待验。[任务与证据](../../docs/ai/tasks/2026-10-26-vs-weapon-damage.md)。

## 已证与修法
- 船域sample韧性×0.2，Job按有效韧性认为打穿，CBC却重读原韧性。T19→有效T3.8，射流39认定穿透，CBC仍要求190。提交非kinetic船体爆炸时除0.2换回CBC单位；terrain/kinetic不倍率放大、absolute直接销毁不变。不要又加任意威力倍率遮掩单位错误。
- 未来殉爆不能占用爆炸区域：heldBack跳过notBeforeTick>now，否则后续命中可等16秒。
- 前8等待第9前驱会永久饥饿：dueJobs线性取已到期项，预算循环将被阻塞者移尾，让前驱有限推进。首版逐项heldBack过滤是O(N²)，2198项约24ms，已弃用。保留上限，不承诺任意积压下一拍完成。
- VS2.3 getAllShips跨维度；破坏索引/恢复/提交必须按VsPhysics.isShipInDimension验证。未知维度不接受，不能退回把异维度船坞当当前Level。
- 集束接触先从船坞转世界，再加散布偏移。TickTask(futureTick)不是定时器；子爆按ServerLevel游戏拍等待，卸载/停服清理。冻结父弹no-grief，子爆新UUID且不保留父Entity。

## 证据与排错
- 实际CBC5.8.3edited字节码：damageBlock重读材料T，floor(total/T)>=10才拆。旧数千项测试将整个Service替身化，没测到这段；新增生产Service42项、真实tick28项及旧码反例。
- 正常移动不应丢掉已捕获伤害：冻结域+局部格提交，保护用当前世界点。不要仅凭目标移动就归因网络延迟。
- `applied`只是CBC提交数；看`broken/shipBroken`和ticks。日志/效果证明不了拆块，未实机不能写成原存档已修。
- 历史坐标/Copycat薄壳：[旧排错](destruction-ship-coords.md)；绝对区：[半径边界](absolute-destruction-radius.md)；核心算法：[统一破坏](weapon-destruction.md)。

## 11-01 打 AI 船整发作废（伤害、方块都没有）
- 日志 07:02–15:21：504 次爆炸里有 65 次（59 防空弹、6 航弹）被我们自己的 `onExplosionStart → isOwnShipBlast` 取消。玩家原话："打到地面会破坏方块，打到 ai 野怪不破坏方块"。
- 根因：`rememberLaunchContext` 发现发射舰=0（地面发射）时，每次调用都按弹的**当前位置**重新推断。箭矢命中船后坐标落在目标船坞里，于是目标被记成了"发射舰"。首次调用来得晚时，出生点也会被记成命中点，导致永不解保。
- 修：发射舰只在第一次、且是早期（≤3 tick）调用时推断一次；晚到的首次调用打 `NBT_CTX_LATE`，不信任它的位置，也不信任它脚下的船。验证：`test_launch_ctx_once.py`（旧码 10 项失败）。编译和实机都待验。
