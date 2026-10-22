# HR-01 掉帧侦测报告（/hitch）

- 执行者：Claude Opus（已实现）；审查者：Grok 4.6（实测）。来源：用户 10-22“你能做个检测掉帧类似spark的报告吗”。
- 代码：`diag/hitch/`（HitchSampler / HitchRing / HitchFrames / HitchStats / HitchTrieNode / HitchSession / HitchServerHook）、`client/HitchClient.java`。测试：`tools/ai/test_hitch_report.py`。

## 用法
1. `/hitch start`（默认：客户端帧 > 50 ms、服务端 tick > 100 ms 记一次）；可写 `/hitch start 40 200`。
2. 复现掉帧，`/hitch status` 看已抓到几次。
3. `/hitch stop`：报告写到 `radaraddon/hitch/hitch-*.txt`，同时整份写进 latest.log（搜 `[Hitch]`）。退出世界也会自动生成。

## 原理
- 后台线程每 5 ms 抓渲染线程和单机内置服务端线程的调用栈，只保留最近约 10 s；某帧/某 tick 超阈值时，只汇总这一时间窗内的采样，并记 GC 耗时、FPS、实体数、当前视角。
- 归属：栈中离栈顶最近的非引擎帧所属模组（Mixin 处理器按其 modid 记）；只有引擎/显卡帧时记“显卡/驱动等待”或“本体”。报告含：最慢 12 次、按模组、各模组入口、栈顶热点、调用树（≥3%，单链压缩）。
- 未开启时只有一次布尔判断；开启时目标线程每次抓栈会短暂停顿，属诊断开销。

## 验收（实测）
1. `/hitch start` → 正常游玩 2 分钟 → `/hitch stop`：聊天给出文件路径和两行摘要，无报错。
2. 制造一次明显卡顿（如开光电吊舱热成像、快速飞行）：报告“最慢的几次”有对应条目且按模组非空。
3. 单机时服务端卡顿（日志出现 Can't keep up）也进报告“服务端卡顿”段。
4. 未开启时帧率与之前一致。

## 首份报告（10-22 23:12，204 s，构建含 c268a6e1）
- 客户端 p99 47 ms，超过 50 ms 的帧 123 次；其中 53% 是本模组世界地图 `WorldMapEngine.flushSome → WorldMapDisk.save`（主线程 Deflater 压缩写盘）。已改：主线程只复制像素，后台单线程写；读回未写完的块用内存副本；退出世界等写完。
- 本模组还有几次单帧尖峰（头显 HUD 130–162 ms、击杀提示首次绘制 152 ms、吊舱 tick 160 ms），原报告 3% 门槛看不到细节：报告新增“本模组细分”树。
- 头显 HUD 尖峰（用户 10-22 要求优化）：HUD 地图面板经 `WorldMapPainter → WorldMapTile.ensureGpu` 在当帧把所有新/脏瓦片逐块转换 65536 像素并上传。已改：每帧最多上传 3 块，其余沿用旧贴图一两帧；像素未变不再标脏；转换循环改位运算。HUD 其他部件（雷达小窗、目标框）未见每帧重活；若仍有尖峰看下一份报告的“本模组细分”。

## 第二份报告（10-23 00:16，195 s，日志 c16f33d4）
- 客户端：创造背包 SAM 图标逐帧画整套高模（PAC-3 发射车 19 230 面）且首次打开同步解析 21 MB JSON（780 ms 帧）→ 图标后台解析、去掉小于模型 1/64 的面；手持/放置不变。
- 客户端：世界地图采样遇未驻留瓦片同步读盘并逐级 fold（230 ms）→ 地图关闭时每 tick 最多读 1 块（打开 3 块）。
- 服务端：`CampaignRuntime.tick` 1111 ms，70 % 停在 `beforeAwaitChunk`（同步等区块），中间 10 层被折叠，**根因未定**。已改折叠规则保留最深的本模组帧，下份报告可直接看到是哪个调用；不凭猜测改代码。
- 服务端：TAOV `AiBoundFakePlayer` 1022 ms 同样在等区块，属 TAOV 自身。
- 状态：编译检查/脚本通过，运行待验。
