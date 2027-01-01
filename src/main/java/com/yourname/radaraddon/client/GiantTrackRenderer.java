package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.vehicle.wheel.GiantClientIndex;
import com.yourname.radaraddon.vehicle.wheel.GiantDamage;
import com.yourname.radaraddon.vehicle.wheel.GiantGeom;
import com.yourname.radaraddon.vehicle.wheel.GiantKind;
import com.yourname.radaraddon.vehicle.wheel.GiantLayout;
import com.yourname.radaraddon.vehicle.wheel.GiantParts;
import com.yourname.radaraddon.vehicle.wheel.GiantRoadBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackDamage;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.WeakHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4dc;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * GT-1 巨型履带画面：
 * <ul>
 *   <li>成形（主动轮主块有 {@link GiantLayout}）：主块画整条——各部件（轮子按履带行驶距离转，负重轮 / 悬挂活塞杆按物理减震上下）+ 绕上去的履带板
 *       （环带 {@link TrackLoop#ofCircles}，同 art/track/giant.py）；其他部件看到 {@link GiantClientIndex} 里有自己就不画；</li>
 *   <li>没成形：各部件根格各画各的（静止）。</li>
 *   <li>GT-1 R1 损伤（主块同步来的 {@link GiantDamage}）：打坏的轮子不画（负重轮拿掉后环带不再绕它、它上面的活塞杆垂到底）、受损的轮子 / 板压暗、
 *       打到 0 的板不画（断口）、甩掉以后轮子上没有履带（地上那条是 {@code GiantThrownTrackRenderer} 画）。</li>
 * </ul>
 * 坐标：模型 px（x 横向 0..64、y 上、z 沿履带），先移到画面坐标系原点、绕 y 转到履带方向、缩 1/16。
 */
public class GiantTrackRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
	private static final ResourceLocation TEX = new ResourceLocation("radaraddon", "textures/block/giant_track.png");
	// Render thread only. One entry per live master, released on block removal and world/reload cleanup.
	private static final Map<GiantSprocketBlockEntity, GiantLoopCache> loops = new WeakHashMap<>();
	private static final int MAX_LOOPS = 512;
	private final Matrix4f view = new Matrix4f(), clip = new Matrix4f();
	private final FrustumIntersection planes = new FrustumIntersection();
	private final Vector3d min = new Vector3d(), max = new Vector3d();
	private final Quaternionf rotation = new Quaternionf();
	private final PoseStack plate = new PoseStack();
	private final double[] pt = new double[4], mid = new double[4];

	private final boolean opaque;

	static void clear() {
		loops.clear();
		GiantMeshes.clear();
	}

	static void remove(GiantSprocketBlockEntity master) {
		loops.remove(master);
	}

	public GiantTrackRenderer(BlockEntityRendererProvider.Context ctx) {
		// BlockEntityRenderers are reconstructed on resource reload.
		opaque = !Boolean.getBoolean("radaraddon.disableTrackBackfaces") && originalTexture();
	}

	private static boolean originalTexture() {
		try (var in = Minecraft.getInstance().getResourceManager().open(TEX)) {
			byte[] bytes = in.readNBytes(23442);
			return bytes.length == 23441 && java.util.HexFormat.of().formatHex(
					java.security.MessageDigest.getInstance("SHA-256").digest(bytes))
					.equals("9e8632fb2d1f075009c39eb08f71e5db7384076a10e4c7678193000b5cdf3d7f");
		} catch (java.io.IOException | java.security.NoSuchAlgorithmException ignored) {
			return false;
		}
	}

	@Override
	public void render(T be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
		Level level = be.getLevel();
		if (level == null) return;
		BlockState state = be.getBlockState();
		GiantKind kind = GiantParts.kindOf(state);
		if (kind == null) return;
		if (be instanceof GiantSprocketBlockEntity sp) {
			if (!sp.isMaster()) return;
			GiantLayout l = sp.layout();
			if (l != null) {
				Minecraft mc = Minecraft.getInstance();
				boolean shadow = ShaderPipelineCompat.shadowPass();
				// A shader can wrap the world consumer. Keep its vertex format and its shadow pass.
				boolean world = !shadow && mc.level == level && RenderSystem.isOnRenderThread()
						&& (buffers == mc.renderBuffers().bufferSource() || ShaderPipelineCompat.confirmedPackInUse());
				boolean fast = opaque && world;
				boolean coarse = false;
				if (!fast && mc.level == level) {
					Vec3 center = Vec3.atCenterOf(sp.getBlockPos());
					// Never cull against shipyard coordinates while the render transform is unavailable.
					if (VsPhysics.clientShipyard(level, center))
						center = VsPhysics.pointToWorld(VsPhysics.shipAt(level, sp.getBlockPos()), center, true);
					if (center != null) {
						double distSq = mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(center);
						if (distSq > 128 * 128 || (shadow && distSq > 48 * 48)) return;
						coarse = distSq >= 64 * 64;
					}
				}
				GiantLoopCache cache = cacheFor(sp);
				AABB bounds = cache.bounds(l);
				boolean outside = false, inside = false;
				if (world) {
					if (VsPhysics.clientShipyard(level, Vec3.atCenterOf(sp.getBlockPos()))) {
						var ship = VsPhysics.clientShipAt(level, sp.getBlockPos());
						var transform = ship == null ? null : ship.getRenderTransform();
						bounds = shipBounds(bounds, transform == null ? null : transform.getShipToWorld(), min, max);
					}
					var frustum = mc.levelRenderer.getFrustum();
					outside = bounds != null && frustum != null && !frustum.isVisible(bounds);
				}
				ps.pushPose();
				try {
					frame(ps, sp.getBlockPos(), l.dir, l.originAlong, l.originLat, l.originY);
					if (bounds != null && (fast || outside)) {
						Matrix4f projection = RenderSystem.getProjectionMatrix();
						RenderSystem.getModelViewMatrix().mul(ps.last().pose(), view);
						if (view.isAffine() && view.determinant3x3() > 1e-8f && GiantBoxMesh.perspective(projection)) {
							// The actual draw pose must also miss. Alternate views and VS can differ
							// from the main camera. Only skip individual link tests when fully inside.
							projection.mul(view, clip);
							if (outside && !clip.testAab(-48, -48, -48, 112, cache.heightPx+48, cache.lengthPx+48)) return;
							inside = fast && !outside && planes.set(clip, false)
									.intersectAab(-48, -48, -48, 112, cache.heightPx+48, cache.lengthPx+48) == FrustumIntersection.INSIDE;
							if (fast) coarse = distant(view, projection, cache.heightPx, cache.lengthPx);
						}
					}
					drawAssembly(level, sp, l, cache, partial, ps, buffers.getBuffer(RenderType.entityCutoutNoCull(TEX)),
							light, overlay, fast && bounds != null, coarse, inside);
				} finally {
					ps.popPose();
				}
				return;
			}
		} else if (GiantClientIndex.drawn(be.getBlockPos())) {
			return;
		}
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEX));
		BlockPos root = GiantParts.rootOf(be.getBlockPos(), state, kind);
		Direction f = state.getValue(GiantParts.FACING);
		double lift = be instanceof GiantRoadBlockEntity rb ? roadLift(rb, partial) : 0.0;
		ps.pushPose();
		frame(ps, be.getBlockPos(), f, GiantGeom.footMin(root, f, kind, f), GiantGeom.footMin(root, f, kind, GiantGeom.lateralOf(f)), root.getY());
		drawPart(ps, vc, kind, 0, 0, 0.0, lift, light, overlay);
		ps.popPose();
	}

	static AABB shipBounds(AABB bounds, Matrix4dc transform, Vector3d min, Vector3d max) {
		if (transform == null || !transform.isAffine() || !(transform.determinant3x3() > 0)) return null;
		transform.transformAab(bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ, min, max);
		if (!min.isFinite() || !max.isFinite()) return null;
		return new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
	}

	// Measure the closest edge, not the sprocket. Zooming in and scaling the ship up both retain detail.
	static boolean distant(Matrix4f view, Matrix4f projection, int height, int length) {
		float nearest = -view.m32() - 64 * Math.max(0, view.m02())
				- height * Math.max(0, view.m12()) - length * Math.max(0, view.m22());
		float scale = (float) Math.sqrt(view.m02()*view.m02() + view.m12()*view.m12() + view.m22()*view.m22());
		return scale > 0 && nearest >= scale * 16 * (2 + 64 * Math.max(1, projection.m11() / 1.42f));
	}

	private static GiantLoopCache cacheFor(GiantSprocketBlockEntity sp) {
		GiantLoopCache cache = loops.get(sp);
		if (cache == null) {
			if (loops.size() >= MAX_LOOPS) {
				var keys = loops.keySet().iterator();
				if (keys.hasNext()) loops.remove(keys.next());
			}
			loops.put(sp, cache = new GiantLoopCache());
		}
		return cache;
	}

	private void drawAssembly(Level level, GiantSprocketBlockEntity sp, GiantLayout l, GiantLoopCache cache, float partial,
			PoseStack ps, VertexConsumer vc, int light, int overlay, boolean fast, boolean coarse, boolean inside) {
		GiantDamage dmg = sp.damage();
		cache.size(l.size());
		double[] lift = cache.lift;
		boolean[] skip = cache.skip;
		long now = level.getGameTime();
		for (int i = 0; i < l.size(); i++) {
			lift[i] = 0;
			if (l.kinds[i] == GiantKind.ROAD && level.isLoaded(l.roots[i]) && level.getBlockEntity(l.roots[i]) instanceof GiantRoadBlockEntity rb)
				lift[i] = roadLift(rb, partial);
			skip[i] = l.kinds[i].wheel() && dmg.wheelGone(i);
		}
		double belt = sp.beltPx(partial);
		for (int i = 0; i < l.size(); i++) {
			GiantKind k = l.kinds[i];
			if (skip[i]) {
				drawLoss(ps, vc, k, l.along[i], l.y[i], lift[i], dmg.lossAge(i, now, partial), light, overlay);
				continue;
			}
			double partLift = lift[i];
			int under = k == GiantKind.SUSP && !coarse ? GiantDamage.roadUnder(l, i) : -1;
			if (under >= 0) partLift = skip[under] ? -GiantGeom.STATIC_COMP * 16.0 : lift[under];   // 悬挂活塞杆跟它下面那只负重轮（没了 = 垂到底）
			double wear = 1 - dmg.wheelHp(i) / TrackDamage.FULL;
			double collapse = k == GiantKind.SUSP && dmg.wheelGone(i) ? settle(dmg.lossAge(i, now, partial) / 7) : 0;
			drawPart(ps, vc, k, l.along[i], l.y[i], belt, partLift, light, overlay, shade(dmg.wheelHp(i)), wear, collapse, fast, coarse);
		}
		TrackLoop loop = dmg.state() == TrackDamage.OFF ? null
				: cache.get(l, lift, skip);
		GiantMesh pad = GiantMeshes.get(GiantMeshes.PAD);
		if (loop != null && pad != null && loop.length > 1.0) {
			// GT-1 R1 板按块记、跟着履带转（GiantDamage：第 k 块在 (相位 + k) × 节距；打到 0 的那块不画 = 断口，受损的压暗）；断了 / 甩掉的不转
			int n = dmg.plates() > 0 ? dmg.plates() : GiantDamage.plateCount(loop.length);
			double pitch = loop.length / n, phase = sp.visPhase(partial);
			double slack = dmg.state() == TrackDamage.BROKEN ? settle(dmg.lossAge(-1, now, partial) / 9) : 0;
			for (int k = 0, span; k < n; k += span) {
				double hp = dmg.plateHp(k);
				// Pair adjacent live plates only. Keep a severed plate and an odd last plate independent.
				span = coarse && hp > 0 && k + 1 < n && dmg.plateHp(k + 1) > 0 ? 2 : 1;
				if (span == 2) hp = Math.min(hp, dmg.plateHp(k + 1));
				double age = hp > 0 ? 0 : dmg.lossAge(-1, now, partial);
				if (hp <= 0 && (age >= 13 || dmg.state() != TrackDamage.BROKEN)) continue;
				double s = (phase + k) * pitch;
				loop.point(s, pt);
				// 板的销在环带上、内面往里半个板厚（逆时针环带的左手边 = 里）
				double y = pt[0] + pt[3] * GiantGeom.T / 2.0, z = pt[1] - pt[2] * GiantGeom.T / 2.0;
				float stretch = 1;
				if (span == 2) {
					// Span the chord between the two outer pins, including on curved wheel sections.
					loop.point(s + 2 * pitch, mid);
					double dy = mid[0] + mid[3] * GiantGeom.T / 2.0 - y;
					mid[3] = mid[1] - mid[2] * GiantGeom.T / 2.0 - z;
					mid[2] = dy;
					stretch = (float) (Math.sqrt(mid[2] * mid[2] + mid[3] * mid[3]) / GiantGeom.PITCH);
				} else loop.point(s + pitch / 2.0, mid);
				double bend = 0;
				if (slack > 0) {
					// Unpin each side of the break. Keep the contact patch out of the floor.
					double before = dangling(dmg, n, k);
					double after = dangling(dmg, n, (k + span) % n);
					double free = slack * Math.max(0, Math.min(1, (y - 4) / 18));
					y -= 12 * free * before;
					bend = Math.atan2((after - before) * free * 12, pitch * span);
				}
				// A private one-pose stack preserves Forge's scale/normal handling without
				// allocating or mutating the caller's stack for each link.
				plate.last().pose().set(ps.last().pose());
				plate.last().normal().set(ps.last().normal());
				if (hp <= 0) {
					// The severed link kicks away before falling clear of the opening.
					double fall = Math.min(Math.max(0, y - 3), age * age * 0.196 - 1.7 * age);
					plate.translate(32, y - fall, z + age * 0.8);
					plate.mulPose(rotation.rotationZ((float) (age * 0.042)));
					plate.mulPose(rotation.rotationX((float) (TrackLoop.linkAngle(mid[2], mid[3]) + age * 0.24)));
					float shrink = (float) (1 - 0.98 * settle((age - 9) / 4));
					plate.scale(shrink, shrink, shrink);
					plate.translate(-32, 0, 0);
				} else {
					plate.translate(0.0, y, z);
					// mulPose rotates both matrices in place. Reuse Axis.XP's half-angle
					// calculation: Matrix4f.rotateX has a different rounding path.
					plate.mulPose(rotation.rotationX((float) (TrackLoop.linkAngle(mid[2], mid[3]) + bend)));
					if (span == 2) plate.scale(1, 1, stretch);
				}
				pad.drawPart(plate.last(), vc, light, overlay, shade(hp), fast && hp > 0, inside);
			}
		}
	}

	/** GT-1 R1 受损压暗：满 = 255，打到 0 前最暗 90。 */
	static int shade(double hp) {
		return (int) Math.round(90.0 + 165.0 * Math.max(0.0, Math.min(1.0, hp / TrackDamage.FULL)));
	}

	/** 负重轮比静载抬高多少 px（物理减震压缩：客户端平滑 + 帧间插值，同普通车轮）。 */
	private static double roadLift(GiantRoadBlockEntity rb, float partial) {
		return (rb.compNow(partial) - GiantGeom.STATIC_COMP) * 16.0;
	}

	/** 移到画面坐标系原点（沿 d 的格坐标 along、横向格坐标 lat、高 y）、绕 y 转到 d、缩到 px。 */
	private void frame(PoseStack ps, BlockPos bePos, Direction d, int along, int lat, int y) {
		Direction l = GiantGeom.lateralOf(d);
		double a = GiantGeom.worldOf(along, d), b = GiantGeom.worldOf(lat, l);
		double wx = d.getAxis() == Direction.Axis.X ? a : b, wz = d.getAxis() == Direction.Axis.Z ? a : b;
		ps.translate(wx - bePos.getX(), y - bePos.getY(), wz - bePos.getZ());
		ps.mulPose(rotation.rotationY((float) Math.atan2(d.getStepX(), d.getStepZ())));
		ps.scale(1.0f / 16.0f, 1.0f / 16.0f, 1.0f / 16.0f);
	}

	/** 一件部件（沿履带起点 along、底 y：格，相对画面原点；轮子按履带行驶距离 belt px 转；lift = 负重轮 / 悬挂活塞杆抬高 px）。 */
	private void drawPart(PoseStack ps, VertexConsumer vc, GiantKind k, int along, int y, double belt, double lift, int light, int overlay) {
		drawPart(ps, vc, k, along, y, belt, lift, light, overlay, 255, 0, 0, false, false);
	}

	private void drawPart(PoseStack ps, VertexConsumer vc, GiantKind k, int along, int y, double belt, double lift, int light, int overlay, int shade, double wear, double collapse, boolean fast, boolean coarse) {
		if (k == GiantKind.SUSP) {
			GiantMesh m = GiantMeshes.get(GiantMeshes.SUSP);
			ps.pushPose();
			ps.translate(0.0, y * 16.0, along * 16.0);
			if (m != null) m.drawPart(ps.last(), vc, light, overlay, shade, fast);
			if (coarse) {
				ps.popPose();
				return;
			}
			GiantMesh rod = GiantMeshes.get(GiantMeshes.SUSP_ROD);
			ps.translate(0.0, lift + 6 * collapse - wear, 16.0);
			if (collapse > 0) ps.mulPose(rotation.rotationX((float) (0.32 * collapse)));
			ps.translate(0.0, 0.0, -16.0);
			if (rod != null) rod.drawPart(ps.last(), vc, light, overlay, shade, fast);
			ps.popPose();
			return;
		}
		GiantMesh m = GiantMeshes.get(k == GiantKind.SPROCKET ? GiantMeshes.SPROCKET : k == GiantKind.IDLER ? GiantMeshes.IDLER : GiantMeshes.ROAD);
		if (m == null) return;
		ps.pushPose();
		ps.translate(0.0, (y + k.up / 2.0) * 16.0 + (k == GiantKind.ROAD ? lift : 0.0), (along + k.along / 2.0) * 16.0);
		if (wear > 0) {
			ps.translate(32, 0, 0);
			ps.mulPose(rotation.rotationZ((float) (0.045 * wear * Math.sin(belt / k.rimR()))));
			ps.translate(-32, 0, 0);
		}
		ps.mulPose(rotation.rotationX((float) (-belt / k.rimR())));
		m.drawPart(ps.last(), vc, light, overlay, shade, fast);
		ps.popPose();
	}

	private static double settle(double t) {
		t = Math.max(0, Math.min(1, t));
		return t * t * (3 - 2 * t);
	}

	private static double dangling(GiantDamage damage, int n, int pin) {
		for (int d = 0; d < 3; d++)
			if (damage.plateHp((pin + n - 1 - d) % n) <= 0 || damage.plateHp((pin + d) % n) <= 0)
				return d == 0 ? 1 : d == 1 ? 0.46 : 0.13;
		return 0;
	}

	private void drawLoss(PoseStack ps, VertexConsumer vc, GiantKind k, int along, int y, double lift,
			double age, int light, int overlay) {
		GiantMesh mesh = GiantMeshes.get(k == GiantKind.SPROCKET ? GiantMeshes.SPROCKET : k == GiantKind.IDLER ? GiantMeshes.IDLER : GiantMeshes.ROAD);
		if (mesh == null) return;
		ps.pushPose();
		double center = (y + k.up * 0.5) * 16 + lift;
		ps.translate(0, center, (along + k.along * 0.5) * 16);
		mesh.drawBank(ps.last(), vc, light, overlay, 95, 0);
		// Cosmetic fragments only, no extra entities or tracking packets. Keep the failed axle visible until repair.
		if (age < 22) for (int side = -1; side <= 1; side += 2) {
			double t = Math.max(0, age - (side > 0 ? 0.8 : 0));
			double pivot = 32 + side * 17, pitch = t * 0.14, out = 19 * (1 - Math.exp(-0.21 * t));
			double floor = Math.max(0, center - k.rimR());
			double drop = Math.min(floor, 0.19 * t * t - 1.18 * t);
			float scale = (float) (1 - 0.98 * settle((age - 15) / 7));
			ps.pushPose();
			ps.translate(pivot + side * out, -drop, side * t * 0.62);
			ps.mulPose(rotation.rotationZ((float) (-side * 0.44 * settle(t / 12))));
			ps.mulPose(rotation.rotationX((float) (pitch * side)));
			ps.scale(scale, scale, scale);
			ps.translate(-pivot, 0, 0);
			mesh.drawBank(ps.last(), vc, light, overlay, 155, side);
			ps.popPose();
		}
		ps.popPose();
	}

	@Override
	public boolean shouldRenderOffScreen(T be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 256;
	}
}
