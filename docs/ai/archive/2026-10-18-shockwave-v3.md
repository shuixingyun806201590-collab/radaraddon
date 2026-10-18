# 常规爆炸冲击波 V3 返修

- Owner：GPT；D:/5-shockwave，feat/conventional-shockwave。V2基线 ed8d7185。未委派其他agent。
- 最新要求：去扎眼贴图烟圈/锅盖；破片持续落地后渐隐；高速细小橙色破片撞石/金属/木材有不同响应；水下以压力、浪花、水柱为主。补充：中/大爆炸仍需环形云烟，小爆炸可无。
- 交付偏好：沿用“不用测试、只上传GitHub”；进行源码自审、编译封存和独立视觉预览，不自动覆盖游戏包。网页不是Minecraft实机。
- 范围：ConventionalShockwave* / 新ConventionalDebris* / ConventionalCloudRingMesh；WariumBlastClient去重复旧碎片/烟迹；只改客户端展示。保留面包原版粒子、核弹、共用音爆粒子、伤害和协议；不碰共享NukeSpectacleRenderer。
- [V1/V2实现、失败反馈、构建与部署完整记录](../archive/2026-10-18-shockwave-v1-v2.md)。保留外部会话证据：2026-10-18 06:28 海猴合包 F9118378…（R2+V2，非纯98913BA5），备份 .bak-20261018-08E6B1E2；该画面被用户否定。

## V3 实现
- 删除球面纬线烟点、等角双层烟团、陆地着色平环。原PNG退出运行链；新的程序像素轮廓材质由六个不规则团簇、有限灰阶、柔边透明度组成，按随机烟柱分散、抬升、扩张和消退。
- 保留真实背景采样折射，不用白色球壳代替；大、中、小保持同视角区别。中大型power≥10新增连续环形云烟网格：厚薄/高度/半径不规则，翻卷材质、轮廓软化和独立淡出；小型和水下不出尘云环。
- 新独立客户端碎片池：20Hz推进、partial tick插值。高速橙色细丝与慢速碎块分开；完整线段扫掠已加载体素，重力/阻力/反弹/摩擦，碎块落地后保留并在末3秒淡出；总寿命通常12–17秒，晚落地至少再留6–9秒。不会随爆炸事件结束删掉。
- 支持世界方块和船体：VsPhysics做候选/坐标/法线转换；仅查已加载碰撞形状，不生实体、不加票、不施力。落在船上保存局部支点，跟随船移动；支撑方块消失恢复下落，船/区块不可用时渐隐。
- 首次碰撞生成有上限的子粒子：金属金橙火花、木质碎屑、其余粉尘；木屑/尘按方块MapColor着色。子粒子不递归产生更多子粒子，无新伤害。
- 水下不出地面烟尘或炽热碎片。深度衰减的压力前沿→真实水面处延迟喷溅→有弧度的渐窄水柱/水滴→回落泡沫和起伏破碎波峰；找不到已加载真实水面不伪造海平面。水滴实际接触水才生成泡沫。
- WariumBlastClient旧WARIUM_FRAG/SMOKE_SHRAPNEL/CRIT不再与新碎片叠加，避免仍看到旧2秒删粒子。水下跳过旧空气啸叫/集束小爆点；原爆炸声音、面包自身效果仍保持。
- 预算：1024运动粒子（主发射最多占720，给撞击留空间）、48爆炸事件、最近16展示、8折射；满额拒绝新增而非删除已有可见碎片。远距/最少粒子降细分与发射量。清世界释放状态。碰撞仅纯视觉，不是服务端弹丸命中链。

## 参考与美术取舍
- [Pedro Medeiros：Explosions, part 1](https://www.patreon.com/saint11/posts/explosions-part-7719254)：分别制作烟团与破片完整运动过程。本次借鉴分层和生命周期，未复制素材。
- [Saint11像素教程](https://saint11.art/blog/pixel-art-tutorials/)；[SNK官方Metal Slug历史](https://snk-corp.co.jp/anniversary/metalslug30th/history/)作为像素动作风格参考。
- [Godot官方碰撞子粒子](https://docs.godotengine.org/en/stable/tutorials/3d/particles/subemitters.html)：碰撞触发二次粒子且限制数量；本项目为自有Java实现，不依赖Godot。
- 压力/水锤仅作游戏视觉表达，不是流体工程仿真。水下保留原面包特效，因此完整游戏合成仍需用户看最终效果。

## 预览与验收界限
- [交互预览](../previews/conventional-shockwave.html)，时间轴0–18秒；四档共同镜头，2格人形、石墙/铁墙/木墙参照。
- [0.85秒](../previews/shockwave-v3-085s.png)、[8秒落地保留](../previews/shockwave-v3-8s.png)。网页用显式静态盒模拟碰撞，游戏代码查真实体素和船体；随机序列不同，不声称逐帧一致。
- 已在浏览器检查0.35/0.85/8/14秒画面和时间轴；修正烟团过扁、晚期过浓、水柱矩形端部。新环按用户补充加入，最终美术仍待用户验收。
- 初次compileJava通过（1分3秒）；最终reobfJar/封存记录见后续。
- 未执行自动化/游戏测试，未部署。仍待实机：木/石/金属撞击、移动/旋转船支点、深水/岸边、光影/Fabulous/辅助相机、密集多弹。MSAA目标继续跳过折射层，其余保留；未宣称光影兼容已验。

## V3交付记录
- 源码 `3fb61e5c076c` 已推 GitHub feat/conventional-shockwave。最终 reobfJar --offline 成功（3分41秒，含 sealCores）；jar commit一致、dirty=false、AES-GCM，f/r/p.dat齐全、无Work.class，新碰撞/粒子/云环五类及新shader齐全。
- 60318380 字节，SHA-256 `6954f1a9d43cdd387cd702c626d33a7c2171f1f9807aca6738e194c8426f0c23`。候选 `D:/5-shockwave/build/release-candidates/shockwave-v3-3fb61e5c/early-warning-1.0.0.jar`。
- 文档预算/链接与diff检查通过；独立预览保留0.85秒与8秒静帧。未运行自动化或Minecraft测试。2026-10-18 07:14 海猴盖 R2+V3 合包 `3D6CC53E…`（非纯 `6954F1A9`），备份 `.bak-20261018-F9118378`；须全退再进；画面仍待验。
