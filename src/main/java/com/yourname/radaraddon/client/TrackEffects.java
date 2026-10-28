package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.vehicle.wheel.TrackBlock;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackPose;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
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
import org.joml.Vector3f;

/**
 * TR-2 履带的地面细节（只在客户端）：
 * <ul>
 *   <li>履带印：每条履带的排尾格接地行驶时，每走 0.5 m 在地面方块顶上铺一节条带（贴图按履带板压痕，急刹抱死时换成拖痕），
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
		WheelVec cs = be.contactShip();
		Vec3 c = new Vec3(cs.x, cs.y, cs.z);
		if (ship != null) {
			c = VsPhysics.pointToWorld(ship, c, true);
			if (c == null) return;
		}
		TrackFxState st = STATES.computeIfAbsent(be, k -> new TrackFxState());
		if (c.distanceToSqr(mc.player.position()) > NEAR * NEAR) {
			st.hasLast = false;
			st.hasMark = false;
			return;
		}
		double vx = st.hasLast ? (c.x - st.lastX) * 20 : 0, vz = st.hasLast ? (c.z - st.lastZ) * 20 : 0;
		boolean jump = st.hasLast && (vx * vx + vz * vz) > 80 * 80;
		st.lastX = c.x;
		st.lastY = c.y;
		st.lastZ = c.z;
		st.hasLast = true;
		if (jump || !be.grounded()) {
			st.hasMark = false;
			return;
		}
		Direction f = be.getBlockState().getValue(TrackBlock.FACING);
		Vec3 h = new Vec3(f.getStepX(), 0, f.getStepZ());
		if (ship != null) {
			Vec3 hw = VsPhysics.directionToWorld(ship, h, true);
			if (hw != null && hw.x * hw.x + hw.z * hw.z > 1e-6) h = new Vec3(hw.x, 0, hw.z).normalize();
		}
		double ground = vx * h.x + vz * h.z, speed = Math.sqrt(vx * vx + vz * vz);
		double slip = Math.abs(ground - be.beltSpeed());
		boolean skid = speed > 1.0 && Math.abs(be.beltSpeed()) < 0.2;
		BlockPos gp = BlockPos.containing(c.x, c.y - 0.05, c.z);
		BlockState gs = level.getBlockState(gp);
		VoxelShape shape = gs.getCollisionShape(level, gp);
		if (gs.isAir() || shape.isEmpty()) {
			gp = gp.below();
			gs = level.getBlockState(gp);
			shape = gs.getCollisionShape(level, gp);
			if (gs.isAir() || shape.isEmpty()) {
				st.hasMark = false;
				return;
			}
		}
		double top = gp.getY() + shape.max(Direction.Axis.Y);
		boolean wet = level.getFluidState(BlockPos.containing(c.x, top + 0.1, c.z)).is(FluidTags.WATER);
		int mat = wet ? HARD : material(gs);
		int col = gs.getMapColor(level, gp).col;
		if (be.isLeader() && !wet) mark(level, be, st, c, h, top, mat, col, skid, gp);
		else if (wet) st.hasMark = false;
		dust(level, be, c, h, top, speed, slip, skid, wet, mat, col, gs);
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
	private static void mark(Level level, TrackBlockEntity be, TrackFxState st, Vec3 c, Vec3 h, double top, int mat, int col,
			boolean skid, BlockPos gp) {
		double half = TrackPose.beltWidth(be.kind()) / 2.0;
		double sx = -h.z * half, sz = h.x * half, y = top + 0.02;
		if (!st.hasMark) {
			st.hasMark = true;
			st.markX = c.x;
			st.markZ = c.z;
			st.lx = c.x - sx;
			st.lz = c.z - sz;
			st.rx = c.x + sx;
			st.rz = c.z + sz;
			st.ly = st.ry = y;
			st.markV = 0;
			return;
		}
		double dx = c.x - st.markX, dz = c.z - st.markZ, d = Math.sqrt(dx * dx + dz * dz);
		if (d < SEG) return;
		if (d > 4 * SEG) {
			st.hasMark = false;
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
		m.cy = y;
		m.cz = c.z - sz;
		m.dx = c.x + sx;
		m.dy = y;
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
		st.ly = y;
		st.lz = m.cz;
		st.rx = m.dx;
		st.ry = y;
		st.rz = m.dz;
		st.markV = m.v1 % 64f;
	}

	/** 扬尘：期望个数 ∝ 地速 + 2 × 打滑，按材质 / 格的位置加权；全局每 tick 限额。 */
	private static void dust(Level level, TrackBlockEntity be, Vec3 c, Vec3 h, double top, double speed, double slip, boolean skid,
			boolean wet, int mat, int col, BlockState gs) {
		if (speed < 0.5 && slip < 1.0) return;
		BlockState s = be.getBlockState();
		boolean front = s.getValue(TrackBlock.FRONT), back = s.getValue(TrackBlock.BACK);
		double where = !back ? 1.0 : !front ? 0.6 : 0.25;
		double matK = wet ? 0.8 : mat == SOFT ? 1.0 : mat == SNOW ? 0.9 : 0.12;
		double lambda = (0.3 * speed + 0.8 * slip) * matK * where * (skid ? 2.0 : 1.0);
		RandomSource rnd = level.random;
		int n = (int) lambda + (rnd.nextDouble() < lambda - Math.floor(lambda) ? 1 : 0);
		double half = TrackPose.beltWidth(be.kind()) / 2.0;
		float r = ((col >> 16) & 255) / 255f, g = ((col >> 8) & 255) / 255f, b = (col & 255) / 255f;
		DustParticleOptions cloud = new DustParticleOptions(new Vector3f(Math.min(1, r * 1.05f), Math.min(1, g * 1.05f), Math.min(1, b * 1.05f)),
				2.5f + (float) Math.min(1.5, speed * 0.08));
		for (int i = 0; i < n && spent < BUDGET; i++, spent++) {
			double lat = (rnd.nextDouble() * 2 - 1) * half;
			double x = c.x - h.z * lat, z = c.z + h.x * lat, y = top + 0.08;
			double kick = -0.06 * Math.min(speed, 12.0);
			double vx = h.x * kick + (rnd.nextDouble() - 0.5) * 0.08, vz = h.z * kick + (rnd.nextDouble() - 0.5) * 0.08;
			if (wet) {
				level.addParticle(ParticleTypes.SPLASH, x, top + 0.15, z, vx, 0.2 + rnd.nextDouble() * 0.2, vz);
				continue;
			}
			if (mat == HARD) {
				if (skid) level.addParticle(ParticleTypes.SMOKE, x, y, z, vx * 0.3, 0.03, vz * 0.3);
				else level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, gs), x, y, z, vx, 0.08, vz);
				continue;
			}
			level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, gs), x, y, z, vx * 1.5, 0.12 + rnd.nextDouble() * 0.1, vz * 1.5);
			if (mat == SNOW && rnd.nextBoolean()) level.addParticle(ParticleTypes.SNOWFLAKE, x, y + 0.2, z, vx * 0.5, 0.05, vz * 0.5);
			if (rnd.nextDouble() < 0.6) level.addParticle(cloud, x, y + 0.15, z, vx * 0.6, 0.04 + rnd.nextDouble() * 0.04, vz * 0.6);
		}
	}

	@SubscribeEvent
	public static void clientTick(TickEvent.ClientTickEvent e) {
		if (e.phase == TickEvent.Phase.START) spent = 0;
	}

	@SubscribeEvent
	public static void unload(LevelEvent.Unload e) {
		if (e.getLevel().isClientSide()) clear();
	}

	@SubscribeEvent
	public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
		clear();
	}

	private static void clear() {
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
		VertexConsumer out = BUFFERS.getBuffer(RenderType.entityTranslucent(MARK));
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
