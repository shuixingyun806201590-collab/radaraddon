# TK-ACM：体素原生页使用期不能靠超时结束

- 来源：2026-10-18 ACM-R1；基线33cfd845；适用：Krunch copy/bake/close Java 护栏。
- 证据：claim→beginUse→markClosingAndWait，旧类1000ms返回时inFlight=1；新类持有>1秒/中断仍等待，结束后唤醒。test_krunch_lifetime.py旧码反例及80,000并发用例；test_krunch_mixins.py验证真实handler异常与重复close（native边界替身）。
- 不变量：认领、禁止新使用者、使用计数在同一同步域；native释放必须发生在最后使用者退出之后。不能先减到0、再在锁外删除可能已被重新增大的计数器。
- 关闭只分离一次Java地址；租约围住每个native操作并在finally归还；HEAD/RETURN不能保证异常清理。
- 无效办法：延长固定超时、吞日志、固定60秒废址、每次跳过copy时新分配native空块，均不能证明安全。
- 代价：native调用若永久卡住，close也等待；不能因超时就释放。仍需真实VS线程/船反复清理测内存和响应时间；此卡不宣称覆盖VS所有native所有权转移。
- 交付和实测清单：[ACM-R1](../../docs/ai/tasks/2026-10-18-acm-reliability-joint-upgrade.md)。游戏待验，不把该反例当成所有历史崩溃的唯一根因。
