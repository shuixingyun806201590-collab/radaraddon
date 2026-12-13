# 履带渲染与顶点上传

Owner：Codex ｜ 2026-12-13 ｜ integrate-track-20261213 从 0628258ac 快进到 c6fd0fe3e。首包因游戏运行未部署，最终部署见下文。仅客户端渲染，未改协议或存档，未部署专服。前轮见[城镇和飞行](2026-12-13-town-flight.md)。

[Spark](https://spark.lucko.me/CPufmz8bXB) 渲染线程 81.12 秒，履带栈 12.624 秒，上传采样 19.124 秒，包含驱动等待，不叠加推算 FPS。33ec923c5 缓存刚性骨骼、局部网格、共享角点，原贴图仅裁完全内含面。c6fd0fe3e 在无光影标准透视下按局部视点裁封闭盒背面。近裁切、光影包、非标准投影跳过背面优化。替换贴图保留全部面，平面骨骼沿用 Gecko。保留原有命名上传，映射和分步上传在本机不同尺寸收益不稳。-Dradaraddon.disableTrackBackfaces=true 单关背面，-Dradaraddon.disableTrackMesh=true 退回旧渲染。

- python tools/ai/check_track_mesh.py <joml-1.10.5.jar> 用资源几何、替身接口和合成 UV 运行生产网格代码。36 角度验证未丢前面，另查近裁、正交、贴图、颜色、光照和顺序。位置和法线最大误差 1.91e-6。样本各骨骼一次，共 34248 顶点、11416 次角点变换、仅内部裁面后 32868、指定透视下 16832。两种 link 各 96 降至 48。非游戏场景加权值。
- DynamicUploadCheck --tracks 在 RTX 5060 Laptop、关闭光栅、36 字节每顶点条件下模拟 64 板，221184 到 110592 字节。两次独立测试上传加绘制中位数 63.75 到 36.52、41.77 到 19.11 微秒。读回、绑定、GL 错误检查通过，有 LWJGL JNI 版本提示。需实机核对近镜、切光影、移动和实际帧时间。
- reobfJar --offline 含 sealCores 成功，已验 ZIP、三个密封资源、类及 clean 版本。D:/CodexBuilds/releases/track-c6fd0fe3e/early-warning-0.1.7.0.jar SHA256 a93effbcc46ab7e4b96aec13d492c68301a097a4888588e00614927fd276d33f。回退包同目录 previous-0f4c43814-early-warning-0.1.7.0.jar，旧哈希 682fc3753fd46cea5ef6dcf27190d35dbb42875728cd60d85c5aae90cd2aab61。覆盖前复核旧包与进程。

## 最新合线构建与覆盖

aadcd80b1 合入 origin/integrate-sead-dead-20261210 的 ab8e07bf7，含 PR #50 的 52969e985bfc。a0abc28b6 按 build/createMcpToSrg/output.tsrg 处理无参 BlockEntity.setChanged 的开发名和 SRG 名，避免注解处理器缺少映射。履带 36 视角回归、离线 reobfJar、sealCores、成品类与注册、ZIP 和 SHA256 检查通过。海猴已覆盖，专服未部署，实机启动与 FPS 待验。

正式包 D:/CodexBuilds/releases/track-a0abc28b6/early-warning-0.1.7.0.jar，SHA256 3ba3353781a66d39386bc00aaf2fe4f5d9501963d0ba7a209bf2d97647bbcedc。同目录 previous-0f4c43814-early-warning-0.1.7.0.jar 用于回退。

## 共享缓冲与履带缓存

海猴 a0abc28b6 已启动。[客户端报告](https://spark.lucko.me/0ddJLZ9ppa) 渲染线程 1168.144 秒，上传 225.048 秒，其中 150.880 秒的栈经过 ShaoLib 的共享缓冲提交，无法推断这段数据全由它生成。保留第三方 flush 顺序。服务器仅有时间窗统计，没有服务端调用栈，未定位运动回跳。

57b502326 为本机 RTX 5060 Laptop GL4.5 大批次复用 4 × 4 MiB 持久映射页，按页插入 fence，忙则原路提交。限原生 ShaderInstance、无光影包、NEW_ENTITY 或 BLOCK、顺序四边形、1 MiB 起且至多 65532 顶点。-Dradaraddon.disableQuadStream=true 可禁用。帧记录追加 quad_stream_calls、quad_stream_bytes、quad_stream_ns 和 quad_stream_busy。替换为显存中转再拷贝的方案在本机变慢，已排除。履带按前后两条环带和完整形状输入缓存，距离仍逐帧计算。

- QuadStreamCheck 实机独立 GL 上下文读回、跨页与 32/36 字节两种布局各 1024 像素校验通过。关闭光栅的合成 32768 顶点中位 522575 到 248525 ns，65532 顶点 906175 到 556087 ns，后者 112 次尝试中有 20 次回退。LWJGL 有 JNI 版本提示。未验整合包实际命中与帧率。
- check_track_shape.py 与 a0abc28b6 比较 10500 组逐位一致，24 项静态检查、check_track_mesh.py 通过。e6df45467 修复预览时钟，check_track_preview.py 通过。另有 Copycats 预览光照异常，未修改。
- reobfJar、sealCores、ZIP、Mixins 注册和版本核验通过。D:/CodexBuilds/releases/track-e6df45467/early-warning-0.1.7.0.jar SHA256 145b9b81a18f62c2f92c285db0cc226835125fc13a0b093aa0b57b47c8b87157。同目录 previous-a0abc28b6-early-warning-0.1.7.0.jar 为旧包。海猴仍运行，待退出后校验旧包并覆盖。专服未部署，实机待验。

## 服务器长 tick 与整合包

Codex，2026-12-13。海猴运行 e38a7f616d09，20:27:04 日志报落后 16015 ms，之前有 11 次物理积压警告。[服务端采样](https://spark.lucko.me/A9rkTvbKvw) 从 20:27:15 才开始。[客户端采样](https://spark.lucko.me/NdWoeq7Gud) 只有渲染线程。两者无法确认长停顿的起因。

c14b1f7c3 合并 4e23423d8 和履带上传线。6c700ae42 的 ChunkHolderIndex 将 VS ticking 列表版本与 full 分开，忽略两个集合外仍未加载的通知。同位置替换仍失效，保留自检和退回原版。test_chunk_index.py 56 项通过，包含三个变异检查。外围票据反复变化的固定场景重建 196 → 75，普通移动 204 → 204，两个调用方均无遗漏。这不是整服 TPS 倍率。

ServerTickStallProbe 每 100 ms 检查一次活跃 tick，超过 250 ms 才采样，间隔至少一秒，每 tick 至多六组。日志搜 [TickStall]，含服务端栈及找到的 Physics thread。仅覆盖 Forge START 至 END，不能回溯全 JVM 暂停。-Dradaraddon.disableTickStallProbe=true 可关闭。check_tick_stall.py 模拟事件验证空闲、阻塞、配对和重进。未改物理步长或队列。

reobfJar、sealCores、ZIP、版本和关键类通过。D:/CodexBuilds/releases/track-6c700ae42/early-warning-0.1.7.0.jar SHA256 0eaab7a86f4bfdacb6b544f664e696258e075e8357a9f9aa48b7009cf3d5af1e。已备份同目录 previous-e38a7f616-early-warning-0.1.7.0.jar，旧 FC8E1E1C。游戏退出后已覆盖海猴并核对 SHA256 和 ZIP，未部署专服，实机待验。
