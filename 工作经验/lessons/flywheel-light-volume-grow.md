# 会动的结构部件发黑：Flywheel 光照体积变大后纹理不重建

- 状态：已验证（容器真 Forge 47.2.0 + Create 0.5.1.j（Flywheel 0.6.11）+ VS 2.3.0-beta.10，软件渲染）
- 适用范围：自己写 `ContraptionLighter` 且光盒尺寸会变的结构实体：扁平吊机部件 / 机械肢（`CranePartLighter`）；同样写法的还有 `RailCarriageLighter`（未改，归 CVBG）。最后核验 2026-11-16
- 检索词：部件发黑、结构黑块、`GL_INVALID_VALUE in glTexSubImage3D(xoffset 0 + width 16 > 8)`、`GPULightVolume.move`、`tickLightListener`
- 来源：[LIMB-1](../../docs/ai/tasks/2026-11-16-limb1-finger.md) 第 6 段；真机跑法 `tools/ai/limb/realgame/README.md`

## 事实与根因
- 现象：四根手指里东、北两根一弯就整根发黑，南、西正常；`latest.log` 从第一次弯曲那一刻起每帧刷 `glTexSubImage3D ... width 16 > 8`。
- Flywheel 0.6.11 `GPULightVolume`：3D 纹理只在构造器里 `glTexImage3D` 一次（RG8，尺寸 = 盒子取 2 的幂）；`move` 到不包含的盒子时换新盒子（2 的幂居中）、按新尺寸重采样光照，但上传永远是 `glTexSubImage3D` —— 新盒子比纹理大就每帧失败，部件一直用旧光照（黑）。
- Create 自己的 `NonStationaryLighter` 光盒尺寸恒定（结构的全朝向包围盒），所以不触发；`CranePartLighter`（RIG-7）按当前姿态取紧盒、上船还按已加载区块裁（RIG-S1），尺寸随姿态变。哪根变黑取决于新盒子是否还落在旧的 2 次幂盒子里（与方向有关）。

## 修复与无效尝试
- 修复：`client/FlwLightVolumeMove`：移动前用体积自己的 `bind()` 绑定纹理（旧尺寸的待传光照先传掉）、记下尺寸；`lightVolume.move(bounds)` 后尺寸变了就对绑定中的纹理按 Flywheel 构造器同样的格式重新 `glTexImage3D`；finally 里 `unbind()` 并恢复原纹理单元。`CranePartLighter.tickLightListener` 的移动包在这三步中间（`lightVolume.move(bounds)` 原行保留，吊机验收顺序不变）。
- 没采用：光盒固定成全朝向立方体（Create 的做法）——长吊臂超体积上限，且会破坏 RIG-S1“只取已加载区块”的裁剪。反射改 Flywheel 私有字段——不需要，公开的 bind/unbind 就够。
- 修复后同一场景：GL 错误 0，四根手指和船上那根全部正常着色（截图在真机跑法目录的 screenshots）。

## 下次如何验证
1. 按 `tools/ai/limb/realgame/README.md` 跑一轮；判据 `LIMB_TEST done: N pass, 0 fail` 且 `GL errors: 0`。
2. 看截图 `04`–`09`：弯曲中的部件颜色与静止时一致，无整段发黑。
3. 回归证据：把 `CranePartLighter` 换回直接 `lightVolume.move(bounds)` 再跑，GL 错误上百条、东/北手指发黑。

## 定位入口
`client/FlwLightVolumeMove`、`crane/rig/CranePartLighter.tickLightListener`、`crane/rig/CraneRigLightMath`；同病待查：`transition/rail/RailCarriageLighter`。
