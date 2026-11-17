# ROT-2b 巨型转管机炮：容器真游戏测试（TK-017）

测的是**真源码**：`src/main/java/com/yourname/radaraddon/cannon/giant/**`、`compat/cbcms/CbcMsGiantShell.java`、`mixin/cbc/MixinCannonMountGiantAssembly.java`（P2，自带一份只列它的 `mixins.radaraddon.json`），以及真资源（方块状态、模型、贴图、掉落表、语言）。客户端是真 Forge 1.20.1 + Create 0.5.1.j + CBC 5.8.2，软件 GL。

## 替身（只在容器里）
| 替身 | 为什么 |
|---|---|
| `cbcmsstub/`：modid `cbcmoreshells`，三种钢单管炮管 + `normal_he_shell` | 1.20.1 没有带标准炮弹的 CBCMS 可下（Modrinth 只有 0.1.0）。替身的 ID、类名、我们调用的方法和真 CBCMS 一样：`DualCannonProjectileBlock.getAssociatedEntityType`、`getProjectile(Level, ItemStack)`、`AbstractDualCannonProjectile.setLifetime/getLifetime`。模型和贴图从 `CBCMS_JAR`（3.0.7）读，只放进测试 jar。飞行的弹把发射点、命中点写进 `giant-cbcms.log`。速度照 CBC 弹体那样在生成数据里精确发给客户端（原版包每轴截到 3.9 格/刻，仰 30° 的弹会画成 45°，11-17 修） |
| `stubs/VS2ReflectionHelper` | 只留 `isLiveMinecraftLevel` |
| `stubs/VsPhysics` | 没有 VS 船：`shipAt` 回 null，换算原样返回 |
| `stubs/CbcMsDualCannonProbe` | 真类读 CBCMS 弹药属性；这里一律用默认初速 8 |
| `anno/` | JetBrains `@Nullable` / `@NotNull` 只用于编译（正式构建由 Forge 开发依赖提供） |

所以：**我们自己的路径是运行已验（容器）；真 CBCMS 的炮弹是运行待验**（初速、引信、弹体模型朝向要在整合包里看）。

## 场景（`stubs/GiantImplTest.java.txt`，判据先写后跑）
炮朝北：
- 装弹机 3×3×4，动力输入在 (1,1)、(-1,1)，(1,1) 后面一台创造马达；
- 主轴 3 节（第 2 节管箍），8 管超宽钢管 × 3 节；
- 顶面供弹器，上面 11 块弹药箱共 44 发（每 3 发一发带碰炸引信）。

| 编号 | 做什么 | 判据 |
|---|---|---|
| P1 | 少一块外壳 → 补上 | 少一块时不成型，第一条提示含“还缺 1 块”；补上后成型，8 管、3 节 |
| P2 | 马达 100 → 256 rpm | 转子 25 rpm（4:1）；256 时封顶 30（8 管每秒 4 发，用户 11-17） |
| P3 | 给装弹机红石块 | 打出的轮数 = 替身造出的弹数；弹药库减少 = 打出 + 装弹机里；带引信的弹把引信交给了弹 |
| P4 | 拿掉红石 | 不再打 |
| P5 | 另一个动力输入后面接 128 rpm 马达 → 拿掉 | 转速不一致时转子停；拿掉后重新转 |
| P6 | 打破一节炮管占位 → 原处放回炮管 | 拆散；其余 23 节恢复成 CBCMS 方块；掉 1 个炮管物品和装弹机里的弹；放回后重新成型 |
| S1 | 存档前，主外壳的副本 + 记录用的假弹药来源（6 发）跑 400 刻 `GiantMaster.step` | 6 发全打出；空击声只在供弹时发现弹药库空了之后才有；扳机关掉后没有 |
| S2 | 客户端满速时 | 有转子循环声；音量 = 转速 / 上限，音调 = 0.5 + 0.5 × 转速 / 上限（容器没声卡，只验逻辑） |
| S3 | 进世界后客户端 | ROT-1 的 `rotary_cannon_burst_*` 和巨型炮的 `rotary_giant_spin*` / `fire_*`（GAU-8）都能解析到文件 |
| S4 | 客户端：开火中（12.75 s）/ 松扳机后（16.5 s） | 开火循环声在 / 已结束；`burstHold` 换算对 |
| R1 | 第二次运行（`GIANT_RELOAD=1`）读第一次存下的世界 | 和存档前一样：成型、8 管、装弹机里的弹数、弹药库弹数；转子仍被带动；炮管占位仍记着 CBCMS 炮管 |

P2（`GIANT_MOUNT=1`，同一门炮抬高 2 格，(0,-2,2) 炮座接口，下面真 CBC `cannon_mount`，用红石像玩家一样操作）：

| 编号 | 做什么 | 判据 |
|---|---|---|
| M0 | 炮座朝东（和炮管不同轴）时装 | 不装；提示含“不在一条轴上” |
| M1 | 炮座朝北，背面红石块 | 装配体 76 块（成型格 + 11 弹药库），世界里不剩、不掉东西 |
| M2 | 正面红石块 | 不接轴到封顶 30 rpm；打出 = 造出；弹药库减少 = 打出 + 炮膛里；弹方向 z≈−1、y≈0 |
| M3 | `setPitch(30)` | 弹方向 y 在 0.4–0.6，出膛高比平射高 1.5 格以上 |
| M4 | 留着弹停火，撤背面红石 | 原处落回、成型；炮膛 / 弹药库弹数和装配体里一样且都不为 0；24 个占位、接口都在 |
| M5 | 背面红石再给 | 再装成 76 块 |
| M6 | 同一刻 `onRedstoneUpdate` 15 再 0（TAOV 火控器） | 正好 4 发后停 |
| M7 | `insertShells` 6 发（`MountReload` 调的） | 模拟和实际剩余一致；弹药库加 min(6, 空位)；装配体存的方块数据和实际一致 |
| R2 | `GIANT_MOUNT=1 GIANT_RELOAD=1` 读 M 那次存下的世界（炮在炮座上） | 方块数、炮膛、弹药库弹数和存档前一样且不为 0；一个脉冲仍打 4 发 |

截图 `giant-1_one_missing` … `giant-8_reloaded`，P2 是 `giant-m1_on_mount` … `giant-m4_back_on_the_ground`。只看截图不够：渲染错误可能只在部分帧出现，用 `GIANT_VIDEO=1` 录像抽帧看。

## 跑
```
export RG=<TK-017 工作目录> CBCMS_JAR=<cbcms 3.0.7 jar>
bash tools/ai/rotary/realgame/giantimpl/build.sh.txt   # 编替身 mod + 真源码测试 mod，改 SRG 名
bash tools/ai/rotary/realgame/giantimpl/run.sh.txt     # Xvfb :97；GIANT_VIDEO=1 另录 $RG/giantimpl.mp4
GIANT_RELOAD=1 bash tools/ai/rotary/realgame/giantimpl/run.sh.txt   # 接着读上一次存下的世界（R1）
GIANT_MOUNT=1 bash tools/ai/rotary/realgame/giantimpl/run.sh.txt    # P2 CBC 火炮底座（M0–M7）
GIANT_MOUNT=1 GIANT_RELOAD=1 bash tools/ai/rotary/realgame/giantimpl/run.sh.txt   # 接着读（R2）
GIANT_MOUNT=1 GIANT_PROBE=1 bash tools/ai/rotary/realgame/giantimpl/run.sh.txt    # 另写 giant-angles.log：客户端画的炮管 / 弹头 / 航迹仰角
GIANT_MOUNT=1 GIANT_VIDEO=1 GIANT_AUDIO=1 bash tools/ai/rotary/realgame/giantimpl/run.sh.txt   # 连声音一起录
```
容器没有声卡。`GIANT_AUDIO=1` 让游戏用 OpenAL Soft 的“写 wav 文件”输出（`ALSOFT_CONF`，`drivers = wave`，按实时速度写），主音量开到 1，声音写到 `$RG/giant_audio.wav`；录像开始时间记在 `$RG/video_start.txt`。合成：声音相对录像的偏移 = `latest.log` 里 `OpenAL initialized on device Wave File Writer` 的时间 − 录像开始时间（11-17 实测 25.69 s，第一声炮响比画面闪光晚约 0.2 s，用 25.6 s），`ffmpeg -i 录像 -itsoffset 偏移 -i giant_audio.wav -map 0:v -map 1:a`。
```
```
运行时会把 `mods/` 里别的测试 jar（如 `giantshow.jar`）先挪开，跑完放回。跑的时候别改 `run.sh.txt`：bash 边跑边读脚本，改了收尾会出错（挪开的 jar 回不来、录像不收尾），要改先复制一份再跑。
