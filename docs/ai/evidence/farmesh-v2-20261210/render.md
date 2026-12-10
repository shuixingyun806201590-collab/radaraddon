# FarMesh V2 客户端渲染证据

执行：`v2_render`，2026-12-10。远端基线 `integrate-20261014@46068567dff2feaa89b531ae1cfbf71cabaa4a99`。本地 `6fb5105020ec7d48b2d449d6031d26cb29038526` 只是稀疏差异快照；本次不推送该本地历史或树。

根任务已发布源码候选 A：`fix/farmesh-v2-20261210@1789d7a10607c261c877dc45dc1a914077273352`，完整 tree `0196cfe1ba7192b73cc308fcc2c3ed42e1b54091`，parent 为上述远端基线。本页、日志和 PNG 随紧随的证据记录 B 补入；正式独立审查针对 B。

**本页证明官方 MC 客户端 API 编译、真实生产几何、受控 OpenGL 图像和故障注入状态机通过。它不证明整合包实机效果、BSL 阴影图接入、比 DH 同画质更快，或比用户截图更远已达标。** 完整整包和实机验收见同目录的总证据与待验表。

## 1 实际实现

### 材质、局部光照与投影

- 客户端用收到的完整 BlockState 字符串恢复状态，经当前 `BakedModel` 取得六面的 quad/sprite，读取资源包 `SpriteContents` 原图。采样为最多 16×16 的 alpha 加权面均色；模型标记 tinted 的部分才乘群系/固定叶色。非 tint 屋顶、墙和草侧基础纹理不会被整面染绿。模型失败使用有诊断的数值 fallback；纯黑合法纹理与失败哨兵分开。
- 材质准备按 chunk 的唯一 palette 迭代，避免 8192 spans ×16 chunks 的重复查表。每次最多准备 8 个新材质，采用 0.5 ms 协作时间片；已缓存材质只是有限查表。工作线程仅消费不可变数值材质，不接触 live model/世界/GL。
- 六个方向各有 sky/block light。顶点 `UV2.x` 储存 `(sky<<4)|block`，`UV2.y=-1` 保持不参与原高度渐变。UV0.y 储存邻接占据计算的 AO，墙角、檐下和叶下可以比开放地表更暗。
- 无光影路径采样当前 Minecraft lightmap，保留晴雨、昼夜、局部灯光和每轴面明暗；熔岩保留发光。after-pack 路径使用既有天空/日光颜色并叠加收到的局部光；**没有声称接入 BSL/Iris 的 shadow map**。
- 增加自有高度遮挡：近 2 方块、远 8 方块两级 caster，动态太阳方向，固定最多 24 次采样、最长 592 方块射线，实际最高非水表面才会遮挡。零天空光跳过这部分采样，两个渲染模式均验证结果不变。
- 这是高度场近似投影，可能把复杂穿洞/树冠遮挡简化；没有完整 voxel 光线追踪、纹理级植被透明度或游戏阴影图的精度。面均色也没有把资源包逐像素纹理完整搬到远处。

### 同来源多级细节与原子交接

- 细层仍是 1 方块横向几何、64 方块组。粗层是独立的 256 方块页，从同一份真实竖列取 8/16 方块代表列，保留代表列完整的竖向空气间隔。
- 更紧的 GPU 预算会按页继续减到 32/64/128/256 方块。宽 cell 的表面只在**已完整上传且确有源数据的 chunk** 内生效；完整空块单独编码，不能被旁边的宽 cell 填上。
- 所有权共享 RGBA：R=实际 DH 绘制证明；G=实际 vanilla 编译/绘制证明；B=完整上传的 fine；A=完整上传的 coarse（1 为有源表面、2 为完整空块）。B/A 都裁掉预测地形；B 再裁 coarse。DH 仓库里有数据本身不是绘制证明。
- CPU 淘汰 fine 不会删除独立 coarse。粗页更新也不允许丢掉旧 GPU 页已拥有的 chunk；源数据不齐时保留完整上一版，等待重放，避免旧预测山体重新从逐块空洞中露出来。其代价是缺数据期间保留上一版外观，不能宣称实时更新已经完成。
- 粗页的实际 GPU 成员用于“全部已被 DH/vanilla 覆盖”的跳过判断，不能拿已经被 CPU 淘汰后的部分成员作整页依据。
- 细/粗边缘使用真实邻列最低高度做逐块封边，面归属采样向本面内侧偏移。fine 升档遇到宽父页时，先等父页恢复到 ≤16 并完整提交；该父页豁免普通远页配额，不能被 16→32→16 的预算循环卡住。新页失败、超预算或上传失败均保留完整旧页。
- 实际 DH/vanilla 已绘制区域优先让给外部渲染，跳过我们重复的建网格/绘制。数据源、缓存和图像的具体性能收益仍需实机对照。

### 身份、重载与靠近细化

- 服务端来源优先于 DH；两个来源的 revision 不直接作大小比较。导入入口同时校验客户端主线程、实际 ClientLevel 与连接对象身份。
- DH-only 会话在靠近仅有 coarse 的块时，允许重新读取完整数据，即使 revision 相同也可恢复丢失的 fine；满细缓存导致的拒绝有有限集合退避，移动后重新评估。
- 退出、换世界、连接或资源重载通过 generation/订阅隔离取消旧工作并重置渲染缓存；失败 GL 上传通道隔离到 reset，不能带着半个新页改 ownership。

## 2 阴影窗口的真实碰撞反例

远 atlas 的 `512×8=4096` 是**宽度**，不能装入半径 4096 的所有地形。现在远层只接收相机 chunk 周围 `[-128,128)`，即 4096×4096 方块的严格唯一窗口；近层是 512×512 方块独立窗口。阴影窗口小于可配置的对象显示范围。

专项使用 `cx=-64` 与 `cx=192`：二者确实映射到同一个远 texel，但后一块在初始相机窗口外。外圈写入不会覆盖内圈。随后相机飞到 `x=3072` 再返回 `x=-1024`，同一 revision 从 coarse 缓存重填正确绝对 cell tag，无须新服务器 packet，也无须再走到那个区块。

重填只查有限坐标，不做每 tick 全缓存扫描：每 tick 最多 16 次细缓存查找和 64 次粗缓存查找；新暴露边条有最多 8 个矩形 cursor，队列最多 256 个 chunk 更新。每个阴影上传槽最多消费 64 个 chunk，相邻纯远层更新合并为行上传。窗口切换先清理不再属于当前窗口的待写数据；绝对 tag 和来源 revision 防止 wrap/旧数据误遮挡。积压会逐步补齐，不能把“每个移动瞬间整个远窗口已填满”作为已验证事实。

## 3 预算与范围

| 数据 | 限制 / 行为 |
|---|---|
| 细 CPU | 最多 4096 chunk / 64 MiB，优先近处与外部未实际绘制的区域 |
| 细 GPU | 最多 192 个 64 方块组 / 32 MiB |
| 粗 CPU | 最多 262144 chunk / 64 MiB；远处先保留一个真实代表列，压力下优先将四列减成一列 |
| 粗 GPU | 最多 1024 个 256 方块页 / 32 MiB；按页配额及父子需求降细节，提交前保留旧页 |
| 单次上传 | 仍走 FarMesh 原四上传槽；单 VBO part 最多 32766 顶点，约 1 MiB；没有额外无界上传循环 |
| 后台网格 | fine/coarse 各一个固定 worker，单元素有界等待队列；generation 取消 |
| 材质 | 最多 8192 个面材质；identity canonical 表另有 2 MiB 上限；超过上限保守计入记录占用或 fallback |
| 阴影 | 一张 512×768 RGBA32I（6 MiB），有界 pending/游标，约 1.1 MiB far tag/revision 元数据 |
| 配置范围 | `meshObjectsRadius` 默认 2048，允许 256–4096；配置上限不是已证明的满画质可见距离 |

CPU/GPU 表是本子系统计数/限制，**不是整个 Minecraft 进程 RSS**。不可变在建结果、native BufferBuilder、GL 驱动与固定材质/阴影状态还有独立有限开销。缩并压力回收最多 8 轮、每轮最多看 128 个候选；不会为一个 packet 在 client thread 扫完整十几万条表。

完整默认 2 km 已知数据分别验证了平地和极密层状洞穴场景。半径 4 km 的圆有约 20.6 万 chunk；即使全是只有一个 span 的压缩记录，64 MiB 也不能无限容纳。单个这种记录按保守计数为约 448 B，仅记录预算对应约 14.98 万块的理论上界，且还需留实际多层数据开销。因此不能声称“4096 配置必然完整满细节覆盖”。既有已上传真值尽量保留，超出容量仍可能拒收更远的数据；完整性能/覆盖取舍需要实机调参。

## 4 验证与数据

### 官方客户端 API 与真实几何

`run_render_checks.py` 使用 Mojang 官方映射的 1.20.1 client、实际 NativeImage 和 BufferBuilder。Forge/channel、外部 DH worker、外层 renderer 作为明确的模块边界；不是 ForgeGradle 整包构建。

- 最终实际客户端 API 编译：PASS。
- `RenderV2Checks`：51550 次断言 PASS，其中 51468 次是逐一验证 2 km chunk 保留；其余是材质/tint、NativeImage alpha、六面光、三角绕序、AO、桥下空气、完整空块、负坐标、封边、四路 ownership、4 km 阴影碰撞/返航/同 revision 重填等行为。
- 平地 2 km：51468 个真实 chunk，224 个粗页（LOD8=52，LOD16=172），粗 CPU 29.66 MiB，实际生产 mesh 0.45 MiB。它突破的是旧 192×64×64 的面积限制，不是“平地测试代表所有地形”。
- 当前 8192 span 上限，4000 次缩并样本：p50 0.0094 ms / p95 0.0177 ms / p99 0.0419 ms / 最大 3.2068 ms。
- 2000 次完整 coarse ingress（含阴影入队）：p50 0.0091 ms / p95 0.0562 ms / p99 0.1295 ms / 最大 **19.0463 ms**。这是此主机/JVM 的受控计时；最大值显示仍有分配/调度抖动，不能承诺零卡顿。
- 全圆每块 8192 span 的层状洞穴压力：51468 块全部保留，224 页，48785 块压到单代表列，CPU 64.00 MiB，生产网格 12.28 MiB。GPU 页步长分布 `{32:8,64:4,128:212}`。**128 是极端压力下保覆盖的容量退让，不是用户要求的画质达成。**
- 一个近处复杂页加其余普通远页：16 步父页 1.37 MiB /2 parts、对应 fine 0.73 MiB，可绕过普通远页 90200 B 配额，并仍受 32 MiB 粗 GPU 总量约束。

### 生命周期故障注入

`run_lifecycle_checks.py`：26 项 PASS。生产 Client/Coarse/geometry/atlas 执行，GL、网络和模型入口为可计数、可主动失败的边界。覆盖错世界/错连接/错线程，DH-only 同 revision 恢复 fine，权威来源，父页门闩，缺源不能部分替换旧页，CPU 已淘汰成员仍参与绘制归属，GPU upload 失败保持旧 geometry/ownership，世界切换与旧订阅拒绝。此测试不宣称真实 GPU 驱动故障恢复已验。

### 真 GLSL、完整离屏场景及旧版反例

Mesa llvmpipe / OpenGL 4.5 core 实际编译和链接生产 `far_mesh.vsh/fsh`；25 项像素行为通过，包含可移动投影、反方向太阳、零天空光早退、昼夜/雨 lightmap、局部灯光、AO、A=2 完整空块、unknown、fine/coarse/DH/vanilla 所有权。

[完整离屏图](town-lighting-matrix.png) 是实际生产网格 writer 与 GLSL 渲染的受控城镇/森林：27486 顶点；面均色来自官方原版 PNG 并经过生产平均函数；fixture 组装模型面/地物与 lightmap。它没有启动完整 Minecraft 资源包加载器、游戏世界或 BSL，**不是实机截图**。

- 画面含 293430 个几何像素、24024 个红瓦像素，屋顶/墙/树冠不被统一染成亮绿突起。
- 开启/关闭投影影响 65501 个像素（通道变化 >8）；反向太阳影响 97241 个像素。不是只断言一个 RGB 更暗。
- 同一组真实顶点输入旧生产 shader：投影开关与太阳方向改变均影响 0 个像素。旧 shader 还会实际失败于 AO 像素断言，并非靠“缺少新 uniform”人为制造失败。
- 昼/夜场景几何区域均值为 52.72 /4.78；灯光在夜图中保留局部暖色。白墙被太阳、屋檐与 fixture 的光传播数值影响很大，真实群系、资源包、天气和 shader pack 色调仍需实机逐场景验收。

日志：`render-client-api.log`、`render-geometry.log`、`render-stress.log`、`render-lifecycle.log`、`render-gl.log`、`render-baseline-counterexample.log`、`render-scene-current.log`、`render-scene-baseline.log`。图像数值另有两份 `render-scene-*.json`。

## 5 重现

从仓库根目录运行，runtime/classpath 指向官方客户端环境：

```sh
python tools/ai/farmesh_v2_render/run_render_checks.py --output /workspace/scratch/9486b68cb995/farmesh-v2-render-checks --classpath /workspace/scratch/9486b68cb995/far-objects-client-runtime/classpath.txt --stress --scene /workspace/scratch/9486b68cb995/farmesh-v2-render-scene
python tools/ai/farmesh_v2_render/run_lifecycle_checks.py --output /workspace/scratch/9486b68cb995/farmesh-v2-lifecycle-checks
python tools/ai/farmesh_v2_render/run_gl_checks.py
python tools/ai/farmesh_v2_render/run_gl_scene.py --scene /workspace/scratch/9486b68cb995/farmesh-v2-render-scene --output /workspace/scratch/9486b68cb995/farmesh-v2-render-scene/current
```

此主机 JDK 无 ct.sym，因此脚本用 `-source 17 -target 17`，没有把它写成 `--release 17`。旧版反例用基线的三个 `far_mesh.*` 原文件，传 `run_gl_checks.py --shaders <目录>`，预期 AO 断言失败；完整对照用 `run_gl_scene.py --shaders <目录> --baseline`。

本代理没有复制 Voxy 源码，没有修改外部 DH 数据库，没有承诺实机画质/FPS，也没有部署游戏包。最终 renderer 生产文件及 SHA-256 在 `render-production-files.json`；源码发布与独立远端审查由根任务继续。
