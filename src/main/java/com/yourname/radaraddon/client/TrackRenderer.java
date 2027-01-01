package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderSystem;
import software.bernie.geckolib.util.RenderUtils;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.yourname.radaraddon.vehicle.wheel.CarTireBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackBones;
import com.yourname.radaraddon.vehicle.wheel.TrackDamage;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import com.yourname.radaraddon.vehicle.wheel.TrackLoopCache;
import com.yourname.radaraddon.vehicle.wheel.TrackPlates;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vehicle.wheel.WheelKind;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * TR-1/TR-2 履带渲染：安装板 / 侧裙 / 挡泥板是方块模型（按格种类、左右、拆没拆侧裙的变体）；这里画
 * ① Create 原版半截轴（内侧面 → 安装板里，沿轴向缩放）；
 * ② GeckoLib 活动件，骨骼由 {@link TrackPose} 驱动：{@code road}（双负重轮）、{@code idler}（诱导轮，车头格，含扳手偏移）、
 * {@code sprocket}（主动轮，车尾格 / 单独一格，含扳手偏移）；TR-3 扭杆 {@code road_arm / road_tbar}（拖曳臂 + 端头）、
 * {@code idler_arm / idler_tbar}（诱导轮曲柄）、{@code idler_boom}（诱导轮内侧撑臂），臂转到指向轮心并沿臂拉伸；TR-6 F 平衡肘：成组的两格
 * 不画扭杆臂，组内车头格画 {@code bogie_bracket}（支架）/ {@code bogie_arm_f}、{@code bogie_arm_r}（两臂，转到各自轮心并拉伸）/
 * {@code bogie_spring}（弹簧，随两臂张开伸缩），姿态 {@link TrackPose#bogie}；VV-1 谢尔曼 VVSS 方块换成 {@code vv_*}（{@link TrackPose#vvss}）；
 * ③ 整圈履带：只有排尾格画，按各格当前减震与两端端轮偏移求 {@link TrackLoop} 环带，把唯一的 {@code link} 骨骼沿环带
 * 重复画 N 次（{@link #renderRecursively}），每块用它所在那一格的光照。其他格把 {@code link} 藏起来。
 * 模型按右侧履带做（外侧 +X）；左侧绕 Y 转 180°（{@link #getFacing}）。骨骼名见 {@code art/track/README.md}。
 * TR-6 H 端轮掉下车（{@link TrackBlockEntity#endGone}）：那格的 {@code idler} / {@code sprocket} 骨骼只画轮轴（断轴，{@link #renderCubesOfBone}），
 * 环带那头换成松垂折回圆（{@link TrackLoop} 缺端轮那一版），上段塌、不跟驱动张力。
 * TU-1 A 负重轮整排下移 D（{@link TrackBlockEntity#dropPx}）：负重轮 / 扭杆摆臂 / 端头 / 平衡肘 / 液气支柱往下 D（{@link TrackPose} 带 drop、
 * {@link TrackBones}），诱导轮 / 主动轮连同曲柄、撑臂留在方块上；环带在下移了的环带系里求（端轮 dy = {@link TrackPose#loopDy}），摆好的板往下 D 画
 * 回方块系。方块模型（安装板 / 侧裙 / 挡泥板）与 Create 半截轴不动，方块与下移的负重轮之间不画吊架（用户要把方块埋进车体）。
 */
public class TrackRenderer extends GeoBlockRenderer<TrackBlockEntity> {
    private final TrackBones scratchBones = TrackBones.scratch();
    private long traceStart;
    private TrackPlateCache plates;
    private long leadShip;

    /** Render-thread snapshots only. Cumulative, read by the benchmark into caller-owned storage. */
    public static void trackStats(long[] out) {
        out[0] = TrackPlateCache.rows;
        out[1] = TrackPlateCache.layoutNs;
        out[2] = TrackPlateCache.layouts;
        out[3] = TrackPlateCache.layoutHits;
        out[4] = TrackPlateCache.meshBuilds;
        out[5] = TrackPlateCache.admitted;
        out[6] = TrackPlateCache.denied;
        out[7] = TrackPlateCache.leafHits;
        out[8] = TrackPlateCache.leafUpdates;
        out[9] = TrackPlateCache.drawNs;
        out[10] = TrackPlateCache.links;
        out[11] = TrackPlateCache.solves;
        out[12] = TrackPlateCache.exactSolves;
        out[13] = TrackPlateCache.farRows;
        out[14] = TrackPlateCache.meshNs;
    }

	/** 本帧要画的履带板（排尾格的 preRender 填，renderRecursively 用；渲染线程单线程）。 */
	private int linkCount;
	/** TR-5 本帧这一排由断带链条画（{@link TrackUnwindView}）。 */
	private final TrackUnwindView unwindView = new TrackUnwindView();
	private boolean unwindDrawn;
	private double[] linkY = new double[64], linkZ = new double[64], linkRot = new double[64];
	/** WP-1 P2 插值用：上一 tick 那条环带（A）摆出来的板。 */
	private double[] prevY = new double[64], prevZ = new double[64], prevRot = new double[64];
	private int[] linkLight = new int[64];
	private int[] cellLight = new int[8];
	private final double[][][] lifts = new double[66][][];
	private final boolean[][] missing = new boolean[66][];
	/** TR-4 损伤画面：本帧各块履带板明暗 / 断口拿掉的板；本格负重轮、端轮明暗（耐久越低越暗，打坏 = 焦黑）。 */
	private float[] linkShade = new float[64];
	private boolean[] linkHide = new boolean[64];
	private double[] cellBelt = new double[8];
	private float roadShade = 1f, endShade = 1f;
	/** TR-6 H 本格端轮掉了：这个骨骼只画轮轴（null = 照常）。 */
	@Nullable
	private String stubBone;
	/** 断口两头在上段往上翘 / 在弧上往下垂最多 rad；断口拿掉几块板（打坏的轮子怎么歪见 {@link TrackBones#DEAD_TILT}）。 */
	private static final double CURL = 0.5, HANG = 1.2;
	private static final int GAP_LINKS = 2;

	private static final boolean FAST = !Boolean.getBoolean("radaraddon.disableTrackMesh");
	private static final java.util.IdentityHashMap<BakedGeoModel, BoneCache> models = new java.util.IdentityHashMap<>();
	private static BakedGeoModel warmLight, warmHeavy;
	private static int nextBone;
	private static final String[] STOCK_PARTS = {"link", "road", "sprocket", "idler",
			"road_tbar", "road_arm", "idler_tbar", "idler_arm", "idler_boom", "road_strut", "idler_strut"};
	private RenderType trackType;
	private ResourceLocation lastTexture;

	static void clear() {
		models.clear();
		warmLight = warmHeavy = null;
		nextBone = 0;
	}

	// Client thread, after GeckoLib publishes its baked resources. Build one rigid
	// template at a time. No game world, fake BE or off-thread GPU access needed.
	static void prepareTemplates() {
		if (!FAST || !software.bernie.geckolib.GeckoLib.hasInitialized) return;
		var baked = software.bernie.geckolib.cache.GeckoLibCache.getBakedModels();
		BakedGeoModel light = baked.get(TrackGeoModel.LIGHT), heavy = baked.get(TrackGeoModel.HEAVY);
		if (light != warmLight || heavy != warmHeavy) {
			models.clear();
			warmLight = light;
			warmHeavy = heavy;
			nextBone = 0;
		}
		// Both distances share a source bone. Leave nonstandard suspension lazy.
		if (nextBone >= 2 * STOCK_PARTS.length) return;
		BakedGeoModel model = (nextBone & 1) == 0 ? light : heavy;
		String name = STOCK_PARTS[nextBone++ / 2];
		if (model == null) return;
		BoneCache cache = models.computeIfAbsent(model, BoneCache::new);
		GeoBone bone = model.getBone(name).orElse(null);
		if (bone != null && cache.opaque && !bone.getCubes().isEmpty()
				&& bone.getCubes().size() <= 40 && bone.getChildBones().isEmpty() && cache.mesh(bone) != null)
			cache.distantMesh(bone);
	}
	private BoneCache current;
	private boolean perspectiveCull, farRow;
    private int lod;
	// Render-thread scratch. Only rigid leaves use this, so no nested calls can overwrite a parent.
	private final PoseStack leaf = new PoseStack();
	private final org.joml.Quaternionf turn = new org.joml.Quaternionf();
	private final org.joml.Matrix4f eye = new org.joml.Matrix4f();
	private static final boolean CULL = !Boolean.getBoolean("radaraddon.disableTrackBackfaces");

	private static final class BoneCache {
		final GeoBone[] bones = new GeoBone[TrackBones.NAMES.length];
		final GeoBone link;
		final java.util.IdentityHashMap<GeoBone, TrackRigidMesh> meshes = new java.util.IdentityHashMap<>();
		final boolean opaque;
		final java.util.IdentityHashMap<GeoBone, TrackRigidMesh> distant = new java.util.IdentityHashMap<>();
		TrackRigidMesh distantMesh(GeoBone bone) {
			TrackRigidMesh result = distant.get(bone);
			if (result != null) return result;
			var cubes = bone.getCubes();
			int n = cubes.size();
			String name = bone.getName();
			// The stock link starts with its shoe. Wheels start with both four-box octagonal rims.
			int keep = bone == link && n == 4 && cubes.get(0).size().x() >= 8 ? 1 :
					(("road".equals(name) || "idler".equals(name)) && n == 15
					 || "sprocket".equals(name) && (n == 31 || n == 39)) ? 8 : n;
			result = keep == n ? mesh(bone) : build(cubes.subList(0, keep), true);
			if (result != null) distant.put(bone, result);
			return result;
		}
		BoneCache(BakedGeoModel model) {
			for (int i = 0; i < bones.length; i++) bones[i] = model.getBone(TrackBones.NAMES[i]).orElse(null);
			link = model.getBone("link").orElse(null);
			opaque = originalTexture();
		}
		private static boolean originalTexture() {
			try (var in = net.minecraft.client.Minecraft.getInstance().getResourceManager().open(TrackGeoModel.TEXTURE)) {
				byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(in.readAllBytes());
				return java.util.HexFormat.of().formatHex(digest).equals("01aae62ad74f9951351fd9eb581a844df8cb3c4085f897f34f225f3f085abdb5");
			} catch (java.io.IOException | java.security.NoSuchAlgorithmException ignored) { return false; }
		}
		private static TrackRigidMesh build(java.util.List<GeoCube> cubes, boolean opaque) {
			long start = System.nanoTime();
			TrackRigidMesh result = new TrackRigidMesh(cubes, opaque);
			TrackPlateCache.meshBuilds++;
			TrackPlateCache.meshNs += System.nanoTime() - start;
			return result;
		}
		TrackRigidMesh mesh(GeoBone bone) {
			if (!meshes.containsKey(bone)) {
				for (GeoCube cube : bone.getCubes()) {
					if (cube.size().x() == 0 || cube.size().y() == 0 || cube.size().z() == 0) {
						meshes.put(bone, null);
						return null;
					}
				}
				meshes.put(bone, build(bone.getCubes(), opaque));
			}
			return meshes.get(bone);
		}
	}

	public TrackRenderer(BlockEntityRendererProvider.Context ctx) {
		super(new TrackGeoModel());
	}

	@Override
	protected Direction getFacing(TrackBlockEntity be) {
		BlockState s = be.getBlockState();
		Direction f = s.hasProperty(TrackBlock.FACING) ? s.getValue(TrackBlock.FACING) : Direction.NORTH;
		return be.rightSide() ? f : f.getOpposite();
	}

	@Override
	public void preRender(PoseStack poseStack, TrackBlockEntity be, BakedGeoModel model,
			@Nullable MultiBufferSource bufferSource, @Nullable VertexConsumer buffer, boolean isReRender,
			float partialTick, int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		traceStart = com.yourname.radaraddon.debug.CombatPerfProbe.start();
        plates = null;
        leadShip = -1;
        if (!isReRender && be.isLeader()
                && com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(be.getLevel())) {
            Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(be.getLevel(), be.getBlockPos());
            leadShip = com.yourname.radaraddon.vs2.VsPhysics.shipId(ship);
            if (traceStart != 0) com.yourname.radaraddon.debug.CombatPerfProbe.trackHull(leadShip);
        }
        BlockState s = be.getBlockState();
		boolean front = s.hasProperty(TrackBlock.FRONT) && s.getValue(TrackBlock.FRONT);
		boolean back = s.hasProperty(TrackBlock.BACK) && s.getValue(TrackBlock.BACK);
		// 轮子转角按连续的行驶距离；履带板按排尾格的板相位摆（layoutLoop，TR-6 H R1 ③），主动轮跟板咬合（sprocketTurn）
		double dist = be.wheelDistance(partialTick);
		TrackPose p = TrackPose.of(be.kind(), be.renderCompression(partialTick), dist, be.rightSide(), front, back, be.endDy(), be.endDz(),
				skirt(s), be.renderHydro(partialTick), be.activeDrop(), be.bigCode());
		// TR-6 F 平衡肘：成组的两格不画扭杆臂；组内车头格画整组（后一格的轮心按它自己的画面减震 / 液气）
		// VV-1 / VV-2 谢尔曼 VVSS：同一组换成大支架 + 竖弹簧 + 托带轮（TrackPose.vvss）；画面按静态配对（打坏的轮子照旧挂在组里，支架在船体上）
		boolean vv = vvss(s);
		// BE-1 VVSS 端格挂着大端轮（照画负重轮）也参加成组（vvMate 按 vvRange 判）
		TrackBlockEntity mate = vv ? (p.type == TrackPose.SINGLE ? null : be.vvMate()) : p.type != TrackPose.MID ? null : be.bogieMate();
		boolean bogieLead = mate != null && mate.rowIndex() > be.rowIndex();
		// TU-1 A 平衡肘按本格减震（p.roadPosY 已减了下移；整组下移在 TrackBones）
		double uF = p.roadDrop == 0.0 ? p.roadPosY : p.roadPosY + p.roadDrop;
		double uR = bogieLead ? TrackPose.lift(be.kind(), mate.renderCompression(partialTick), mate.renderHydro(partialTick)) : 0.0;
		// VB-1 大号 VVSS：相邻两对 = 一大组（组头格画大支架 + 两臂 + 两只大轮 + 托带轮，两只大轮 = 各对两格画面减震的平均）；凑不成的照小号
		int bigLead = vv ? be.vvbLead() : -1;
		double[] bg = !bogieLead || bigLead >= 0 ? null : vv ? TrackPose.vvss(be.kind(), uF, uR, be.rightSide())
				: TrackPose.bogie(be.kind(), uF, uR, be.renderHydro(partialTick), mate.renderHydro(partialTick), be.rightSide());
		double[] vvb = bigLead >= 0 && bigLead == be.rowIndex() ? vvbPose(be, partialTick, uF) : null;
		// TR-4 打坏的负重轮 / 端轮：歪在轴上、焦黑；其余按耐久变暗。TR-5 打坏的负重轮搭在下段履带上（排尾格算的高）；TR-6 H 端轮掉了只剩断轴。
		// M1 所有骨骼（含这些覆盖，臂对准画出来的轮轴）由纯 Java 的 TrackBones 算，这里逐个照搬（骨骼是同一模型共用的，每格都重设）
		boolean roadDead = !(be.roadHp() > 0), endDead = p.type != TrackPose.MID && !(be.endHp() > 0);
		roadShade = shade(be.roadHp());
		endShade = shade(be.endHp());
		// IL-1 重型交错负重轮履带（方块决定，种类仍是重型）：虎王式两排错开的双片轮，轮位按整排排（ilSlot）
		boolean il = interleave(s);
		// IB-1 大号交错负重轮：整排最少的层数、本格的大轮轴（ibSlot）、排尾格按本帧环带写的抬高
		int ibL = be.ibLayers();
		TrackBones b = scratchBones.update(be.kind(), p, be.rightSide(), mate != null, bg, roadDead, be.lostRestPx(), endDead, be.endGone(),
				be.sprocketTurn(partialTick), il, il ? ilSlot(be) : null, christie(s), vv, be.vvRollerUp(), vvb, bigLead >= 0,
				ibL, ibL > 0 ? ibSlot(be) : null, be.ibLift());
		if (models.size() >= 4 && !models.containsKey(model)) models.clear();
		current = FAST ? models.computeIfAbsent(model, BoneCache::new) : null;
		perspectiveCull = CULL && current != null && current.opaque
				&& com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(be.getLevel()) && !ShaderPipelineCompat.packInUse()
				&& !ShaderPipelineCompat.shadowPass();
		farRow = false;
            lod = 0;
		if (perspectiveCull) {
			var projection = RenderSystem.getProjectionMatrix();
			if (projection.m23() == -1f && projection.m33() == 0f) {
				eye.set(RenderSystem.getModelViewMatrix()).mul(poseStack.last().pose());
				float scale = (float) Math.sqrt(eye.m02()*eye.m02() + eye.m12()*eye.m12() + eye.m22()*eye.m22());
				// Account for optics/FOV, scaled ships and the closer end of the belt.
				float distance = scale>0 ? (-eye.m32()/scale-be.rowCells())/Math.max(1f,Math.abs(projection.m11())/1.42f) : 0;
                lod = distance>76 ? 2 : distance>28 ? 1 : 0;
                farRow = lod!=0;
			}
		}
		for (int i = 0; i < TrackBones.NAMES.length; i++)
			apply(current == null ? model.getBone(TrackBones.NAMES[i]).orElse(null) : current.bones[i], b, i);
		stubBone = b.stub < 0 ? null : TrackBones.NAMES[b.stub];
		if (!isReRender) {
			linkCount=0;
			if (be.isLeader()) {
				long started = traceStart!=0 ? System.nanoTime() : 0L;
				linkCount=layoutRow(be,partialTick,packedLight);
				TrackPlateCache.rows++;
				if (farRow) TrackPlateCache.farRows++;
				if (started!=0) TrackPlateCache.layoutNs += System.nanoTime()-started;
			}
		}
		bone(current == null ? model.getBone("link").orElse(null) : current.link, 0.0, 0.0, 0.0, linkCount == 0);
		super.preRender(poseStack, be, model, bufferSource, buffer, isReRender, partialTick,
				packedLight, packedOverlay, red, green, blue, alpha);
	}

	/**
	 * Create 原版半截轴（内侧面 → 安装板里 1 px，沿轴向缩到 {@link TrackPose#shaftScale}，不从板外侧伸出来）；GeckoLib 弹出自己的变换后调用，
	 * 此时是方块本地坐标（同 CarTireRenderer）。沿转轴缩放与绕转轴旋转可交换，转动画面不变。
	 */
	@Override
	public void renderFinal(PoseStack poseStack, TrackBlockEntity be, BakedGeoModel model, MultiBufferSource bufferSource,
			@Nullable VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		if (traceStart != 0) {
            com.yourname.radaraddon.debug.CombatPerfProbe.end(com.yourname.radaraddon.debug.CombatPerfProbe.TRACK_NS, traceStart);
            traceStart = 0;
        }
        super.renderFinal(poseStack, be, model, bufferSource, buffer, partialTick, packedLight, packedOverlay, red, green, blue, alpha);
		current = null;
		plates = null;
		BlockState state = be.getBlockState();
		if (bufferSource == null || !(state.getBlock() instanceof TrackBlock)) return;
		Direction in = CarTireBlock.inboard(state);
		float s = (float) TrackPose.shaftScale(be.kind());
		float fx = 0.5f + 0.5f * in.getStepX(), fz = 0.5f + 0.5f * in.getStepZ();
		// This is the final leaf, and Create consumes both matrices immediately.
		leaf.last().pose().set(poseStack.last().pose());
		leaf.last().normal().set(poseStack.last().normal());
		leaf.translate(fx, 0.0f, fz);
		leaf.scale(in.getAxis() == Direction.Axis.X ? s : 1.0f, 1.0f, in.getAxis() == Direction.Axis.Z ? s : 1.0f);
		leaf.translate(-fx, 0.0f, -fz);
		KineticBlockEntityRenderer.renderRotatingBuffer(be,
				CachedBufferer.partialFacing(AllPartialModels.SHAFT_HALF, state, in),
				leaf, bufferSource.getBuffer(RenderType.solid()), packedLight);
	}

	/**
	 * 排尾格：读整排各格的减震与两端端轮偏移，求环带，把 N 块履带板（右侧坐标 → 本格模型空间，左侧 z / 角取反）存进本帧数组；
	 * 每块的光照取它正上方那一格。返回块数。TR-6 H R1 ③ 板按排尾格的板相位摆（第 k 块 = 服务端记耐久的第 k 块），按各自耐久变暗、跟着履带走。
	 */
	private int layoutRow(TrackBlockEntity be,float partial,int light) {
        if (current==null || leadShip<=0 || be.unwind()!=null)
            return layoutLoop(be,partial,light);
        int n=be.rowCells();
        if (n<1 || n>16) return layoutLoop(be,partial,light);
        long stamp=MunitionFrameClock.frameNanos();
        double phase=be.renderPhase(partial);
        long key=(leadShip*31+n)*31+be.activeDrop();
        key=key*31+be.loopOpts(n==1 ? be : be.rowCell(0));
        if (cellLight.length<n) cellLight=new int[n];
        if (cellBelt.length<n) cellBelt=new double[n];
        for (int i=0;i<n;i++) {
            TrackBlockEntity cell=i==n-1 ? be : be.rowCell(i);
            if (cell==null || cell.beltOff() || cell.endGone() || !(cell.roadHp()>0)
                    || !(cell.beltHp()>0) || !(cell.endHp()>0)) return layoutLoop(be,partial,light);
            double lift=TrackPose.lift(be.kind(),cell.renderCompression(partial),cell.renderHydro(partial));
            key=key*31+System.identityHashCode(cell.getBlockState());
            key=key*31+cell.endDy();
            key=key*31+cell.endDz();
            key=key*31+Math.round(lift*(lod==0 ? 256 : 16));
            cellBelt[i]=cell.beltHp();
        }
        var row=TrackPlateCache.existing(be);
        int count=row==null ? 0 : row.reusable(key,phase,stamp,lod);
        if (count>0 && count<=linkY.length) {
            plates=TrackPlateCache.row(be,leadShip,stamp,count);
            if (plates!=null) {
                plates.restore(linkY,linkZ,linkRot);
                unwindDrawn=false;
                for (int i=0;i<n;i++) {
                    var cell=i==n-1 ? be : be.rowCell(i);
                    cellLight[i]=cell==null || cell.getLevel()==null ? light : LevelRenderer.getLightColor(cell.getLevel(),cell.getBlockPos());
                }
                double sign=be.rightSide() ? 1 : -1;
                for (int k=0;k<count;k++) {
                    int index=cellOf(linkZ[k]*sign,n);
                    linkLight[k]=cellLight[index];
                    linkShade[k]=shade(Math.min(be.leaderPlateHp(k),cellBelt[index]));
                    linkHide[k]=false;
                }
                return count;
            }
        }
        count=layoutLoop(be,partial,light);
        if (plates!=null && count>0 && !unwindDrawn) plates.remember(key,phase,stamp,count,linkY,linkZ,linkRot);
        return count;
    }

    private int layoutLoop(TrackBlockEntity be, float partial, int ownLight) {
		WheelKind kind = be.kind();
		int n = Math.max(1, be.rowCells());
		boolean live = com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(be.getLevel());
		if (n < lifts.length && lifts[n] == null) {
			lifts[n] = new double[3][n];
			missing[n] = new boolean[n];
		}
		double[][] samples = n < lifts.length ? lifts[n] : new double[3][n];
		double[] us = samples[0], usA = samples[1], usB = samples[2];
		if (cellLight.length < n) cellLight = new int[n];
		if (cellBelt.length < n) cellBelt = new double[n];
		int dyF = 0, dzF = 0, breakCell = -1;
		boolean skirtF = false, off = false, idlerDead = false, goneF = false, goneR = be.endGone();
		boolean[] lost = n < missing.length ? missing[n] : new boolean[n];
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? be : be.rowCell(i);
			us[i] = c == null ? 0.0 : TrackPose.lift(kind, c.renderCompression(partial), c.renderHydro(partial));
			// WP-1 P2 环带缓存的两端输入：上一 tick（partial 0）/ 这一 tick（partial 1）的减震
			usA[i] = c == null ? 0.0 : c.tickLift(false);
			usB[i] = c == null ? 0.0 : c.tickLift(true);
			// TR-5 负重轮打坏的格不进环带（与物理 TRACK_LOST 同：那格不接地）
			lost[i] = n > 1 && c != null && !(c.roadHp() > 0);
			cellLight[i] = !live || c == null || c.getLevel() == null ? ownLight : LevelRenderer.getLightColor(c.getLevel(), c.getBlockPos());
			cellBelt[i] = c == null ? TrackDamage.FULL : c.beltHp();
			if (c != null && c.beltOff()) off = true;
			if (c != null && !(c.beltHp() > 0) && breakCell < 0) breakCell = i;
			if (i == 0 && c != null) {
				dyF = c.endDy();
				dzF = c.endDz();
				skirtF = skirt(c.getBlockState());
				idlerDead = n > 1 && !(c.endHp() > 0);
				goneF = n > 1 && c.endGone();
			}
		}
		// TR-4 履带甩掉了：轮上不画（地上那条是 ThrownTrackEntity）
		if (off) {
			be.setBreakLink(-1);
			for (int i = 0; i < n; i++) {
				TrackBlockEntity c = i == n - 1 ? be : be.rowCell(i);
				if (c != null) c.setLostRestPx(Double.NaN);
			}
			return 0;
		}
		int dyR = be.endDy(), dzR = be.endDz();
		// BE-1 两头的大端轮 + VV-2 VVSS 托带轮（环带选项）
		int opts = be.loopOpts(n > 1 ? be.rowCell(0) : be);
		// TU-1 A 负重轮整排下移 D：环带在下移了的环带系里求，端轮 dy 按 loopDy（留在方块上；大端轮跟负重轮一起下移），摆好的板最后往下 D 画回方块系
		int drop = be.activeDrop(), lyF = TrackPose.loopDy(dyF, drop, opts & 3), lyR = TrackPose.loopDy(dyR, drop, opts >> 2 & 3);
		// TR-3 端轮随本格减震上下（与本格 preRender 的 TrackPose 同一个 endLift），环带与轮子画在同一处
		// TR-6 H 端轮掉了的那头：环带不绕被删掉的轮子（贴地松垂折回圆）；单独一格主动轮没了 → 没有环带（整圈跟着掉）
		boolean skirtR = skirt(be.getBlockState());
		double liftF = TrackPose.endLift(kind, dyF, us[0], skirtF), liftR = TrackPose.endLift(kind, dyR, us[n - 1], skirtR);
		// WP-1 P2 完好的履带：环带按 tick 求解（上一 tick 的 A、这一 tick 的 B），每帧各摆板再按 partialTick 插值；一 tick 内减震变太多
		// （TrackLoopCache.exact）或断带（下面 TrackUnwindView / 塌带路径不变）仍每帧精确求
		TrackLoopCache cache = breakCell < 0 ? be.loopCache() : null;
		int solvesBefore = cache == null ? 0 : cache.solves();
		boolean blend = false, exact = cache == null;
		if (cache != null) {
			cache.setOpts(opts);
			blend = cache.update(kind, n, usA, usB, lyF, dzF, lyR, dzR, TrackPose.endLift(kind, dyF, usA[0], skirtF),
					TrackPose.endLift(kind, dyF, usB[0], skirtF), TrackPose.endLift(kind, dyR, usA[n - 1], skirtR),
					TrackPose.endLift(kind, dyR, usB[n - 1], skirtR), lost, goneF, goneR,
					live && be.getLevel() != null ? be.getLevel().getGameTime() : Long.MIN_VALUE);
			exact = cache.exact();
		}
		TrackLoop loop = !exact ? cache.b() : cache != null ? cache.solveExact(kind, us, lyF, dzF, lyR, dzR, liftF, liftR, lost, goneF, goneR)
				: TrackLoop.of(kind, us, lyF, dzF, lyR, dzR, liftF, liftR, lost, goneF, goneR, opts);
		if (cache!=null) TrackPlateCache.solves += cache.solves()-solvesBefore;
		if (exact) TrackPlateCache.exactSolves++;
		if (loop == null) return 0;
		// 画环带用的各格减震：缓存的 B 是 partial 1 的输入，其余是本帧的
		double[] usLoop = exact ? us : usB;
		// TR-6 H 主动轮掉了：履带同样松了（同诱导轮坏：上段塌、不跟驱动张力；诱导轮掉了本来就是诱导轮坏）
		if (goneR) idlerDead = true;
		boolean ib = TrackLoop.ibLayers(opts) > 0;
		for (int i = 0; i < n; i++) {
			TrackBlockEntity c = i == n - 1 ? be : be.rowCell(i);
			// 打坏的负重轮搭在下段履带上的轮心高：环带系 → 方块系（TU-1 A 往下 D）；IB-1 按大轮搭，再换回物理轮心高
			double rest = !lost[i] ? Double.NaN : ib ? loop.rest(-16.0 * (n - 1 - i), TrackPose.IB_R + TrackPose.beltPx(kind) / 2.0) - TrackPose.IB_DY
					: exact ? loop.rest(-16.0 * (n - 1 - i), TrackPose.contactR(kind)) : cache.rest(i, partial);
			if (c != null) c.setLostRestPx(drop == 0 ? rest : rest - drop);
			// VV-3 上段压在这组的托带轮上才画托带轮 + 支臂（两端端轮比悬挂高、上段从上面过就不画）
			if (c != null && TrackLoop.vv(opts)) c.setVvRollerUp(loop.rollerUp(i));
			// IB-1 大轮骑在格界台阶上时比本格高多少（本帧环带）
			if (c != null && ib) {
				double[] lf = loop.ibLift(i);
				c.setIbLift(lf[0], lf[1]);
			}
		}
		// TR-5 断带：本地断带链条在铺（挂着的跟环带、铺下的按世界坐标）→ 整条由 TrackUnwindView 摆
		unwindDrawn = breakCell >= 0 && unwindView.layout(be, n, partial, cellLight);
		if (unwindDrawn) return unwindView.count();
		int count = cache != null ? cache.count() : TrackLoop.linkCount(kind, n, lyF, dzF, lyR, dzR, opts);
		if (linkY.length < count) {
			linkY = new double[count];
			linkZ = new double[count];
			linkRot = new double[count];
			linkLight = new int[count];
			linkShade = new float[count];
			linkHide = new boolean[count];
		}
		if (prevY.length < count) {
			prevY = new double[count];
			prevZ = new double[count];
			prevRot = new double[count];
		}
		double phase = be.renderPhase(partial);
		double dist = TrackPlates.distance(loop, count, phase);
		boolean il = interleave(be.getBlockState());
		if (current != null && live && leadShip>0 && breakCell<0 && !exact)
			plates=TrackPlateCache.row(be,leadShip,MunitionFrameClock.frameNanos(),count);
		TrackPlateCache.layout(plates,loop,dist,count,linkY,linkZ,linkRot,il);
		// TR-5 B 上段松紧（TrackChain）：整条完好时按驱动张力下垂 / 绷直、高速抖；断带 / 诱导轮坏走下面 TR-4 的塌带
		if (breakCell < 0 && !idlerDead) TrackChainClient.apply(be, loop, usLoop, dist, count, linkY, linkZ, linkRot, partial);
		if (blend) {
			// A（上一 tick）按自己的环长 / 行驶距离摆（同一个 renderPhase），上段松紧用同一帧的链条状态，再按 partialTick 插值
			TrackLoop prev = cache.a();
			double distA = TrackPlates.distance(prev, count, phase);
			prev.links(distA, count, prevY, prevZ, prevRot, il);
			if (!idlerDead) TrackChainClient.reapply(be, prev, usA, distA, count, prevY, prevZ, prevRot);
			TrackLoopCache.lerp(partial, count, prevY, prevZ, prevRot, linkY, linkZ, linkRot);
		}
		for (int k = 0; k < count; k++) {
			// TR-6 H R1 ③ 每块按自己的耐久（跟着履带走）；断在这格 / 老档还没折算的按格
			linkShade[k] = shade(Math.min(be.leaderPlateHp(k), cellBelt[cellOf(linkZ[k], n)]));
			linkHide[k] = false;
		}
		// TR-4 断带 / 诱导轮坏（履带松了）：上段塌到负重轮上；断带再在断口拿掉两块板、两头往外翘。断口跟着履带走（断的那一刻定下是第几块板）
		if (breakCell < 0) be.setBreakLink(-1);
		if (breakCell >= 0 || idlerDead) sag(kind, us, n, count);
		if (breakCell >= 0) {
			int kb = be.breakLink();
			if (kb < 0 || kb >= count) {
				kb = topLinkOver(breakCell, n, count);
				be.setBreakLink(kb);
			}
			breakAt(kind, us, n, kb, count);
		}
		// 环带系 → 方块系：TU-1 A 负重轮下移 D 时板往下 D
		double mz = be.rightSide() ? 1.0 : -1.0, restY = drop == 0 ? TrackPose.bottomY(kind) : TrackPose.bottomY(kind) + drop;
		for (int k = 0; k < count; k++) {
			linkLight[k] = cellLight[cellOf(linkZ[k], n)];
			linkY[k] -= restY;
			linkZ[k] *= mz;
			linkRot[k] *= mz;
		}
		return count;
	}

	/** 环带 z（px，相对排尾格；车头在 −z）落在第几格。 */
	private static int cellOf(double z, int n) {
		return Math.max(0, Math.min(n - 1, (int) Math.round(n - 1 + z / 16.0)));
	}

	/** 耐久 → 明暗：完好 1，越低越暗，打坏（0）焦黑（断带链条 / 甩出的链条同式）。 */
	static float shade(double hp) {
		if (!(hp > 0)) return 0.32f;
		if (hp >= TrackDamage.FULL) return 1.0f;
		return (float) (0.55 + 0.4 * hp / TrackDamage.FULL);
	}

	/** 上段（切线朝车头、近水平的板）往下塌，最多塌到压在下面那格负重轮顶上；两头接端轮处不动，中间塌到底。 */
	private void sag(WheelKind kind, double[] us, int n, int count) {
		double zMin = Double.POSITIVE_INFINITY, zMax = Double.NEGATIVE_INFINITY;
		for (int k = 0; k < count; k++) {
			if (Math.cos(linkRot[k]) > -0.9) continue;
			zMin = Math.min(zMin, linkZ[k]);
			zMax = Math.max(zMax, linkZ[k]);
		}
		if (!(zMax - zMin > 1.0)) return;
		double wheelR = TrackPose.roadRadius(kind) * 16.0, half = TrackPose.beltPx(kind) / 2.0;
		for (int k = 0; k < count; k++) {
			if (Math.cos(linkRot[k]) > -0.9) continue;
			double clear = linkY[k] - half - (TrackPose.HUB_Y + us[cellOf(linkZ[k], n)] + wheelR);
			if (!(clear > 0)) continue;
			double bell = Math.sin(Math.PI * (linkZ[k] - zMin) / (zMax - zMin));
			linkY[k] -= clear * Math.min(1.0, 1.6 * bell);
		}
	}

	/** 断的那一刻：上段离断带那格最近的一块板（单独一格整圈没有上段直段 → 最高那块）。 */
	private int topLinkOver(int breakCell, int n, int count) {
		double zb = 16.0 * (breakCell - (n - 1));
		int best = -1, high = 0;
		double bestD = Double.POSITIVE_INFINITY;
		for (int k = 0; k < count; k++) {
			if (linkY[k] > linkY[high]) high = k;
			if (Math.cos(linkRot[k]) > -0.7) continue;
			double d = Math.abs(linkZ[k] - zb);
			if (d < bestD) {
				bestD = d;
				best = k;
			}
		}
		return best >= 0 ? best : high;
	}

	/**
	 * 断口：从第 kb 块起拿掉 {@link #GAP_LINKS} 块；两头那块绕自己连着的那条边转（{@link #loose}），焦黑；再往里一块暗一点。
	 */
	private void breakAt(WheelKind kind, double[] us, int n, int kb, int count) {
		if (count < GAP_LINKS + 3) return;
		for (int j = 0; j < GAP_LINKS; j++) linkHide[(kb + j) % count] = true;
		loose(kind, us, n, (kb - 1 + count) % count, true);
		loose(kind, us, n, (kb + GAP_LINKS) % count, false);
		int inA = (kb - 2 + count) % count, inB = (kb + GAP_LINKS + 1) % count;
		linkShade[inA] = Math.min(linkShade[inA], 0.55f);
		linkShade[inB] = Math.min(linkShade[inB], 0.55f);
	}

	/**
	 * 断口一头那块板（{@code freeAhead} = 断口在它切线前方，连着的边在后方）绕连着的边转：
	 * 在两端绕轮的弧上 = 自由端往下垂（最多 {@link #HANG}，垂到地面为止）；在上段（外法线朝上，已塌在负重轮上没地方垂）= 往上翘
	 * {@link #CURL}；在下段（压在地上）不动。rotX θ 的板：切线 (y, z) = (−sin θ, cos θ)、外法线 = (−cos θ, −sin θ)，θ 加 Δ 自由端同向转。
	 */
	private void loose(WheelKind kind, double[] us, int n, int k, boolean freeAhead) {
		double th = linkRot[k], ny = -Math.cos(th);
		double h = TrackPose.LINK_PITCH / 2.0, sgn = freeAhead ? 1.0 : -1.0;
		double ey = linkY[k] - sgn * h * -Math.sin(th), ez = linkZ[k] - sgn * h * Math.cos(th);
		double d;
		if (ny > 0.7) {
			d = sgn * CURL;
		} else if (ny < -0.7) {
			d = 0.0;
		} else {
			// 往正下方转：自由端朝下时 θ = sgn·π/2；夹到 HANG，再按地面（这一格下段外表面）往回收
			double want = Math.IEEEremainder(sgn * Math.PI / 2.0 - th, 2.0 * Math.PI);
			d = Math.max(-HANG, Math.min(HANG, want));
			double floor = TrackPose.bottomY(kind) + us[cellOf(ez, n)] - TrackPose.beltPx(kind) / 2.0;
			for (int i = 0; i < 8 && ey + sgn * 2.0 * h * -Math.sin(th + d) < floor; i++) d *= 0.6;
		}
		double th2 = th + d;
		linkRot[k] = th2;
		linkY[k] = ey + sgn * h * -Math.sin(th2);
		linkZ[k] = ez + sgn * h * Math.cos(th2);
		linkShade[k] = 0.32f;
	}

	/** TR-6 H 端轮掉了：那个骨骼只画轮轴方块（断轴，{@link TrackAxleCubes}）；其余照常。 */
	@Override
	public void renderCubesOfBone(PoseStack poseStack, GeoBone bone, VertexConsumer buffer, int packedLight, int packedOverlay,
			float red, float green, float blue, float alpha) {
		if (stubBone == null || !stubBone.equals(bone.getName())) {
			if (bone.isHidden() || bone.getCubes().isEmpty()) return;
			TrackRigidMesh mesh = current == null ? null : current.mesh(bone);
			if (mesh != null) {
				mesh.draw(poseStack.last(), buffer, packedLight, packedOverlay, red, green, blue, alpha,
						perspectiveCull ? com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix() : null,
						perspectiveCull ? com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix() : null);
				return;
			}
			super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, red, green, blue, alpha);
			return;
		}
		if (bone.isHidden()) return;
		for (GeoCube cube : bone.getCubes()) {
			if (!TrackAxleCubes.axle(cube)) continue;
			poseStack.pushPose();
			renderCube(poseStack, cube, buffer, packedLight, packedOverlay, red, green, blue, alpha);
			poseStack.popPose();
		}
	}

	/** Same transform order as GeckoLib prepMatrixForBone, without pushPose or per-axis allocations. */
	private void drawLeaf(PoseStack parent, GeoBone bone, TrackRigidMesh mesh, VertexConsumer out, int light, int overlay,
			float r, float g, float b, float alpha) {
		leafPose(parent,bone);
		mesh.draw(leaf.last(), out, light, overlay, r, g, b, alpha,
				perspectiveCull ? RenderSystem.getModelViewMatrix() : null,
				perspectiveCull ? RenderSystem.getProjectionMatrix() : null);
	}

	private void leafPose(PoseStack parent, GeoBone bone) {
		leaf.last().pose().set(parent.last().pose());
		leaf.last().normal().set(parent.last().normal());
		RenderUtils.translateMatrixToBone(leaf, bone);
		RenderUtils.translateToPivotPoint(leaf, bone);
		if (bone.getRotZ() != 0f) leaf.mulPose(turn.rotationZ(bone.getRotZ()));
		if (bone.getRotY() != 0f) leaf.mulPose(turn.rotationY(bone.getRotY()));
		if (bone.getRotX() != 0f) leaf.mulPose(turn.rotationX(bone.getRotX()));
		if (bone.getScaleX() != 1f || bone.getScaleY() != 1f || bone.getScaleZ() != 1f)
			leaf.scale(bone.getScaleX(), bone.getScaleY(), bone.getScaleZ());
		RenderUtils.translateAwayFromPivotPoint(leaf, bone);
	}

	/** 排尾格：唯一的 {@code link} 骨骼沿环带画 {@link #linkCount} 次；其余骨骼照常。 */
	@Override
	public void renderRecursively(PoseStack poseStack, TrackBlockEntity be, GeoBone bone, RenderType renderType,
			MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender, float partialTick, int packedLight,
			int packedOverlay, float red, float green, float blue, float alpha) {
		String name = bone.getName();
		boolean repeat = linkCount != 0 && "link".equals(name);
		TrackRigidMesh mesh = null;
		if (current != null && !bone.isTrackingMatrices() && bone.getChildBones().isEmpty()
				&& (isReRender || getRenderLayers().isEmpty()) && !name.equals(stubBone)) {
			if ((!repeat && bone.isHidden()) || bone.getCubes().isEmpty()) return;
			mesh = farRow && alpha == 1f && !isReRender ? current.distantMesh(bone) : current.mesh(bone);
		}
		if (!repeat) {
			// TR-4 负重轮 / 端轮按耐久变暗
			float s = "road".equals(name) ? roadShade : "idler".equals(name) || "sprocket".equals(name) ? endShade : 1f;
			if (mesh!=null && !isReRender && perspectiveCull && mesh.faces()>=24 && alpha==1f) {
                leafPose(poseStack,bone);
                mesh.drawCached(be,leaf.last(),buffer,packedLight,packedOverlay,red*s,green*s,blue*s,alpha,
                        RenderSystem.getModelViewMatrix(),RenderSystem.getProjectionMatrix());
            } else if (mesh != null) drawLeaf(poseStack, bone, mesh, buffer, packedLight, packedOverlay, red*s, green*s, blue*s, alpha);
			else super.renderRecursively(poseStack, be, bone, renderType, bufferSource, buffer, isReRender, partialTick, packedLight,
					packedOverlay, red * s, green * s, blue * s, alpha);
			return;
		}
		long start=traceStart!=0 ? System.nanoTime() : 0L;
		var view=perspectiveCull ? RenderSystem.getModelViewMatrix() : null;
		var projection=perspectiveCull ? RenderSystem.getProjectionMatrix() : null;
		boolean replay = plates!=null && mesh!=null && !isReRender && !unwindDrawn && alpha==1f
				&& bone.getRotZ()==0f && bone.getScaleX()==1f && bone.getScaleY()==1f && bone.getScaleZ()==1f
				&& plates.stable(poseStack.last(),view,projection)
				&& plates.prepare(poseStack.last(),mesh,view,projection,bone.getPivotX(),bone.getPivotY(),bone.getPivotZ());
		TrackPlateCache.links+=linkCount;
		for (int k = 0; k < linkCount; k++) {
			// TR-5 断带链条由 TrackUnwindView 摆（铺下的板有横向偏移 / 走向）
			if (unwindDrawn) unwindView.pose(bone, k);
			else if (linkHide[k]) continue;
			else {
				bone.setPosX(0f);
				bone.setRotY(0f);
				bone.setPosY((float) linkY[k]);
				bone.setPosZ((float) linkZ[k]);
				bone.setRotX((float) linkRot[k]);
			}
			bone.setHidden(false);
			float s = unwindDrawn ? unwindView.shade(k) : linkShade[k];
			int light = unwindDrawn ? unwindView.light(k) : linkLight[k];
			if (replay && plates.hit(k,bone.getPosY(),bone.getPosZ(),bone.getRotX())) {
				mesh.replay(buffer,light,packedOverlay,red*s,green*s,blue*s,alpha,plates.data(),plates.offset(k),plates.faces(k));
				TrackPlateCache.leafHits++;
			} else if (replay && plates.begin(k,bone.getPosY(),bone.getPosZ(),bone.getRotX())) {
				leafPose(poseStack,bone);
				plates.finish(k,mesh.capture(leaf.last(),buffer,light,packedOverlay,red*s,green*s,blue*s,alpha,
						view,projection,plates.data(),plates.offset(k)));
				TrackPlateCache.leafUpdates++;
			} else if (mesh != null) drawLeaf(poseStack, bone, mesh, buffer, light, packedOverlay, red*s, green*s, blue*s, alpha);
			else super.renderRecursively(poseStack, be, bone, renderType, bufferSource, buffer, isReRender, partialTick,
					light, packedOverlay, red * s, green * s, blue * s, alpha);
		}
		if (start!=0) TrackPlateCache.drawNs+=System.nanoTime()-start;
		bone.setPosX(0f);
		bone.setRotY(0f);
	}

	private static boolean skirt(BlockState s) {
		return s.hasProperty(TrackBlock.SKIRT) && s.getValue(TrackBlock.SKIRT);
	}

	/**
	 * IL-1 本格的轮位（{@link TrackPose#ilLayout}，同排尾格摆履带板时的 TrackLoop 那份：两端端格的 dy 按环带系 {@link TrackPose#loopDy}、
	 * dz 照扳手）。
	 */
	private static double[] ilSlot(TrackBlockEntity be) {
		int n = Math.max(1, be.rowCells()), i = Math.max(0, Math.min(n - 1, be.rowIndex())), drop = be.activeDrop();
		TrackBlockEntity f = n == 1 ? be : be.rowCell(0), r = n == 1 ? be : be.rowCell(n - 1);
		int dyF = f == null ? 0 : f.endDy(), dzF = f == null ? 0 : f.endDz(), dyR = r == null ? 0 : r.endDy(), dzR = r == null ? 0 : r.endDz();
		WheelKind kind = be.kind();
		int bf = f == null ? 0 : f.bigCode(), bb = r == null ? 0 : r.bigCode();   // BE-1 两头的大端轮
		boolean rf = TrackPose.endRoad(kind, true, TrackPose.loopDy(dyF, drop, bf), dzF, bf);
		boolean rb = TrackPose.endRoad(kind, false, TrackPose.loopDy(dyR, drop, bb), dzR, bb);
		return TrackPose.ilLayout(kind, n, rf, rb, dzF, dzR, bf, bb)[i];
	}

	/** IB-1 本格的大轮轴（{@link TrackPose#ibLayout}，同排尾格求环带时那份：端格 dy 按环带系 {@link TrackPose#loopDy}、dz 照扳手）。 */
	private static double[] ibSlot(TrackBlockEntity be) {
		int n = Math.max(1, be.rowCells()), i = Math.max(0, Math.min(n - 1, be.rowIndex())), drop = be.activeDrop();
		TrackBlockEntity f = n == 1 ? be : be.rowCell(0), r = n == 1 ? be : be.rowCell(n - 1);
		int dyF = f == null ? 0 : f.endDy(), dzF = f == null ? 0 : f.endDz(), dyR = r == null ? 0 : r.endDy(), dzR = r == null ? 0 : r.endDz();
		WheelKind kind = be.kind();
		int bf = f == null ? 0 : f.bigCode(), bb = r == null ? 0 : r.bigCode();
		boolean rf = TrackPose.endRoad(kind, true, TrackPose.loopDy(dyF, drop, bf), dzF, bf);
		boolean rb = TrackPose.endRoad(kind, false, TrackPose.loopDy(dyR, drop, bb), dzR, bb);
		return TrackPose.ibLayout(kind, n, rf, rb, dzF, dzR, bf, bb)[i];
	}

	/** CH-1 本格是克里斯蒂悬挂履带（画大胶胎负重轮）。 */
	/**
	 * VB-1 大组组头格的 {@link TrackPose#vvb}：组里 4 格的画面减震（本格 = uF，同上按 TU-1 本格减震；后 3 格同 bogie 后一格按 TrackPose.lift）；
	 * 后面哪格没加载 → 照本格的。
	 */
	private static double[] vvbPose(TrackBlockEntity be, float partialTick, double uF) {
		double[] u = {uF, uF, uF, uF};
		int i0 = be.rowIndex();
		for (int k = 1; k < 4; k++) {
			TrackBlockEntity c = be.rowCell(i0 + k);
			if (c != null) u[k] = TrackPose.lift(be.kind(), c.renderCompression(partialTick), c.renderHydro(partialTick));
		}
		return TrackPose.vvb(u[0], u[1], u[2], u[3], be.rightSide());
	}

	private static boolean vvss(BlockState s) {
		return s.getBlock() instanceof TrackBlock t && t.vvss();
	}

	private static boolean christie(BlockState s) {
		return s.getBlock() instanceof TrackBlock t && t.christie();
	}

	/** IL-1 本格是重型交错负重轮履带（整排同一种方块，排尾格摆板时也按它）。 */
	private static boolean interleave(BlockState s) {
		return s.getBlock() instanceof TrackBlock t && t.interleave();
	}

	/** M1 照搬 {@link TrackBones} 第 i 个骨骼：posX / posY / posZ（px，GeckoLib 约定）+ rotX / rotY / rotZ（模型空间右手）+ 沿 z 拉伸 + 显隐。 */
	private static void apply(GeoBone b, TrackBones t, int i) {
		if (b != null) {
			b.setPosX((float) t.posX[i]);
			b.setPosY((float) t.posY[i]);
			b.setPosZ((float) t.posZ[i]);
			b.markPositionAsChanged();
			b.setRotX((float) t.rotX[i]);
			b.setRotY((float) t.rotY[i]);
			b.setRotZ((float) t.rotZ[i]);
			b.markRotationAsChanged();
			b.setScaleZ((float) t.scaleZ[i]);
			b.markScaleAsChanged();
			b.setHidden(t.hidden[i]);
		}
	}

	/** posY / posZ（px，GeckoLib posZ 不取反）+ rotX（模型空间右手）+ 显隐。 */
	private static void bone(GeoBone b, double posY, double posZ, double rotX, boolean hidden) {
		if (b != null) {
			b.setPosY((float) posY);
			b.setPosZ((float) posZ);
			b.markPositionAsChanged();
			b.setRotX((float) rotX);
			b.markRotationAsChanged();
			b.setHidden(hidden);
		}
	}

	@Override
	public RenderType getRenderType(TrackBlockEntity animatable, ResourceLocation texture,
			@Nullable MultiBufferSource bufferSource, float partialTick) {
		ResourceLocation key = getTextureLocation(animatable);
		if (trackType == null || !key.equals(lastTexture)) {
			trackType = RenderType.entityCutoutNoCull(key);
			lastTexture = key;
		}
		return trackType;
	}

	@Override
	public boolean shouldRenderOffScreen(TrackBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 128;
	}
}
