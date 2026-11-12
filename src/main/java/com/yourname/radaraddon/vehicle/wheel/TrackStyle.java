package com.yourname.radaraddon.vehicle.wheel;

/**
 * 履带方块的行走机构样式（方块决定，不存 NBT；种类 / 物理参数仍按 {@link WheelKind}）。顶层类（渲染器 / 物理都用）。
 * <ul>
 *   <li>{@link #STANDARD}：原来的轻 / 重型履带（扭杆独立，可切平衡肘）；</li>
 *   <li>{@link #INTERLEAVE}：IL-1 重型交错负重轮履带（虎王式两排错开的双片钢缘轮）；</li>
 *   <li>{@link #CHRISTIE}：CH-1 克里斯蒂悬挂履带（轻 / 重各一）：大胶胎负重轮，履带断了 / 甩掉后负重轮直接驱动继续跑
 *       （{@link TrackDamage#flags(int, boolean, double, boolean, boolean)}），主动轮被打坏才停。</li>
 *   <li>{@link #VVSS}：VV-1 谢尔曼 VVSS 重型履带：整排强制平衡肘（{@link TrackBlockEntity#rowBogie}，扳手切不回扭杆），画成大支架 + 竖蜗卷弹簧
 *       （{@link TrackPose#vvss}）；默认不装侧裙。</li>
 *   <li>{@link #VVSS_BIG}：VB-1 大号谢尔曼 VVSS（配 0.75 半径大端轮）：物理同 {@link #VVSS}；画面上相邻两对 = 一大组（一组跨 4 格，
 *       {@link TrackPose#vvb}），自带下移 {@link TrackPose#VVB_DROP}。</li>
 *   <li>{@link #INTERLEAVE_BIG}：IB-1 大号交错负重轮（虎式，半径 12 px）：方块状态 {@code layers} 1–4（拿同一个方块点一下加一层），
 *       越多层阻尼越大（{@link TrackPose#ibDamp}）、方块越重（{@link TrackPose#ibMass}）；轮轴按 {@link TrackPose#ibLayout} 排满，
 *       自带下移 {@link TrackPose#IB_DROP}；不装侧裙 / 安装板、不做液气。</li>
 * </ul>
 */
public enum TrackStyle {
	STANDARD, INTERLEAVE, CHRISTIE, VVSS, VVSS_BIG, INTERLEAVE_BIG
}
