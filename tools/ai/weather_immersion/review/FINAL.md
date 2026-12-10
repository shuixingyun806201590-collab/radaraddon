# WX-IMMERSION-1 最终独立源码审查

审查者：`/root/weather_independent_review`；雨、云影分别由全新独立子审分工，实施者未签自己的通过结论。审查日期：2026-12-10。

## 结论与绑定

**RAIN-1 已修复，主审独立复验关闭；本次所审源码范围无已知遗留缺陷。** 这不是 `docs/ai/REVIEW.md` 所定义的无条件“通过/直接合”。完整 Forge 发行构建和实机门槛尚未满足，保持 Draft PR32，不能据此发行、合线或宣称 FPS 已提升。

最终源码候选：**`40041578643632545d44249012aabea5a5300d00`**，完整 tree **`72c492cc8c05e2bed3d8cff4b0c97166433cdb36`**。直接父为首轮候选 `a3a515e727a8413a0397cf2b752d4d67da750d3b` / tree `c8bdde578a8af05d0440bdafa66549506f24a951`；首轮直接父及固定基线为 `8644982798f18b74bed14a4f5e202c7a0d0b6e86` / tree `bf65db71a433dd07ef69d19f3dd523e0039daf6f`。

主审通过 GitHub 核实上述直接父、完整 tree、差异清单，并校验初版全部23个生产 Git blob/文本。修订仅更改 RainSurface 一个生产文件、永久测试和10份修复证据；最终23个生产文件及修订测试共24个本地 blob 与远端一致，见 [fix-local-identity.json](fix-local-identity.json)。固定8项 SHA256 仍为 `d8479a7b1f01d6c4f4ca1a858333c8ac9ce6eef5f127ccddd94f9369bacd9e67`。

本结论绑定以上已推源码 SHA；随后如仅补审查报告、发布回执、卡§5/8等文档，不能把文档提交再表述成另一次游戏运行通过。若生产再次改动，应重新判定相关复验范围。

## 已发现并关闭的真实缺陷

**RAIN-1（中）：不对称楼梯表面的水花高度错误。** 首版 `RainSurface.java:23` 调用 `VoxelShape.max(Y,x,z)`，但官方 MC 1.20.1 此 API 对 Y 轴要求后两参数为 Z、X。北向楼梯局部 (x=.2,z=.8) 应为63.512，首版返回64.012，使水花悬空半格；反向采样则埋入半格。

子审新增真实 Blocks.STONE_STAIRS/BlockState/VoxelShape 探针，用 `toAabbs()` 的原始X/Z覆盖与最高Y形成独立预期。主审亲自重新编译候选 RainSurface 并复跑，首版16点8错、编译0/运行1；没有用原先14777断言的数量掩盖漏测。根将调用改为 `max(Y,z,x)`，新增同类永久回归并推送修订。

主审核实修订远端身份后，使用**同一探针**再次编译实际 RainSurface / RainSurfaceView：**编译0/运行0，四朝向共16点0错**。永久测试期望也来自 AABB 交点，没有复刻被测 max 的参数顺序。根的永久回归在精确未修源上先成功编译后行为失败；修后雨检查14825、renderer15、34类组合API编译记录保留在 `docs/ai/evidence/weather-immersion-20261210/rain-r1/`。主审没有重复执行未变的声雷、云影和GPU套件。

证据：

- [首轮报告](ROUND1.md)、[雨子审报告](rain/RAIN_REVIEW_a3a515e.md)。
- [独立探针](rain/RainSurfaceReviewProbe.java)、[重放脚本](rain/run_surface_probe.py)。
- [主审首版失败](main-rain-surface-confirmation/run.txt)、[首版源身份](rain/asymmetric-a3a515e/identity.json)。
- [最终16点结果](rain/asymmetric-4004157/result.txt)、[最终探针身份](rain/asymmetric-4004157/identity.json)。

## 固定 8 项最终分层结论

| 固定条款 | 源码与实际专项结论 | 尚未证明的层级 |
|---|---|---|
| 1 雨运动、朝向、层/周期随机和世界稳定 | 独立执行实际生产GLSL，轨迹方向和长轴一致；层/轮次、负坐标、相机移动、相位进位受检。新1300断言，精确旧shader编译成功后方向行为失败。未改雨shader的修订沿用该结果。 | 实际游戏观察与用户硬件帧时间。 |
| 2 地面/水面反馈、正确表面和有界路径 | RAIN-1已闭。实际MC碰撞/流体/生物群系与受控已加载world/chunk路径运行；地面/水面、屋顶、未知块、换世界、质量预算受检。固定128事件、每tick≤8候选，共用64次表面读取预算；无逐滴实体/强制加载。 | 真实Forge世界、复杂模组方块与实际玻璃/水面组合画面。 |
| 3 原版雨雷声音 | 主审实际JDK17 subscriber检查：雨354、雷14；雨短样本独立重叠、原版事件/音量/音高、16音源上限、停雨尾音、设备失效恢复与世界清理；雷延迟/去重/空间位置及8待播/8活动上限。精确旧Java先编译后行为失败。 | 真实声音设备、资源包样本长度/立体声定位和连续听感。控制设备边界不等于听过游戏。 |
| 4 可见闪电与遮挡 | 主审JDK17实际事件4853、prepare入口8；实际同一事件输入生产闪电GLSL16。256m短远裁面下，旧水平视角0、新285对比像素；不透明云层下新增246可见对比像素，near/DH遮挡0。保留云内事件和原版短天空闪，不创建伤害雷实体。 | 真游戏天空/lightmap、当前光影组合。前缀是明确的受控云层纹理。 |
| 5 晴/云下空间光照 | [云子审](cloud/REVIEW.md)实际GLSL18项，旧composite成功编译后4项空间亮度失败。真实volume密度→朝太阳cache→正确表面位置composite；near/DH/legacy、天空/夜间/高空/覆盖边界、切世界、独立开关受检；BSL所有权门控保留。 | 无G-buffer近似对发光材质、室内及复杂透明的实际画面；真实BSL/DH游戏。 |
| 6 云形、阶段契约、GL状态、范围 | 云形/雷暴水平面积和volume资源未改；AFTER_BLOCK_ENTITIES世界矩阵/透明前合成保留，最终效果深度入口支持无compute前缀。实际owner/plan/state/unpack JDK17检查255、提取真实Cumulus入口32。主审独立34协作类真实MC/LWJGL/JDK17 --release17编译成功；网络/保存/AI/VS语义未改。 | Forge事件实际派发、完整依赖/变换/混入与seal加载；提取入口及显式Forge fixture不能替代整包。 |
| 7 容量、工作量与诚实计量 | 雨2048+落点128为一次draw、8192字节stream；声音与事件池有界；云影64×64×8双R16F共128KiB，每帧≤1层、16步。没有新增正式帧同步GPU读回或全世界扫描。完整新增cache+composite测量保留+8.6–10.3%及后批+17.2%，2Hz明暗阶跃失败也保留且未采用。 | 软件离屏只是该阶段成本，不能证明实际FPS、总帧时间改善或用户GPU表现。 |
| 8 准确交付、旧失败、新结果、构建区分 | 最终远端/本地身份与固定验收已核实，独立审查/缺陷/修复可追溯；实际旧Java/GLSL编译后的行为失败保留。专项API编译与发行构建清楚分列。 | **完整发行与实机门槛仍未闭。** 已实际尝试reobfJar --offline，ForgeGradle [6.0,6.2) 缺离线插件缓存，配置阶段失败；没有进入reobf/seal，无发行jar/部署。 |

断言数字是执行输出，包含重复样本和预算检查，不代表独立场景数。所有执行边界均应与结果一同阅读。

## 合线与交付边界

主审核实当时 `integrate-20261014@4f1098cbe0bb630d0b32b144108753b67ea4880d` 为首轮候选祖先，GitHub compare ahead7/behind0，修订继续单父追加，因此该已核实图无分叉文本冲突。稀疏副本不支持声称已在完整本地合并树完成 `merge-tree` 和发行测试；父DH PR31仍未合，天气PR32继续堆叠。

**未运行**：完整Forge游戏、当前用户BSL包、多人游戏、真实音频连续听感、实际GPU帧时间/FPS。无发行jar、未合线、未部署。以上不因源码缺陷关闭而自动变成通过。

## 复现与发布

先按 `tools/ai/weather_20261210/rain/README.md` 运行实际MC雨检查，指定输出为 `tools/ai/weather_immersion/review/rain/java`，即可生成独立探针需要的fixture类；再执行：

```bash
python tools/ai/weather_immersion/review/rain/run_surface_probe.py \
  --output tools/ai/weather_immersion/review/rain/asymmetric-confirm
```

本次默认JDK17与MC classpath绝对路径只属于审查环境，其他环境可用脚本参数指定。报告只发布 [publication-files.json](publication-files.json) 明列的文本/源码探针/JSON证据；生成class、fixture Java、临时旧源码副本和远端全文副本不发布。
