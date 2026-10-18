# VS 排队体素拷贝原生崩溃

- 范围：VS 2.3.0-beta.10；ACM/台架清场与船体修改。
- 关键词：copyVoxel16ChunkUnsafe、0xe06d7363、getChunkAddress、native ownership、快照。
- 状态：代码反例与回归通过；游戏运行待验。

## 证据与适用边界
2026-10-18 22:28 的 hs_err_pid33732：Thread-189 在 native copyVoxel16ChunkUnsafe 崩溃，经过本模组 safeCopy。运行包 b5511fc8 / F504B9A0。此前 loot_entity 保存异常被捕获，随后还运行约一分钟，不是该次进程终止点。

实际 VS 字节码证明：getChunkAddress 是移交地址并清零，native shape 可不经 Java chunk.close 释放原页。构造认领表即使计数原子化，也不能保护由船体持有的借用指针。Aq.b(Aj) 四处取得裸指针再入队，两种 worker 各消费一次。当前报告没有释放地址历史；这是已证实缺口，不冒称已重现真实 DLL 崩溃。

## 修复
- MixinKrunchQueuedSnapshot：物理拥有者线程入队前取得独立完整快照，后台原子领取一次；不改 solid/liquid、缺块 null 语义，烘焙继续后台。四入口严格匹配；不用于 VS 2.4。
- getChunkAddress 与 close 同步分离地址，等待 reader 退出，撤销 Java 认领；不删除已转交 native 的页。
- 取消且不再引用的快照沿原 KrunchChunk.finalize→close 回收；无永久快照表，回收时延与 native RSS 仍需实测。

## 历史修法与无效尝试
缺船跳过 removeShip 修了 Kotlin 非空事件报错；不能凭它断定 native 崩溃根因。历史力帽探针没有超限，质量封顶后仍崩。
60 秒废址表会毒化复用地址；跳过复制时每拍新建 native 空块会漏页。1 秒等待超时后强行释放不安全；并发计数/关闭幂等修法见 [TK-ACM](../tech/TK-ACM-native-lifetime.md)。本轮运行包已含该修法，仍会在未覆盖的 native 船体路径崩溃。不能套 Java try/catch 吞 C++ 致命异常。

## 验证与交接
快照 6 项、四入口契约、旧延迟借用反例失败；handler 11 项、lifetime 10 项及旧超时反例。替身测试不等于 DLL/游戏验收。
同场景训练超过原约 17 分钟窗口，覆盖击毁、换局、停止、退世界；检查 hs_err、碰撞完整性、物理线程延迟与 RSS。复制前移会增加物理线程当拍工作，性能待测。
详见 [本轮卡](../../docs/ai/tasks/2026-10-18-krunch-queued-snapshot.md)。
