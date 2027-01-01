package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.vehicle.wheel.GiantClientIndex;
import com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3d;

/**
 * TR-2 履带的地面细节（只在客户端）：
 * <ul>
 *   <li>履带印：每条履带的排尾格接地行驶时，每走 0.5 m 在地面方块顶上铺一节条带（贴图按履带板压痕，急刹抱死时换成拖痕；
 *       TR-3 两角各贴自己脚下的地面、1 层雪 / 地毯这类薄层按看得见的顶面，上下台阶处断开重起），
 *       颜色 = 地面方块的地图色压暗；松软地面（土 / 草 / 沙 / 砂砾 / 泥 / 雪）深，石头 / 木头淡，冰几乎没有，水里不留。
 *       环形缓冲最多 {@link #CAP} 节，60 s 淡出；用本类自己的缓冲在 AFTER_ENTITIES 画（世界坐标、按相机平移）。</li>
 *   <li>扬尘：每格接地时按地速与打滑（地速 − 履带线速度）出地面方块碎屑 + 地图色的尘雾；雪地加雪花、浅水溅水花、
 *       硬地面打滑冒烟。排尾格最多、车头格次之、中间格少；全局每 tick 限 {@link #BUDGET} 个。</li>
 * </ul>
 * 速度、打滑由客户端按接地点每 tick 位移算（VS 船用渲染变换），履带线速度来自服务端同步（{@link TrackBlockEntity#beltSpeed}）。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class TrackEffects {
	private static final ResourceLocation MARK = new ResourceLocation("radaraddon", "textures/block/track_mark.png");
	private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(new BufferBuilder(32768));
	static final int CAP = 4096, BUDGET = 80;
	private static final double SEG = 0.5, NEAR = 72.0, DRAW = 96.0, LINK_LEN = 0.25;
	private static final long FADE_TICKS = 1200;
	/** TR-3 一节履带印两头 / 两角允许的高差（格），超过就断开重起（台阶边）。 */
	private static final double MARK_STEP = 0.3;
	private static final TrackMark[] MARKS = new TrackMark[CAP];
	private static int head, size, spent;
	private static final Map<TrackBlockEntity, TrackFxState> STATES = new WeakHashMap<>();
	/** 地面材质：硬 / 松软 / 雪 / 冰。 */
	private static final int HARD = 0, SOFT = 1, SNOW = 2, ICE = 3;

	private TrackEffects() {}

	/** 每格履带每个客户端 tick（{@link TrackBlockEntity#tick}）。 */
	public static void tick(TrackBlockEntity be) {
		Level level = be.getLevel();
		Minecraft mc = Minecraft.getInstance();
		if (level == null || mc.player == null || mc.level != level || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		if (!(be.getBlockState().getBlock() instanceof TrackBlock)) return;
		Object ship = VsPhysics.shipAt(level, be.getBlockPos());
		TrackFxState st = STATES.get(be);
		if (st == null) {
			st = new TrackFxState();
			STATES.put(be, st);
		}
		Vector3d c = st.transformed;
		be.contactShip(c);
		double localX = c.x, localY = c.y, localZ = c.z;
		// Test the live VS render transform on every tick even when the belt
		// is stopped: towing, pitch and suspension can all move the contact.
		if (ship != null && !VsPhysics.renderPointToWorld(ship, localX, localY, localZ, c)) return;
		double cx = c.x, cy = c.y, cz = c.z;
		if (mc.player.position().distanceToSqr(cx, cy, cz) > NEAR * NEAR) {
			st.hasLast = false;
			st.hasMark = false;
			return;
		}
		double vx = st.hasLast ? (cx - st.lastX) * 20 : 0, vz = st.hasLast ? (cz - st.lastZ) * 20 : 0;
		boolean jump = st.hasLast && (vx * vx + vz * vz) > 80 * 80;
		st.lastX = cx;
		st.lastY = cy;
		st.lastZ = cz;
		st.hasLast = true;
		if (jump || !be.grounded()) {
			st.hasMark = false;
			return;
		}
		double speed = Math.sqrt(vx * vx + vz * vz);
		double mx = cx - st.markX, mz = cz - st.markZ;
		// Dust requires speed >= .5 or slip >= 1. A leader still needs its first and every half-metre mark.
		if (speed < 0.5 && speed + Math.abs(be.beltSpeed()) < 1.0
				&& (!be.isLeader() || st.hasMark && mx * mx + mz * mz < SEG * SEG)) return;
		Direction f = be.getBlockState().getValue(TrackBlock.FACING);
		Vector3d h = st.heading;
		double hx = f.getStepX(), hz = f.getStepZ();
		if (ship != null && VsPhysics.renderPointToWorld(ship, localX + hx, localY, localZ + hz, h)) {
			double dx = h.x - cx, dz = h.z - cz;
			double lengthSqr = dx * dx + dz * dz;
			if (lengthSqr > 1e-6) {
				double length = Math.sqrt(lengthSqr);
				hx = dx / length;
				hz = dz / length;
			}
		}
		h.set(hx, 0, hz);
		double ground = vx * h.x + vz * h.z;
		double slip = Math.abs(ground - be.beltSpeed());
		boolean skid = speed > 1.0 && Math.abs(be.beltSpeed()) < 0.2;
		BlockPos gp = surface(level, c.x, c.y, c.z);
		if (gp == null) {
			st.hasMark = false;
			return;
		}
		BlockState gs = level.getBlockState(gp);
		double top = surfaceTop(level, gp);
		boolean wet = level.getFluidState(BlockPos.containing(c.x, top + 0.1, c.z)).is(FluidTags.WATER);
		int mat = wet ? HARD : material(gs);
		int col = gs.getMapColor(level, gp).col;
		if (be.isLeader() && !wet) mark(level, be, st, c, h, top, mat, col, skid, gp);
		else if (wet) st.hasMark = false;
		dust(level, be, c, h, top, speed, slip, skid, wet, mat, col);
	}

	/**
	 * TR-3 接地点下面的"地面"方块：先看接地点所在那格，再看下面一格。有碰撞形状的算；没有碰撞但看得见的薄层（1 层雪、
	 * 地毯一类，外形不高于半格）也算——原来只看碰撞形状，1 层雪碰撞为空，就落到下面那格、印画在雪底下看不见。没有 → null。
	 */
	private static BlockPos surface(Level level, double x, double y, double z) {
		BlockPos p = BlockPos.containing(x, y - 0.05, z);
		for (int i = 0; i < 2; i++, p = p.below()) {
			BlockState s = level.getBlockState(p);
			if (s.isAir()) continue;
			if (!s.getCollisionShape(level, p).isEmpty()) return p;
			VoxelShape vis = s.getShape(level, p);
			if (!vis.isEmpty() && vis.max(Direction.Axis.Y) <= 0.5) return p;
		}
		return null;
	}

	/** 地面方块的顶（世界 y）：碰撞形状与看得见的薄层外形取高的（雪层的印压在雪面上）。 */
	private static double surfaceTop(Level level, BlockPos p) {
		BlockState s = level.getBlockState(p);
		VoxelShape col = s.getCollisionShape(level, p), vis = s.getShape(level, p);
		double top = col.isEmpty() ? 0.0 : col.max(Direction.Axis.Y);
		if (!vis.isEmpty() && vis.max(Direction.Axis.Y) <= 0.5) top = Math.max(top, vis.max(Direction.Axis.Y));
		return p.getY() + top;
	}

	/** 世界点 (x, z) 在 y 附近的地面顶；没有地面 → NaN。 */
	private static double groundAt(Level level, double x, double y, double z) {
		BlockPos p = surface(level, x, y, z);
		return p == null ? Double.NaN : surfaceTop(level, p);
	}

	private static int material(BlockState s) {
		SoundType t = s.getSoundType();
		if (t == SoundType.SNOW || t == SoundType.POWDER_SNOW) return SNOW;
		if (t == SoundType.GLASS) return ICE;
		if (t == SoundType.SAND || t == SoundType.GRAVEL || t == SoundType.GRASS || t == SoundType.ROOTED_DIRT || t == SoundType.MUD
				|| t == SoundType.PACKED_MUD || t == SoundType.SOUL_SAND || t == SoundType.SOUL_SOIL || t == SoundType.MOSS
				|| t == SoundType.NYLIUM || t == SoundType.MUDDY_MANGROVE_ROOTS || t == SoundType.WART_BLOCK) return SOFT;
		return HARD;
	}

	/** 排尾格：离上一节末端 ≥ 0.5 m 就接一节（起端两角沿用上一节末端，条带连续）。 */
	private static void mark(Level level, TrackBlockEntity be, TrackFxState st, Vector3d c, Vector3d h, double top, int mat, int col,
			boolean skid, BlockPos gp) {
		double half = TrackPose.beltWidth(be.kind()) / 2.0;
		double sx = -h.z * half, sz = h.x * half;
		// TR-3 两角各按自己脚下的地面顶放（压在雪面 / 半砖上，不按中心一格的高度）；角下没地面或两角高差 > 0.3 格（压在台阶边上）就断开
		double yl = groundAt(level, c.x - sx, top + 0.3, c.z - sz) + 0.02, yr = groundAt(level, c.x + sx, top + 0.3, c.z + sz) + 0.02;
		if (!Double.isFinite(yl) || !Double.isFinite(yr) || Math.abs(yl - yr) > MARK_STEP) {
			st.hasMark = false;
			return;
		}
		if (!st.hasMark) {
			st.hasMark = true;
			st.markX = c.x;
			st.markZ = c.z;
			st.lx = c.x - sx;
			st.lz = c.z - sz;
			st.rx = c.x + sx;
			st.rz = c.z + sz;
			st.ly = yl;
			st.ry = yr;
			st.markV = 0;
			return;
		}
		double dx = c.x - st.markX, dz = c.z - st.markZ, d = Math.sqrt(dx * dx + dz * dz);
		if (d < SEG) return;
		// 走太远（掉帧 / 传送）或这一节两头高差 > 0.3 格（上下台阶：斜着画会穿进方块或悬空）→ 从这里重新起一条
		if (d > 4 * SEG || Math.abs(yl - st.ly) > MARK_STEP || Math.abs(yr - st.ry) > MARK_STEP) {
			st.hasMark = false;
			mark(level, be, st, c, h, top, mat, col, skid, gp);
			return;
		}
		float alpha = mat == SOFT ? 0.85f : mat == SNOW ? 0.9f : mat == ICE ? 0.12f : 0.3f;
		if (skid) alpha = Math.min(1.0f, alpha + 0.1f);
		float shade = mat == SNOW ? 0.78f : 0.55f;
		TrackMark m = MARKS[head];
		if (m == null) m = MARKS[head] = new TrackMark();
		head = (head + 1) % CAP;
		size = Math.min(CAP, size + 1);
		m.ax = st.lx;
		m.ay = st.ly;
		m.az = st.lz;
		m.bx = st.rx;
		m.by = st.ry;
		m.bz = st.rz;
		m.cx = c.x - sx;
		m.cy = yl;
		m.cz = c.z - sz;
		m.dx = c.x + sx;
		m.dy = yr;
		m.dz = c.z + sz;
		m.v0 = st.markV;
		m.v1 = st.markV + (float) (d / LINK_LEN);
		m.r = ((col >> 16) & 255) / 255f * shade;
		m.g = ((col >> 8) & 255) / 255f * shade;
		m.b = (col & 255) / 255f * shade;
		m.alpha = alpha;
		m.skid = skid;
		m.light = LevelRenderer.getLightColor(level, gp.above());
		m.born = level.getGameTime();
		m.level = level;
		st.markX = c.x;
		st.markZ = c.z;
		st.lx = m.cx;
		st.ly = yl;
		st.lz = m.cz;
		st.rx = m.dx;
		st.ry = yr;
		st.rz = m.dz;
		st.markV = m.v1 % 64f;
	}

	/**
	 * 扬尘：期望个数 ∝ 地速 + 2 × 打滑，按材质 / 格的位置加权；全局每 tick 限额。TR-4 只用本模组 / 面包军火库的粒子（用户 10-29：不用原版
	 * 粒子和贴图）：{@code ROTOR_SAND} 土块 / 砂粒，按地面颜色染。TR-5 R1 用户 10-29 截图"这团白的不要"：去掉 {@code ROTOR_DUST} 尘云
	 * （沙地上发白）、硬地急刹的面包灰烟、湿地水雾，只留贴地往后甩的地面色土粒（急刹时多一倍）。
	 */
	private static void dust(Level level, TrackBlockEntity be, Vector3d c, Vector3d h, double top, double speed, double slip, boolean skid,
			boolean wet, int mat, int col) {
		if (speed < 0.5 && slip < 1.0) return;
		BlockState s = be.getBlockState();
		boolean front = s.getValue(TrackBlock.FRONT), back = s.getValue(TrackBlock.BACK);
		double where = !back ? 1.0 : !front ? 0.6 : 0.25;
		double matK = wet ? 0.8 : mat == SOFT ? 1.0 : mat == SNOW ? 0.9 : 0.12;
		double lambda = (0.3 * speed + 0.8 * slip) * matK * where * (skid ? 2.0 : 1.0);
		RandomSource rnd = level.random;
		int n = (int) lambda + (rnd.nextDouble() < lambda - Math.floor(lambda) ? 1 : 0);
		if (n == 0) return;
		ParticleEngine pe = Minecraft.getInstance().particleEngine;
		double half = TrackPose.beltWidth(be.kind()) / 2.0;
		float r = ((col >> 16) & 255) / 255f, g = ((col >> 8) & 255) / 255f, b = (col & 255) / 255f;
		for (int i = 0; i < n && spent < BUDGET; i++, spent++) {
			double lat = (rnd.nextDouble() * 2 - 1) * half;
			double x = c.x - h.z * lat, z = c.z + h.x * lat, y = top + 0.08;
			double kick = -0.06 * Math.min(speed, 12.0);
			double vx = h.x * kick + (rnd.nextDouble() - 0.5) * 0.08, vz = h.z * kick + (rnd.nextDouble() - 0.5) * 0.08;
			if (mat == HARD && !wet) {
				spawn(pe, ModParticles.ROTOR_SAND.get(), x, y, z, vx, 0.06, vz, r * 0.8f, g * 0.8f, b * 0.8f, 0.14f);
				continue;
			}
			// 软地 / 湿地：土块（泥点）往后上甩，地面颜色压暗
			float dark = wet ? 0.55f : 0.75f;
			spawn(pe, ModParticles.ROTOR_SAND.get(), x, y, z, vx * 1.5, 0.12 + rnd.nextDouble() * 0.1, vz * 1.5,
					r * dark, g * dark, b * dark, 0.18f);
		}
	}

	/** 生成一颗粒子并染色、缩放（{@code ROTOR_DUST} 原尺寸是直升机下洗用的，履带上缩小）；粒子被关掉 / 满了 → null。 */
	@Nullable
	private static Particle spawn(ParticleEngine pe, ParticleOptions type, double x, double y, double z, double vx, double vy, double vz,
			float r, float g, float b, float scale) {
		Particle p = pe.createParticle(type, x, y, z, vx, vy, vz);
		if (p == null) return null;
		p.setColor(Math.min(1f, r), Math.min(1f, g), Math.min(1f, b));
		p.scale(scale);
		return p;
	}

	@SubscribeEvent
	public static void clientTick(TickEvent.ClientTickEvent e) {
		if (e.phase == TickEvent.Phase.START) spent = 0;
		else if (Minecraft.getInstance().level != null && Minecraft.getInstance().getOverlay() == null) TrackRenderer.prepareTemplates();
	}

	@SubscribeEvent
	public static void unload(LevelEvent.Unload e) {
		if (e.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel) clear();
	}

	@SubscribeEvent
	public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
		clear();
	}

	public static void remove(TrackBlockEntity cell) {
		STATES.remove(cell);
		TrackPlateCache.remove(cell);
		TrackChainClient.remove(cell);
	}

	public static void remove(GiantSprocketBlockEntity master) {
		GiantTrackRenderer.remove(master);
	}

	/** Client thread, including the apply phase of resource reload. */
	public static void clear() {
		GiantClientIndex.clear();
		GiantTrackRenderer.clear();
		TrackChainClient.clear();
		TrackPlateCache.clear();
		TrackRenderer.clear();
		TrackDriveFx.clear();
		spent = 0;
		java.util.Arrays.fill(MARKS, null);
		head = 0;
		size = 0;
		STATES.clear();
	}

	@SubscribeEvent
	public static void render(RenderLevelStageEvent e) {
		if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || size == 0) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		long now = mc.level.getGameTime();
		Vec3 cam = e.getCamera().getPosition();
		PoseStack pose = e.getPoseStack();
		Matrix4f m4 = pose.last().pose();
		Matrix3f m3 = pose.last().normal();
		// 只写颜色不写深度（TrackMarkRenderType）：冰 / 染色玻璃在本阶段之后才画，印写了深度会把冰面挖成洞、透出海底
		VertexConsumer out = BUFFERS.getBuffer(TrackMarkRenderType.get(MARK));
		for (int i = 0; i < size; i++) {
			TrackMark m = MARKS[(head - 1 - i + CAP) % CAP];
			if (m == null || m.level != mc.level) continue;
			long age = now - m.born;
			if (age > FADE_TICKS || age < 0) continue;
			double mx = (m.ax + m.dx) / 2 - cam.x, mz = (m.az + m.dz) / 2 - cam.z;
			if (mx * mx + mz * mz > DRAW * DRAW) continue;
			float a = m.alpha * (1.0f - (float) age / FADE_TICKS);
			float u0 = m.skid ? 0.5f : 0.0f, u1 = u0 + 0.5f;
			vertex(out, m4, m3, m.ax - cam.x, m.ay - cam.y, m.az - cam.z, u0, m.v0, m, a);
			vertex(out, m4, m3, m.cx - cam.x, m.cy - cam.y, m.cz - cam.z, u0, m.v1, m, a);
			vertex(out, m4, m3, m.dx - cam.x, m.dy - cam.y, m.dz - cam.z, u1, m.v1, m, a);
			vertex(out, m4, m3, m.bx - cam.x, m.by - cam.y, m.bz - cam.z, u1, m.v0, m, a);
		}
		BUFFERS.endBatch();
	}

	private static void vertex(VertexConsumer out, Matrix4f m4, Matrix3f m3, double x, double y, double z, float u, float v, TrackMark m,
			float a) {
		out.vertex(m4, (float) x, (float) y, (float) z).color(m.r, m.g, m.b, a).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY)
				.uv2(m.light).normal(m3, 0.0f, 1.0f, 0.0f).endVertex();
	}
}
