# 真实区块采集、传输与缓存验证

## 实现与接口

基于 `integrate-20261014@c57c2044605964261ce9250d631cb0f65562fa44` 的新模块；不改变旧 L0 地形列协议。对象数据默认开关、订阅、全局调度、网络注册由根任务接线。

- `DhGroundObjectChunk` 是完整不可变的 16×16 区块快照。每个一格列保存升序 `[bottom, top)` 实际占用段、RGB 和 solid/leaves/log/water/lava；总计最多 4096 段、单列最多 64 段、最大世界高度 4096。
- 服务端只读真实已加载 `getChunkNow` 区块，先验证 live Level、主线程和 VS shipyard 排除；在同一个 tick 深复制完整 block-state section。超过截止时间则丢弃整个尝试，不能发布部分快照。整列到底部世界 minY，不把高桥下方地面截掉。
- 深复制后的 section 不再持有 Chunk/Level/BE。后台收集有界 palette；主线程每次最多解析 32 种材质；后台构建完整占用段。每个世界只保留一个 detached job，调度接口 `tick(level,tick,globalDeadline)` 返回本次是否执行过 copy attempt。
- 默认每 200 tick 重采已请求区域，补足未发 Forge 事件的模组改块；dirty generation 丢弃旧任务结果。溢出、异常、缺区块、取消都保留旧完整快照。材质改变即版本改变；真实全空气快照是可持久化的完整替换。
- RAM 淘汰后从磁盘恢复时保留持久化 revision；世界序号只抬高到已读的最大值，不因为“再次读取”伪造世界编辑。后续实际改变才产生更高 revision，避免近处缓存循环占用网络队列。异步旧数据不覆盖已经发布的 live 快照，不新增等待磁盘的 job barrier。
- 所有实际空气间隔、裸露壁和区块边界材质保留。仅在完整精度段数溢出时，把被六个实体邻居完全包住的内部 solid 颜色归一为 `0x777777` 后重试；仍超限则拒绝整块。不能用丢弃表面或填空气的方式硬压缩。
- 水与岩浆分别分类；含水楼梯、栅栏等实体保持建筑材质。樱花等本色叶块不被全部染绿。独立服务端未加载客户端颜色纹理时，零值草/叶查表回退到明确 biome override 或 map/default foliage 颜色。

Store API：`new DhGroundObjectStore(Path,long stamp,long epoch,Consumer<String>)`；`request(cx,cz,tick)`、`get(cx,cz)`、`dirty(cx,cz)`、`tick(level,tick,deadline)`、`drain(max)`、`close()`。本地 cache 1024 项、捕获请求 128 项、完成队列 128 项；后台处理取消会检查线程中断。

S2C：`DhGroundObjectPacket(dimension,epoch,subscription,chunk)`；解码长度和段数先验证再分配；body 最大 **33046 bytes**。`DhGroundObjectDelivery(packet,connection)` 将接收连接交给客户端 hook 校验，避免换服时旧 enqueueWork 进入新世界。主任务注册独立 `dh_ground v12` 的 ID5，不扩充主通道。

磁盘：独立世界目录、stamp、版本、CRC、完整长度验证；队列最多 64 写、16 排队读和 16 完成读，最多 128 MiB / 8192 文件。写入临时文件后优先原子替换，文件系统不支持时采用替换 move，读取仍必须通过完整性校验。新 session 接管同目录时，旧 writer/trim 在同一个 owner 锁内再次检查，不能覆盖或删除新 session 数据。close 不在服务器线程等磁盘，已经接受的写由当前后台任务继续完成。写入失败后，本次 Disk owner 停止提供旧盘数据；已完成及后续读取都交付 unknown/miss，以清理 loading 标志，并防止较高旧 revision 把较新内存几何回退。live 采集仍继续，其他世界的 owner 不受影响。

## 可复现验证

命令：

```sh
python tools/ai/farmesh_objects_capture/run_capture_checks.py \
  --runtime /workspace/scratch/9486b68cb995/continent-real-runtime \
  --output /workspace/scratch/9486b68cb995/farmesh-object-capture-checks
```

官方 mapped Minecraft 1.20.1 jar 与原版依赖；生产 Capture/Store/Codec/Packet/Disk 全部实际编译。只对 Forge Context、SafeClientDispatch 和 VS guard 使用明确编译边界，没有伪造 Minecraft BlockState、palette、颜色、FriendlyByteBuf 或地形实现。Java `-source 17 -target 17`；不是 `--release 17` 验证。

**195 条断言通过**：

- `PalettedContainer.copy` 修改原 storage 和扩展原 palette 后，副本均不变。实际字节码也验证 `Data.copy` 分别调用 `BitStorage.copy` 与 `Palette.copy`。
- 上下界、负坐标、数组所有权、错误 kind、截断/超长/尾随数据、最大完整 body；真实 FriendlyByteBuf 保留 dimension / epoch / subscription / revision；旧格式成为 inert packet。
- 完整地层、矿石、洞穴、房屋、树木、树冠的实际生产构建；屋内空气、洞穴空气与洞底仍存在。
- 磁盘重启、同高度只换材质、空快照替换、错误 stamp、CRC 错误；40 次接收写入后立即 close 的 flush；旧 writer 与新 writer 同目录交接。
- 真实 Store 的 detached-completion 转移：dirty 后旧 future 拒绝，overflow 保旧且不发空快照，材质更新增加单世界 revision，完整空数据增加 revision，5000 请求下 cache/queue 有界，close 清空状态。该部分注入已完成的 detached future，不伪造 live Level。
- 实际 Store 淘汰与异步磁盘回读保持 revision，随后实际改色/删除递增；write-first 顺序不读回旧内容；新 epoch 的 live 先完成时，late disk 只提高序号下限、不覆盖新几何。
- 真实文件替换失败竞态：先发布新 live 低 revision，再让失败写清掉尚未保存的新记录，磁盘仍确实留有旧高 revision；完成队列及再次读取都变成 miss，既不恢复旧几何，也不遗留 loading 钉住缓存。后续 live 更新仍高于已知序号下限。

独立审查另有 29 条真实 MC material/build 断言，包括单格树干、木建筑、粉色叶冠、含水楼梯、地下复杂度归一后的外露面颜色与空气保留；见独立审查证据。

## 性能测量

本地台架，官方 MC palette，四个 active CPU，Java heap 768 MiB；warm build 16 次样本、copy 80 次样本。分配量由 ThreadMXBean 读取。下表是最后一次执行，原始日志为 `capture-checks.txt`。

| 输入 | 完整段数 / body | worker build 中位 / P95 | section copy 中位 / P95 | 每次 copy 分配 |
|---|---:|---:|---:|---:|
| 384 高度、完整地层、1.2% 矿物、洞穴、房屋、树 | 1922 / 15654 B | 2.286 / 2.859 ms | 0.130 / 0.317 ms | 26776 B |
| 同场景，5.5% 矿物 | 3467 / 28014 B | 2.257 / 23.281 ms | 0.004 / 0.006 ms | 26776 B |
| 最大合法 4096 高度，256 个 global-palette section | 不用于表面段构建 | 未测 | 0.114 / 0.846 ms | 2161688 B |

不同轮次有明显长尾波动；此前两个典型场景的 build 中位分别为 1.194 / 0.978 ms，不能将某次台架样本视为稳定帧预算。最后一次冷 build 为 14.921 ms，warm build 最长 23.281 ms，均在后台。最大高度 copy 最后一次最大 6.799 ms；此前出现过 **10.338 ms** 长尾，本台架未单独做 GC/调度归因。截止时间只能在 section 复制之间检查，不能抢占 JVM 内的一次 copy 或 GC，因此这是**有界工作量和协作式截止检查，不是硬实时 0.5 ms 保证，更不是游戏帧率/实机实测**。全服务器同 tick 只允许一次 snapshot copy，避免多世界累加。

## 验证边界

没有启动真实 Forge ServerLevel、VS 船坞、整合包资源重载或游戏画面；材质与立体形状是远景的一格占用近似，不等于原版纹理/台阶细面/透明材质完整渲染。不会主动生成从未加载的区块，因此新大陆的未观察区域仍依赖原预测地形。客户端必须等完整 VBO 上传成功才接管同 footprint 的旧地面和水面，此项由渲染实现与独立测试负责。

本模块验证不能代替整包 `reobfJar --offline` / sealCores / Windows 部署；当前环境缺所需整包工具与目录。源码清单见 `capture-sha256.txt`；编译及执行小日志分别为 `capture-compile.txt`、`capture-checks.txt`。
