# 海猴 22:28 Krunch 后台拷贝原生崩溃

- Owner / 构建负责人：本会话 GPT；用户请求“游戏崩溃了”。
- 基线：`integrate-sam-batteries-20261018@6a672256`；运行 jar `b5511fc85359` / SHA256 `f504b9a06e631ecfd5c2cf9cf025a475885885441e778a672269f7e7645bfde8`。
- 修复分支：`fix/krunch-snapshot-20261018`，工作树 `D:/5-krunch-snapshot`。
- 范围：VS beta.10 排队体素拷贝、Java 到 native 的地址所有权转移、注册与回归。保留已部署 SAM/舰载/训练功能，不改存档、训练参数、网络协议。
- 状态：修复与回归已做，完整构建/部署记录见末尾；游戏运行待验。实现者不填写独立验收通过。

## 本轮证据

1. 用户附件 500 行：22:27:47 `loot_entity` 保存失败，首因 `SerializeUtils$8.serialize:429` → `LootEntity:95`；随后仍有新局与飞行日志。
2. 22:28:47 `hs_err_pid33732.log`：`EXCEPTION_UNCAUGHT_CXX_EXCEPTION`，Thread-189，`copyVoxel16ChunkUnsafe` → `radar$safeCopy` → `Aq.a` → `Ax$a$b.call`。这是本轮致命点，非 NBT 保存异常；ProNav 出现在末尾不代表制导是根因。原报告含启动认证信息，不入库原文。
3. 对实际 `mods/valkyrienskies-120-2.3.0-beta.10.jar` 做定点 javap：`KrunchVoxelChunk16.getChunkAddress()` 取出地址后把 Java 字段归零，语义是转移所有权；`KrunchNativeVoxelShapeReference.insertChunk` 接收它，shape 删除/替换能不经 Java chunk.close 释放体素。旧认领表未追踪该路径，不能作为船体借用地址的有效性证明。
4. 实际 VS jar 中 `getUnsafeVoxelChunk16Reference` 的调用类只有 `Aq`；`b(Aj)` 四处在物理拥有者线程取得借用地址，再交 `Ax` 后台任务。两种 worker 各消费一次引用。裸地址跨队列期间不能保证 native 原船体仍存活。

已证实防护缺口和实际崩溃调用路径吻合；无 minidump/native 分配历史，不能断言已捕获该次坏地址的确切释放指令。

## 修改

- `MixinKrunchQueuedSnapshot` 精确重定向四处调用（require/allow=4）：入队之前用 `shape.copyVoxel16Chunk` 得到独立完整块，后台任务原子领取一次，不再解引用原船体的裸地址。保留 solid/liquid 内容；原不存在块仍返回 null，沿 VS 原空块分支。
- 只把必要的块复制移到物理线程，烘焙/更新继续后台执行；每个任务仍只复制一次。重复消费抛明确 Java 异常，不重复交出可变块。
- 未消费快照由任务闭包持有，取消并释放任务后沿原 KrunchVoxelChunk16.finalize→close 回收，不增加永久静态快照表。回收时延/RSS 必须实机测；单元测试不代表已测 native 泄漏。
- `MixinKrunchVoxelChunkCloseSafe.getChunkAddress`：与 close 在同一对象锁内仅分离一次地址，等正在使用的 reader 结束，摘掉 Java 认领，再交给 native；不释放被移交的页。原已删除引用仍抛 VS 异常。
- 注册与版本插件：与现有 Krunch 修复一致，VS 2.4 不应用；本卡只支持已核实 beta.10。未新增外部 Mixin 对本模组实现类的硬引用。

## 验证

- `test_krunch_snapshot.py --vs-jar <实际 beta.10>`：6 项行为断言，旧版延迟拷贝反例确实失败（`COPY AFTER NATIVE OWNER DELETE`），实际字节码四入口/两 worker 契约通过。
- `test_krunch_mixins.py`：11 项，执行实际 handler（注解/native 为边界替身）；含 native 失败归还计数、并发重复关闭、活跃 reader 阻止释放、转移等待/不能被 close 重复删除/不能保留旧认领/地址复用。
- `test_krunch_lifetime.py`：10 项 + 旧 1s 超时错误反例；8 万次重叠 reader 未丢计数。
- 上述测试未加载 Krunch DLL，也不是 Minecraft Mixin 运行验证。

## 原场景复测与剩余项

1. 完全退出再进海猴，确认启动构建号与本卡交付一致。
2. 同蓝图、同训练场景连续多局，覆盖 sparse 修改、击毁、换局、停止训练、退出世界；至少超过原约 17 分钟出错窗口。检查新 hs_err、碰撞块是否仍完整、烘焙是否继续；记录 TPS/物理线程时长与 native RSS。
3. 新快照将拷贝成本前移到物理线程，需实测峰值延迟；未声称性能通过或根治所有 VS 崩溃。
4. `loot_entity` 缺字段保存失败、`ArenaAI.forceTeleport destLevel=null` 单列，当前未修，不能用吞异常/隐藏日志冒充消除。
5. 专用服双端同 jar 的启动/清场运行待验。本机未确认专用服路径，不声称已同步。

## 交付

- 源码 `26da20f2b016` 已推到 `origin/fix/krunch-snapshot-20261018`。
- compileJava 通过；reobfJar --offline / sealCores 通过（1m48s），三内核已封存、无明文 Work.class、新 Mixin 已入发行包；dirty=false。
- 实际海猴已部署：`mods/early-warning-1.0.0.jar`，61,583,547 字节；SHA256 `2CDB9F1A6C9F02AAA5785EA8D18FD4A10342149ABD608F1B502A239201D5E28A`。协议保持当前整合包 main=359 等原值。
- 覆盖前确认没有 Minecraft Java 进程且安装包仍为 F504B9A0；备份 `D:/5-krunch-snapshot/build/deploy-backups/early-warning-F504B9A0.jar`，备份与部署后哈希均核对。
- 仅海猴；TAOV2/2.3c 目标目录未找到，未修改；专服未同步。源码分支已推送，未自动合整合线。
- 现在可重新启动海猴复测同一训练场景；不用重新入库。游戏未在本轮启动，不能记运行已验。
- 默认 deploy-log 命令会同时校验缺失的其他目标而拒绝追加；改用其已有 packs 参数仅记录实际部署的海猴，没有绕过 build.properties/hash 校验。
