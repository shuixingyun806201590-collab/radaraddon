# 2000 米远距尾烟细化

执行/构建：本会话 GPT，依据用户直接要求；独立审查未执行。整合分支 integrate-sam-trail-polish-20261018，基线 c5a4f2b9；工作树 D:/5-sam-trails。

技术卡索引已查，无专门命中；沿用 missile-far-trail：只读世界坐标样本、熄火保留旧烟、断包不跨接、独立缓冲、严格预算。用户澄清仅改 2000m 远距尾烟，近距原粒子/飞控/伤害不改。原 SAM 接入 b5511fc8 和 Krunch 修复 26da20f2 已包含在基线。

## 必交项

1. 改善纯色带感、节点裂缝和沿烟轴观察的薄片感；复用面包烟纹理，世界空间残留。
2. 保留 2000 格范围、约 60 秒保留与 10 秒淡出、断样/熄火/换世界行为。
3. 限制烟段与纹理烟团开销，尊重粒子档位；不按帧生成游戏粒子或新增网络包。
4. 检查实际生产几何、轨迹边界与预算，构建 reobfJar/sealCores 后上传并按最新授权替换已有海猴 jar。
5. 覆盖前再次核对当前包身份、最新共享交接与进程；备份旧包。真实游戏/光影/多人性能另记，不冒称已验。

## 实施

已完成客户端尾烟渲染与外观数学辅助；不改发动机、雷达和导弹状态。

- 使用原 `newsmoke_4_28.png`，没有新增或改写位图，世界空间烟团按原样本年龄渐散。
- 每个节点共享侧向和半宽，减少转弯接缝；沿轴观察使用纹理烟团补轮廓，并降低叠加密度。
- 保持 96 条轨迹、每条 224 点、2000 格范围、1200 tick 保留 + 200 tick 淡出。远处保留适度烟带密度，没有用夸张宽度代替细节。
- 候选列表改为最多 2048 段的近距优先队列；全局纹理烟团上限 1536 / 768 / 256，分别对应全部/减少/最少粒子。远近排序与专用缓冲保留；纹理绑定在 finally 恢复。
- 移除每个细节段两个 10 边形渐变烟团，改用每团 6 顶点纹理片；一个测试段原 210 顶点，新带 30 + 最多 48 顶点。不据此宣称实机帧率提升。

## 验证

- `test_far_trail_polish.py`：89 项生产类数学/历史/网格断言通过。覆盖一分钟容量、关闭/重启/断样/跳跃、半径、顶点/UV/透明度、档位预算、沿轴退化和共享接缝。旧版网格在同一弯折场景确实存在接缝差异；新网格端点重合。
- `preview_far_trail_polish.py`：读取生产 Java 捕获顶点离线渲染 150/750/1750 格旧新版对照；已目视，见 `docs/ai/assets/far_trail/comparison.png`。不冒充 Minecraft 截图。
- 初轮 compileJava --offline 成功，58 秒；正式封存另记。当前无游戏画面/光影/多人性能证据。
- 检测到 Minecraft 进程 31876，已请求用户保存退出；在退出前不替换运行 jar。


## 发行候选与待替换

- 源码 `33ba04196b3792bc37da712805d4fb28204cc566`，已上传 `integrate-sam-trail-polish-20261018`；未改协议或飞控。
- `reobfJar --offline` 完整通过，2m35s，含 sealCores r/p/f（c1cd4be4）；内嵌 commit=33ba04196b37、dirty=false。日志 `build/trail-release.log`。
- 候选：`D:/5-sam-trails/build/release-candidates/trails-33ba0419/early-warning-1.0.0.jar`，61,587,207 字节，SHA256 `f4c47fa1de22a50965a3b321d0d0c78f74f9b820041229c133c6a5bb96ace5fe`。
- ZIP CRC 通过；旧包条目缺失 0，新加 2 类；S400/Patriot 网格贴图字节不变；爱国者/舰载雷达、PBK、SAM 与 Krunch queued snapshot 修复均保留；封存载荷存在，Work 明文不存在。核对记录在候选目录 `verification.json`。
- 实际目标文件名已变为 `海猴/mods/early-warning-0.0.1beta.jar`。必须替换这个现存文件，不能另放 1.0.0.jar 导致重复 mod。
- 现存包 2CDB9F1A…（源码 26da20f2）已备份到 `D:/5-sam-trails/build/deploy-backups/pre-trail-33ba0419/early-warning-0.0.1beta.jar`；新包未覆盖。
- 最后检查 Minecraft PID 31876 仍运行；已请用户保存退出，替换待退出。退出后再次核对交接、当前 jar hash 与进程；若其他会话先部署了新版，先整合，不能倒退覆盖。
- TAOV2 Sea Power / 2.3c 目录不存在，未创建；专服位置未知未同步。游戏画面、光影和帧率 NOT_RUN。
