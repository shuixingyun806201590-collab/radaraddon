# ROT-2b 巨型转管机炮：容器真游戏测试（TK-017）

测的是**真源码**：`src/main/java/com/yourname/radaraddon/cannon/giant/**`、`compat/cbcms/CbcMsGiantShell.java`，以及真资源（方块状态、模型、贴图、掉落表、语言）。客户端是真 Forge 1.20.1 + Create 0.5.1.j + CBC 5.8.2，软件 GL。

## 替身（只在容器里）
| 替身 | 为什么 |
|---|---|
| `cbcmsstub/`：modid `cbcmoreshells`，三种钢单管炮管 + `normal_he_shell` | 1.20.1 没有带标准炮弹的 CBCMS 可下（Modrinth 只有 0.1.0）。替身的 ID、类名、我们调用的方法和真 CBCMS 一样：`DualCannonProjectileBlock.getAssociatedEntityType`、`getProjectile(Level, ItemStack)`、`AbstractDualCannonProjectile.setLifetime/getLifetime`。模型和贴图从 `CBCMS_JAR`（3.0.7）读，只放进测试 jar。飞行的弹把发射点、命中点写进 `giant-cbcms.log` |
| `stubs/VS2ReflectionHelper` | 只留 `isLiveMinecraftLevel` |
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
| P2 | 马达 180 → 256 rpm | 转子 45 rpm；256 时仍 45 |
| P3 | 给装弹机红石块 | 打出的轮数 = 替身造出的弹数；弹药库减少 = 打出 + 装弹机里；带引信的弹把引信交给了弹 |
| P4 | 拿掉红石 | 不再打 |
| P5 | 另一个动力输入后面接 128 rpm 马达 → 拿掉 | 转速不一致时转子停；拿掉后重新转 |
| P6 | 打破一节炮管占位 → 原处放回炮管 | 拆散；其余 23 节恢复成 CBCMS 方块；掉 1 个炮管物品和装弹机里的弹；放回后重新成型 |
| R1 | 第二次运行（`GIANT_RELOAD=1`）读第一次存下的世界 | 和存档前一样：成型、8 管、装弹机里的弹数、弹药库弹数；转子仍被带动；炮管占位仍记着 CBCMS 炮管 |

截图 `giant-1_one_missing` … `giant-8_reloaded`。只看截图不够：渲染错误可能只在部分帧出现，用 `GIANT_VIDEO=1` 录像抽帧看。

## 跑
```
export RG=<TK-017 工作目录> CBCMS_JAR=<cbcms 3.0.7 jar>
bash tools/ai/rotary/realgame/giantimpl/build.sh.txt   # 编替身 mod + 真源码测试 mod，改 SRG 名
bash tools/ai/rotary/realgame/giantimpl/run.sh.txt     # Xvfb :97；GIANT_VIDEO=1 另录 $RG/giantimpl.mp4
GIANT_RELOAD=1 bash tools/ai/rotary/realgame/giantimpl/run.sh.txt   # 接着读上一次存下的世界（R1）
```
运行时会把 `mods/` 里别的测试 jar（如 `giantshow.jar`）先挪开，跑完放回。跑的时候别改 `run.sh.txt`：bash 边跑边读脚本，改了收尾会出错（挪开的 jar 回不来、录像不收尾），要改先复制一份再跑。
