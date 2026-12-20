package com.yourname.radaraddon.vehicle.wheel;

import java.util.Arrays;

/**
 * M1 履带一格 GeckoLib 活动件骨骼的最终画面姿态（纯 Java，顶层类）：{@link TrackPose} 的轮子 / 扭杆姿态 + 只有渲染器知道的覆盖
 * （打坏的负重轮搭在下段履带上、打坏的轮子歪在轴上、端轮掉了只剩断轴）+ TR-6 F 平衡肘 + TR-6 R1 液气支柱。{@code client.TrackRenderer}
 * 逐骨骼照搬（{@link #NAMES}）；{@code tools/ai/test_track_assets.py} 逐值核对 {@code art/track/geometry.py render_pose}，并按模型几何断言
 * 每根画出来的臂（扭杆摆臂 / 诱导轮曲柄 / 内侧撑臂 / 平衡肘两臂）远端都在它那个轮子<b>画出来的</b>轮轴上（≤ 0.5 px）、每个枢轴都在安装板上
 * （液气降下来时由支柱接住），{@code art/track/animcheck.py} 扫同一组状态。
 * <p>
 * M1 根因（用户 10-30「摧毁后和原来的位置完全对不上」）：原来 TrackPose 把臂对准轮心之后，渲染器才把打坏的负重轮挪到下段履带上、把打坏的
 * 轮子绕轮心歪过去，臂没跟着重新对准：负重轮打坏后臂端在轮轴下 轻 1.68 / 重 2.24 px（再加歪 2.50 / 3.27 px）；端轮打坏歪过去后曲柄 0.89 / 1.11 px、
 * 撑臂 1.47 / 1.69 px。这里所有臂一律对准画出来的轮轴上它那一层的接点（歪的轮子按歪后的轴算），歪的方向离开自己的臂（{@link #tilt}）。
 * <p>
 * 模型空间同 TrackPose：原点 = 方块底面中心，车头 −Z，外侧 +X，px（左侧由渲染器绕 Y 转 180°，这里 z 已取反）。GeckoLib 骨骼变换
 * = (−posX, posY, posZ) + 枢轴 + Rz·Ry·Rx·缩放·(v − 枢轴)。
 */
public final class TrackBones {
	public static final String[] NAMES = {"road", "road_arm", "road_tbar", "road_strut", "idler", "idler_arm", "idler_tbar", "idler_boom",
			"idler_strut", "sprocket", "bogie_bracket", "bogie_arm_f", "bogie_arm_r", "bogie_spring", "bogie_strut", "il_a", "il_b", "il_beam_f",
			"il_beam_r", "il_arm", "ch_road", "vv_bracket", "vv_arm_f", "vv_arm_r", "vv_seat", "vv_spring", "vv_roller", "vv_road",
			"vvb_bracket", "vvb_arm_f", "vvb_arm_r", "vvb_seat", "vvb_roller", "vvb_road_f", "vvb_road_r",
			"ib1a", "ib2a", "ib2b", "ib3a", "ib3b", "ib4a", "ib4b", "ib_arm_a", "ib_arm_b", "ib_piv_a", "ib_piv_b"};
	public static final int ROAD = 0, ROAD_ARM = 1, ROAD_TBAR = 2, ROAD_STRUT = 3, IDLER = 4, IDLER_ARM = 5, IDLER_TBAR = 6, IDLER_BOOM = 7,
			IDLER_STRUT = 8, SPROCKET = 9, BOGIE_BRACKET = 10, BOGIE_ARM_F = 11, BOGIE_ARM_R = 12, BOGIE_SPRING = 13, BOGIE_STRUT = 14,
			IL_A = 15, IL_B = 16, IL_BEAM_F = 17, IL_BEAM_R = 18, IL_ARM = 19, CH_ROAD = 20, VV_BRACKET = 21, VV_ARM_F = 22, VV_ARM_R = 23,
			VV_SEAT = 24, VV_SPRING = 25, VV_ROLLER = 26, VV_ROAD = 27, VVB_BRACKET = 28, VVB_ARM_F = 29, VVB_ARM_R = 30, VVB_SEAT = 31,
			VVB_ROLLER = 32, VVB_ROAD_F = 33, VVB_ROAD_R = 34, IB_FIRST = 35, IB_LAST = 41, IB_ARM_A = 42, IB_ARM_B = 43, IB_PIV_A = 44, IB_PIV_B = 45;
	/** IB-1 L 层时外排（p = 0）/ 内排（p = 1）那只大轮的骨骼下标（geometry.ib_bone 同序：ib1a, ib2a, ib2b, …）；1 层没有内排 → −1。 */
	public static int ibBone(int layers, int p) {
		if (layers < 1 || layers > TrackPose.IB_MAX || p >= layers || p > 1) return -1;
		return layers == 1 ? IB_FIRST : IB_FIRST + 2 * layers - 3 + p;
	}
	/** IL-1 交错负重轮（{@link TrackPose#IL_DZ} 等，纯 Java 那边 TrackLoop 也要用，放在 TrackPose）。 */
	public static final double IL_DZ = TrackPose.IL_DZ, IL_BEAM_END = TrackPose.IL_BEAM_END;
	/** 不交错时的轮位（{@link TrackPose#ilLayout} 一格那份）：理想位、两只都画。 */
	private static final double[] IL_DEFAULT = {-TrackPose.IL_DZ, TrackPose.IL_DZ, 0.0, 0.0};
	/**
	 * 打坏的轮子歪在轴上多少 rad（≈ 原来外倾 0.2 + 前束 0.1 合起来），方向见 {@link #tilt}；顺轴往外滑多少 px（沿臂转的轴两边总有一半轮片往里，
	 * 臂宽 ±0.75 那一条最多往里 0.16 px，内侧轮片离臂只有 0.1 px；滑 0.2 后轮轴仍插在臂里 ≥ 0.3 px、臂远端离轮轴 ≤ 0.4 px）。
	 */
	public static final double DEAD_TILT = 0.22, DEAD_SLIDE = 0.2;
	/** 臂与轮轴的接点 x（相对安装板外侧面 px）：扭杆摆臂 / 曲柄 / 平衡肘臂中面（geometry.ARM_X 中点）、诱导轮内侧撑臂中面（BOOM_X 中点）。 */
	public static final double ARM_MID_X = 1.0, BOOM_MID_X = -1.6;

	/** posX 按 GeckoLib（模型里往 −posX 挪，只有打坏顺轴滑出的轮子不是 0）。 */
	public final double[] posX = new double[NAMES.length], posY = new double[NAMES.length], posZ = new double[NAMES.length],
			rotX = new double[NAMES.length], rotY = new double[NAMES.length], rotZ = new double[NAMES.length], scaleZ = new double[NAMES.length];
	public final boolean[] hidden = new boolean[NAMES.length];
	/** TR-6 H 端轮掉下车了：这个骨骼只画轮轴（断轴，NAMES 下标；−1 = 没有）。 */
	public int stub = -1;

	private TrackBones() {
		Arrays.fill(scaleZ, 1.0);
	}

	/**
	 * @param p            本格 {@link TrackPose}（减震 / 液气 / 端轮偏移 / 挡泥板已算进去）
	 * @param paired       TR-6 F 本格在平衡肘组里（不画扭杆摆臂 / 端头 / 支柱）
	 * @param bogie        组内车头格的 {@link TrackPose#bogie}（其余 null）
	 * @param roadDead     本格负重轮打坏（歪在轴上；搭在履带上见 roadRestPx）
	 * @param roadRestPx   打坏的负重轮搭在下段履带上的轮心高 px（排尾格按环带算；NaN = 照本格减震）
	 * @param endDead      本格端轮（诱导轮 / 主动轮）打坏（歪在轴上）
	 * @param endGone      本格端轮掉下车了（只剩断轴，不歪）
	 * @param sprocketTurn 主动轮跟履带板咬合的转角 rad（NaN = 按 TrackPose）
	 */
	public static TrackBones of(WheelKind kind, TrackPose p, boolean right, boolean paired, double[] bogie, boolean roadDead, double roadRestPx,
			boolean endDead, boolean endGone, double sprocketTurn) {
		return of(kind, p, right, paired, bogie, roadDead, roadRestPx, endDead, endGone, sprocketTurn, false, null, false);
	}

	/** 同下，不是克里斯蒂。 */
	public static TrackBones of(WheelKind kind, TrackPose p, boolean right, boolean paired, double[] bogie, boolean roadDead, double roadRestPx,
			boolean endDead, boolean endGone, double sprocketTurn, boolean interleave, double[] ilSlot) {
		return of(kind, p, right, paired, bogie, roadDead, roadRestPx, endDead, endGone, sprocketTurn, interleave, ilSlot, false);
	}

	/** 同下，不是 VVSS。 */
	public static TrackBones of(WheelKind kind, TrackPose p, boolean right, boolean paired, double[] bogie, boolean roadDead, double roadRestPx,
			boolean endDead, boolean endGone, double sprocketTurn, boolean interleave, double[] ilSlot, boolean christie) {
		return of(kind, p, right, paired, bogie, roadDead, roadRestPx, endDead, endGone, sprocketTurn, interleave, ilSlot, christie, false);
	}

	/**
	 * 同上，{@code interleave} = IL-1 本排是交错负重轮（不画 road / road_arm，画 il_*：两只轮跟负重轮同高同转角，打坏了只搭在履带上、不歪；
	 * 扭杆臂换成安装板那层的 il_arm，对准梁中点 = 负重轮心）；{@code ilSlot} = {@link TrackPose#ilLayout} 给本格的那份（null = 理想位）。
	 * 平衡肘组里的格不交错（保险）。{@code christie} = CH-1 克里斯蒂悬挂履带：ch_road（大胶胎负重轮，同 road 枢轴）照搬 road 的值，road 不画。
	 * {@code vvss} = VV-1 谢尔曼 VVSS 履带：{@code bogie} 是 {@link TrackPose#vvss} 的（画 vv_*，不画平衡肘那几根；液气支柱共用 bogie_strut）；
	 * vv_road（谢尔曼式辐条负重轮，同 road 枢轴）照搬 road 的值，road 不画。
	 */
	public static TrackBones of(WheelKind kind, TrackPose p, boolean right, boolean paired, double[] bogie, boolean roadDead, double roadRestPx,
			boolean endDead, boolean endGone, double sprocketTurn, boolean interleave, double[] ilSlot, boolean christie, boolean vvss) {
		return of(kind, p, right, paired, bogie, roadDead, roadRestPx, endDead, endGone, sprocketTurn, interleave, ilSlot, christie, vvss, true);
	}

	/**
	 * 同上，{@code vvRoller} = VV-3 上段履带压在这组的托带轮上（{@link TrackLoop#rollerUp}）：false → 托带轮 + 支臂（vv_roller / vv_seat）不画，
	 * 履带从上面过（两端端轮比悬挂高）。
	 */
	public static TrackBones of(WheelKind kind, TrackPose p, boolean right, boolean paired, double[] bogie, boolean roadDead, double roadRestPx,
			boolean endDead, boolean endGone, double sprocketTurn, boolean interleave, double[] ilSlot, boolean christie, boolean vvss,
			boolean vvRoller) {
		return of(kind, p, right, paired, bogie, roadDead, roadRestPx, endDead, endGone, sprocketTurn, interleave, ilSlot, christie, vvss, vvRoller,
				null, false);
	}

	/**
	 * 同上，VB-1 大号 VVSS：{@code vvBig} = 本格在大组里（vv_road 不画，两只大轮组头画）；{@code vvb} = 组头格的 {@link TrackPose#vvb}（其余 null）：
	 * 大支架 / 两臂 / 两只大轮 / 托带轮支臂 + 托带轮（vvb_*），只随玩家再加的下移（总下移 − {@link TrackPose#VVB_DROP}），大轮 / 托带轮按负重轮的地速滚。
	 */
	public static TrackBones of(WheelKind kind, TrackPose p, boolean right, boolean paired, double[] bogie, boolean roadDead, double roadRestPx,
			boolean endDead, boolean endGone, double sprocketTurn, boolean interleave, double[] ilSlot, boolean christie, boolean vvss,
			boolean vvRoller, double[] vvb, boolean vvBig) {
		return of(kind, p, right, paired, bogie, roadDead, roadRestPx, endDead, endGone, sprocketTurn, interleave, ilSlot, christie, vvss, vvRoller,
				vvb, vvBig, 0, null, null);
	}

	/**
	 * 同上，IB-1 大号交错负重轮：{@code ibLayers} = 整排层数（0 = 不是），{@code ibSlot} = {@link TrackPose#ibLayout} 给本格的那份
	 * {外排格内 z, 内排格内 z, 外排没有, 内排没有}，{@code ibLift} = {@link TrackLoop#ibLift} 本格两根轴的抬高（null = 0）。road / road_arm /
	 * road_tbar / road_strut 不画；ib{L}a / ib{L}b 照搬负重轮的高（+ 抬高）和滚转（按大轮放大，不歪：打坏了只搭在履带上），挪到各自的格内 z；
	 * 每根轴一根摇臂 + 摇臂轴（枢轴在轴前 IB_ARM_DZ、高 IB_PIV_Y − 玩家再加的下移），臂对准大轮轮心并沿臂拉伸。geometry.render_pose 同式。
	 */
	public static TrackBones of(WheelKind kind, TrackPose p, boolean right, boolean paired, double[] bogie, boolean roadDead, double roadRestPx,
			boolean endDead, boolean endGone, double sprocketTurn, boolean interleave, double[] ilSlot, boolean christie, boolean vvss,
			boolean vvRoller, double[] vvb, boolean vvBig, int ibLayers, double[] ibSlot, double[] ibLift) {
		return new TrackBones().update(kind,p,right,paired,bogie,roadDead,roadRestPx,endDead,endGone,
                sprocketTurn,interleave,ilSlot,christie,vvss,vvRoller,vvb,vvBig,ibLayers,ibSlot,ibLift);
    }

    /** Owned by a single renderer. Callers retaining a pose must continue to use of(). */
    public static TrackBones scratch() { return new TrackBones(); }

    public TrackBones update(WheelKind kind, TrackPose p, boolean right, boolean paired, double[] bogie, boolean roadDead, double roadRestPx,
			boolean endDead, boolean endGone, double sprocketTurn, boolean interleave, double[] ilSlot, boolean christie, boolean vvss,
			boolean vvRoller, double[] vvb, boolean vvBig, int ibLayers, double[] ibSlot, double[] ibLift) {
		TrackBones b = this;
        Arrays.fill(posX,0); Arrays.fill(posY,0); Arrays.fill(posZ,0);
        Arrays.fill(rotX,0); Arrays.fill(rotY,0); Arrays.fill(rotZ,0);
        Arrays.fill(scaleZ,1); Arrays.fill(hidden,false);
        stub=-1;
		boolean il = interleave && !paired;
		double cx = kind.anchorSide * 16.0, pl = TrackPose.plateFace(kind), hub = TrackPose.HUB_Y;
		// BE-1 这一头装着大端轮：小端轮 / 曲柄 / 撑臂 / 支柱都不画（大轮在大轮方块里画）
		boolean front = p.type == TrackPose.FRONT_END && p.big == 0, spr = (p.type == TrackPose.REAR_END || p.type == TrackPose.SINGLE) && p.big == 0;
		if (p.type != TrackPose.MID && endGone && p.big == 0) b.stub = front ? IDLER : SPROCKET;
		boolean endTilt = p.type != TrackPose.MID && endDead && !endGone && p.big == 0;
		// 负重轮：打坏的不进环带，搭在下段履带上（还没算到就照本格减震），歪在轴上（绕沿扭杆臂的轴，离开臂）
		double roadY = roadDead && p.road && Double.isFinite(roadRestPx) ? roadRestPx - hub : p.roadPosY;
		// IB-1 大号交错：扭杆枢轴不随自带的 IB_DROP（road_arm / road_tbar 不画，照算）
		boolean ibs = ibLayers > 0 && !il && !christie && !vvss && !paired;
		double ay = ibs ? p.roadArmPosY + TrackPose.IB_DROP : p.roadArmPosY;
		double len = TrackPose.armLen(kind), pz = p.roadArmPosZ - len, py = hub + TrackPose.armDy(kind) + ay;
		b.set(ROAD, roadY, 0.0, p.roadRotX, !p.road || il);
		// VV-3 VVSS 画小一号的轮、轮心低 VV_WHEEL_DY：歪的轴、扭杆臂接点都按小轮的轮心（IB-1 大轮轮心高 IB_DY）
		double vdy = vvss && !il && !christie ? TrackPose.VV_WHEEL_DY : ibs ? -TrackPose.IB_DY : 0.0;
		double[] rt = roadDead && !il && !ibs ? b.tilt(ROAD, pz, py - hub - roadY + vdy) : null;
		// TR-3 扭杆摆臂 + 端头：枢轴（骑在液气支柱上）→ 画出来的负重轮轴接点
		double[] j = joint(0.0, hub + roadY - vdy, pl + ARM_MID_X - cx, rt);
		boolean noArm = !p.road || paired;
		b.arm(ROAD_ARM, ay, p.roadArmPosZ, pz, py, j, len, noArm || il || ibs);
		b.arm(ROAD_TBAR, ay, p.roadArmPosZ, pz, py, j, len, noArm || ibs);
		b.scaleZ[ROAD_TBAR] = 1.0;
		// IL-1 交错：外排 / 内排两个轮位挪到 ilLayout 排的格内 z（右侧模型车头 −z；左侧模型 z 取反）；梁前后两半沿 z 拉到够着本格最前 /
		// 最后那个轮位（+IL_BEAM_OVER，至少 1 px）；一个轮位都没有的格不画梁和扭杆臂
		double mz = right ? 1.0 : -1.0;
		double[] ws = ilSlot == null ? IL_DEFAULT : ilSlot;
		boolean ha = !il || !p.road || ws[2] != 0.0, hb = !il || !p.road || ws[3] != 0.0, none = ha && hb;
		double lo = Math.min(ha ? Double.POSITIVE_INFINITY : ws[0], hb ? Double.POSITIVE_INFINITY : ws[1]);
		double hi = Math.max(ha ? Double.NEGATIVE_INFINITY : ws[0], hb ? Double.NEGATIVE_INFINITY : ws[1]);
		double lf = none ? 1.0 : Math.max(1.0, TrackPose.IL_BEAM_OVER - lo), lr = none ? 1.0 : Math.max(1.0, hi + TrackPose.IL_BEAM_OVER);
		b.set(IL_A, roadY, mz * ws[0] + IL_DZ, p.roadRotX, ha);
		b.set(IL_B, roadY, mz * ws[1] - IL_DZ, p.roadRotX, hb);
		b.set(IL_BEAM_F, roadY, lf * (1.0 - mz) / 2.0, 0.0, none);
		b.scaleZ[IL_BEAM_F] = lf / IL_BEAM_END;
		b.set(IL_BEAM_R, roadY, -lr * (1.0 - mz) / 2.0, 0.0, none);
		b.scaleZ[IL_BEAM_R] = lr / IL_BEAM_END;
		b.arm(IL_ARM, p.roadArmPosY, p.roadArmPosZ, pz, py, new double[]{0.0, hub + roadY}, len, none);
		// CH-1 克里斯蒂：大胶胎负重轮照搬负重轮的姿态（含打坏歪 / 顺轴滑出 / 搭在履带上），负重轮本身不画
		b.posX[CH_ROAD] = b.posX[ROAD];
		b.posY[CH_ROAD] = b.posY[ROAD];
		b.posZ[CH_ROAD] = b.posZ[ROAD];
		b.rotX[CH_ROAD] = b.rotX[ROAD];
		b.rotY[CH_ROAD] = b.rotY[ROAD];
		b.rotZ[CH_ROAD] = b.rotZ[ROAD];
		b.scaleZ[CH_ROAD] = b.scaleZ[ROAD];
		b.hidden[CH_ROAD] = b.hidden[ROAD] || !christie || il;
		// VV-1 谢尔曼式辐条负重轮：同上照搬
		b.posX[VV_ROAD] = b.posX[ROAD];
		b.posY[VV_ROAD] = b.posY[ROAD];
		// VV-3 成组的两只轮各往外挪 VV_WHEEL_DZ（组内车头那格往车头、后一格往车尾；左侧模型 z 取反）
		b.posZ[VV_ROAD] = b.posZ[ROAD] + (vvss && paired && !vvBig ? (bogie != null ? -1.0 : 1.0) * mz * TrackPose.VV_WHEEL_DZ : 0.0);
		b.rotX[VV_ROAD] = b.rotX[ROAD] + (TrackPose.roadRadius(kind) * 16.0 / TrackPose.VV_WHEEL_R - 1.0) * p.roadRotX;   // VV-3 小轮同地速滚
		b.rotY[VV_ROAD] = b.rotY[ROAD];
		b.rotZ[VV_ROAD] = b.rotZ[ROAD];
		b.scaleZ[VV_ROAD] = b.scaleZ[ROAD];
		b.hidden[VV_ROAD] = b.hidden[ROAD] || !vvss || il || christie || vvBig;   // VB-1 大组：两只大轮组头画
		// IB-1 大号交错：大轮照搬负重轮的高（+ 抬高）、滚转按大轮放大（不歪），挪到 ibLayout 的格内 z；每根轴一根摇臂 + 摇臂轴
		double[] isl = ibs && ibSlot != null ? ibSlot : new double[]{0.0, 0.0, 1.0, 1.0};
		double la = ibs && ibLift != null ? ibLift[0] : 0.0, lb = ibs && ibLift != null ? ibLift[1] : 0.0;
		boolean iva = ibs && p.road && isl[2] == 0.0, ivb = ibs && p.road && isl[3] == 0.0 && ibLayers >= 2;
		int bA = ibs ? ibBone(ibLayers, 0) : -1, bB = ibs ? ibBone(ibLayers, 1) : -1;
		double ibRoll = p.roadRotX * TrackPose.roadRadius(kind) * 16.0 / TrackPose.IB_R;
		for (int i = IB_FIRST; i <= IB_LAST; i++) {
			boolean a = i == bA, bb = i == bB;
			b.set(i, b.posY[ROAD] + (a ? la : bb ? lb : 0.0), mz * (a ? isl[0] : bb ? isl[1] : 0.0), ibRoll, !(a && iva || bb && ivb));
		}
		double pvy = TrackPose.IB_PIV_Y - (p.roadDrop - TrackPose.IB_DROP), ibLen = TrackPose.ibArmLen();
		for (int q = 0; q < 2; q++) {
			double o = isl[q], lift = q == 0 ? la : lb, pzm = mz * (o - TrackPose.IB_ARM_DZ);
			boolean vis = q == 0 ? iva : ivb;
			b.arm(q == 0 ? IB_ARM_A : IB_ARM_B, pvy - TrackPose.IB_PIV_Y, pzm + TrackPose.IB_ARM_DZ, pzm, pvy,
					new double[]{mz * o, hub + roadY + TrackPose.IB_DY + lift}, ibLen, !vis);
			b.set(q == 0 ? IB_PIV_A : IB_PIV_B, pvy - TrackPose.IB_PIV_Y, pzm + TrackPose.IB_ARM_DZ, 0.0, !vis);
		}
		if (christie || vvss || ibs) b.hidden[ROAD] = true;
		// 诱导轮（车头格）：曲柄（座夹在安装板上，骑液气支柱）+ 内侧撑臂（船体固定枢轴）各对准轮轴上自己那层的接点
		double iy0 = TrackPose.idlerY(kind), ihz = p.idlerPosZ - TrackPose.REST_Z, ihy = iy0 + p.idlerPosY;
		double ipz = TrackPose.idlerPivotZ(kind), iz = ipz + p.idlerArmPosZ, iy = iy0 + TrackPose.idlerPivotDy(kind) + p.idlerArmPosY;
		b.set(IDLER, p.idlerPosY, p.idlerPosZ, p.idlerRotX, !front);
		double[] it = endTilt && front ? b.tilt(IDLER, iz - ihz, iy - ihy) : null;
		double[] jc = joint(ihz, ihy, pl + ARM_MID_X - cx, it);
		b.arm(IDLER_ARM, p.idlerArmPosY, p.idlerArmPosZ, iz, iy, jc, ipz, !front);
		b.arm(IDLER_TBAR, p.idlerArmPosY, p.idlerArmPosZ, iz, iy, jc, ipz, !front);
		b.scaleZ[IDLER_TBAR] = 1.0;
		double[] jb = joint(ihz, ihy, pl + BOOM_MID_X - cx, it);
		b.arm(IDLER_BOOM, 0.0, p.boomPosZ, p.boomPosZ - TrackPose.BOOM_Z, iy0, jb, TrackPose.BOOM_Z, !front);
		// 主动轮：跟履带板咬合的转角（没有臂：歪的轴按车头方向）
		b.set(SPROCKET, p.sprocketPosY, p.sprocketPosZ, Double.isFinite(sprocketTurn) ? (right ? -sprocketTurn : sprocketTurn) : p.sprocketRotX, !spr);
		if (endTilt && spr) b.tilt(SPROCKET, -1.0, 0.0);
		// TR-6 F 平衡肘（组内车头格画整组）；TU-1 A 负重轮下移：整组跟负重轮往下平移
		boolean vv = vvss && bogie != null, nb = bogie == null || vv;
		double dr = p.roadDrop;
		b.set(BOGIE_BRACKET, nb ? 0.0 : down(bogie[0], dr), nb ? 0.0 : bogie[1], 0.0, nb);
		b.set(BOGIE_ARM_F, nb ? 0.0 : down(bogie[2], dr), nb ? 0.0 : bogie[3], nb ? 0.0 : bogie[4], nb);
		b.scaleZ[BOGIE_ARM_F] = nb ? 1.0 : bogie[5];
		b.set(BOGIE_ARM_R, nb ? 0.0 : down(bogie[6], dr), nb ? 0.0 : bogie[7], nb ? 0.0 : bogie[8], nb);
		b.scaleZ[BOGIE_ARM_R] = nb ? 1.0 : bogie[9];
		b.set(BOGIE_SPRING, nb ? 0.0 : down(bogie[10], dr), nb ? 0.0 : bogie[11], nb ? 0.0 : bogie[12], nb);
		b.scaleZ[BOGIE_SPRING] = nb ? 1.0 : bogie[13];
		// VV-1 / VV-2 谢尔曼 VVSS（同一组的位置，画法换成大支架 + 两臂 + 弹簧座 + 竖弹簧 + 托带轮）：支架在方块里，只随玩家再加的下移
		// （总下移 − 自带的 VV_DROP）整组往下；托带轮按负重轮的地速滚（同面速）
		double dv = dr - TrackPose.VV_DROP;
		b.set(VV_BRACKET, vv ? down(bogie[0], dv) : 0.0, vv ? bogie[1] : 0.0, 0.0, !vv);
		b.set(VV_ARM_F, vv ? down(bogie[2], dv) : 0.0, vv ? bogie[3] : 0.0, vv ? bogie[4] : 0.0, !vv);
		b.scaleZ[VV_ARM_F] = vv ? bogie[5] : 1.0;
		b.set(VV_ARM_R, vv ? down(bogie[6], dv) : 0.0, vv ? bogie[7] : 0.0, vv ? bogie[8] : 0.0, !vv);
		b.scaleZ[VV_ARM_R] = vv ? bogie[9] : 1.0;
		b.set(VV_SEAT, vv && vvRoller ? down(bogie[10], dv) : vv ? bogie[10] : 0.0, vv ? bogie[11] : 0.0, 0.0, !vv || !vvRoller);   // 不画的不下移（同 geometry.render_pose）
		b.rotY[VV_SEAT] = vv && vvRoller && !right ? Math.PI : 0.0;   // VV-3 托带轮支臂：左侧整组转了 180°，再转回来，托带轮仍在后面（不画时不转，同 geometry.render_pose）
		b.set(VV_SPRING, vv ? down(bogie[12], dv) : 0.0, vv ? bogie[13] : 0.0, vv ? bogie[14] : 0.0, !vv);
		b.scaleZ[VV_SPRING] = vv ? bogie[15] : 1.0;
		// VB-1 大号 VVSS 大组（组头格画）：同上，只随玩家再加的下移（总下移 − 自带的 VVB_DROP）；不画的不下移 / 不转（同 geometry.render_pose）
		boolean vb = vvss && vvBig && vvb != null;
		double dvb = dr - TrackPose.VVB_DROP, roll = p.roadRotX * TrackPose.roadRadius(kind) * 16.0;
		b.set(VVB_BRACKET, vb ? down(vvb[0], dvb) : 0.0, vb ? vvb[1] : 0.0, 0.0, !vb);
		b.set(VVB_ARM_F, vb ? down(vvb[2], dvb) : 0.0, vb ? vvb[3] : 0.0, vb ? vvb[4] : 0.0, !vb);
		b.scaleZ[VVB_ARM_F] = vb ? vvb[5] : 1.0;
		b.set(VVB_ARM_R, vb ? down(vvb[6], dvb) : 0.0, vb ? vvb[7] : 0.0, vb ? vvb[8] : 0.0, !vb);
		b.scaleZ[VVB_ARM_R] = vb ? vvb[9] : 1.0;
		b.set(VVB_SEAT, vb && vvRoller ? down(vvb[10], dvb) : vb ? vvb[10] : 0.0, vb ? vvb[11] : 0.0, 0.0, !vb || !vvRoller);
		b.rotY[VVB_SEAT] = vb && vvRoller && !right ? Math.PI : 0.0;
		b.set(VVB_ROLLER, vb && vvRoller ? down(vvb[12], dvb) : vb ? vvb[12] : 0.0, vb ? vvb[13] : 0.0, vb && vvRoller ? roll / TrackPose.VVB_ROLLER_R : 0.0,
				!vb || !vvRoller);
		b.set(VVB_ROAD_F, vb ? down(vvb[14], dvb) : 0.0, vb ? vvb[15] : 0.0, vb ? roll / TrackPose.VVB_WHEEL_R : 0.0, !vb);
		b.set(VVB_ROAD_R, vb ? down(vvb[16], dvb) : 0.0, vb ? vvb[17] : 0.0, vb ? roll / TrackPose.VVB_WHEEL_R : 0.0, !vb);
		b.set(VV_ROLLER, vv && vvRoller ? down(0.0, dv) : 0.0, vv ? bogie[1] * (8.0 + TrackPose.VV_ROLLER_DZ) / 8.0 : 0.0, vv && vvRoller ? p.roadRotX * TrackPose.roadRadius(kind) * 16.0 / TrackPose.VV_ROLLER_R : 0.0, !vv || !vvRoller);
		// TR-6 R1 液气支柱：扭杆 / 曲柄端头与平衡肘支架随液气往下平移，从安装板里伸一根支柱下去接住（TU-1 A 负重轮那两根跟着负重轮下移，
		// 方块与下移的负重轮之间不画吊架；曲柄那根在端轮上，不动）
		boolean strut = p.hydroPx > TrackPose.STRUT_MIN;
		double sl = strut ? p.hydroPx + TrackPose.STRUT_UP : 1.0, bh = bogie == null ? 0.0 : -bogie[0];
		b.set(ROAD_STRUT, down(0.0, dr), p.roadArmPosZ, TrackPose.STRUT_ROT, !strut || noArm || ibs);
		b.scaleZ[ROAD_STRUT] = sl;
		b.set(IDLER_STRUT, p.idlerArmPosY + p.hydroPx, p.idlerArmPosZ, TrackPose.STRUT_ROT, !strut || !front);
		b.scaleZ[IDLER_STRUT] = sl;
		b.set(BOGIE_STRUT, down(0.0, dr), bogie == null ? 0.0 : bogie[1], TrackPose.STRUT_ROT, bh <= TrackPose.STRUT_MIN);
		b.scaleZ[BOGIE_STRUT] = bh > TrackPose.STRUT_MIN ? bh + TrackPose.STRUT_UP : 1.0;
		return b;
	}

	/** TU-1 A 负重轮那一组的 posY 往下平移 dr px（dr = 0 原值逐位不动）。 */
	private static double down(double y, double dr) {
		return dr == 0.0 ? y : y - dr;
	}

	/**
	 * 轮心 (hz, hy) 的轮子上，离轮心 dx px（沿轮轴，往里为负）那一点画出来在哪 (z, y)；t = {@link #tilt} 返回的 {R10, R20}（null = 不歪）。
	 * 顺轴滑出不改 y / z。
	 */
	public static double[] joint(double hz, double hy, double dx, double[] t) {
		if (t == null) return new double[]{hz, hy};
		return new double[]{hz + dx * t[1], hy + dx * t[0]};
	}

	private void set(int i, double y, double z, double rx, boolean hide) {
		posY[i] = y;
		posZ[i] = z;
		rotX[i] = rx;
		hidden[i] = hide;
	}

	/**
	 * M1 打坏的轮子歪在轴上：绕轮心、绕 y-z 面里沿臂方向（轮心 → 臂枢轴 (dz, dy)）的轴转 {@link #DEAD_TILT}，上沿往外（外倾），并顺轴往外滑
	 * {@link #DEAD_SLIDE}。沿臂那一条不动、臂那一层的轮轴接点挪到轮片往外走的那一边 → 内侧轮片不切进臂（原来固定 rotZ −0.2 / rotY +0.1：
	 * 右侧负重轮前缘往里切臂 0.5 px、诱导轮下缘往里切曲柄，马克外形 0.8 px）。转动 = Rz(rotZ)·Ry(rotY)·Rx(Δ)（ZYX 分解，Δ 并进滚转相位，看不出）。
	 * 返回轮轴 (1, 0, 0) 转到的 {y, z}。
	 */
	private double[] tilt(int i, double dz, double dy) {
		double n = Math.hypot(dz, dy), uz = n > 1e-9 ? dz / n : -1.0, uy = n > 1e-9 ? dy / n : 0.0;
		double th = uz <= 0.0 ? DEAD_TILT : -DEAD_TILT, s = Math.sin(th), c = Math.cos(th);
		rotX[i] += Math.atan2((1.0 - c) * uy * uz, c + (1.0 - c) * uz * uz);
		rotY[i] = Math.asin(s * uy);
		rotZ[i] = Math.atan2(s * uz, c);
		posX[i] = -DEAD_SLIDE;
		return new double[]{s * uz, -s * uy};
	}

	/** 臂骨骼（建模：枢轴起沿 +z 长 length）：枢轴 (pz, py) 转到指向接点 j 并沿臂拉伸。 */
	private void arm(int i, double y, double z, double pz, double py, double[] j, double length, boolean hide) {
		set(i, y, z, TrackPose.aimRot(pz, py, j[0], j[1]), hide);
		scaleZ[i] = TrackPose.aimScale(pz, py, j[0], j[1], length);
	}
}
