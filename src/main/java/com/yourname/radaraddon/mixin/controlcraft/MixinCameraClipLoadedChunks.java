package com.yourname.radaraddon.mixin.controlcraft;

import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/**
 * spark OrwYZ1kC28（11-01）：TPS 掉到 6–13 的 10 分钟里，33% 的主线程时间是控制学摄像头的测距射线
 * （{@code tickServer → updateOutputSignal → getClipDistance → clipBlock → VS clipIncludeShips → vanillaClip}）
 * 打进未加载区块，{@code ServerChunkCache.getChunkBlocking} 同步读盘/生成区块（加载区块数 6 万 → 10 万）。
 * <p>
 * 服务端射线只走已加载区块：按区块网格 DDA 找第一个未加载区块，把射线终点截在它前面；
 * 截短后没打中，就按原终点返回 MISS（与原版 MISS 同形），测距红石不变。客户端不动。
 * 只用 MC/VS/控制学类型，不硬引 radaraddon。
 */
@Mixin(value = CameraBlockEntity.class, remap = false)
public abstract class MixinCameraClipLoadedChunks {

	@Unique
	private static final int RADAR_MAX_CELLS = 4096;

	@Redirect(method = "clipBlock(Z)Lnet/minecraft/world/phys/BlockHitResult;",
			at = @At(value = "INVOKE",
					target = "Lorg/valkyrienskies/mod/common/world/RaycastUtilsKt;clipIncludeShips(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ClipContext;ZLjava/lang/Long;)Lnet/minecraft/world/phys/BlockHitResult;",
					remap = false),
			remap = false, require = 0)
	private BlockHitResult radaraddon$clipLoadedOnly(Level level, ClipContext ctx, boolean toWorld, Long shipId) {
		if (level == null || ctx == null || level.isClientSide()) {
			return RaycastUtilsKt.clipIncludeShips(level, ctx, toWorld, shipId);
		}
		Vec3 from = ctx.getFrom();
		Vec3 to = ctx.getTo();
		double t = radar$loadedFraction(level, from, to);
		if (t >= 1.0) {
			return RaycastUtilsKt.clipIncludeShips(level, ctx, toWorld, shipId);
		}
		Vec3 d = to.subtract(from);
		double len = d.length();
		BlockHitResult hit = null;
		double tb = len > 1.0e-6 ? Math.max(0.0, t - 0.01 / len) : 0.0;
		if (tb > 0.0) {
			Vec3 end = from.add(d.scale(tb));
			hit = RaycastUtilsKt.clipIncludeShips(level,
					new ClipContext(from, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, null), toWorld, shipId);
		}
		if (hit != null && hit.getType() != HitResult.Type.MISS) {
			return hit;
		}
		Vec3 back = from.subtract(to);
		return BlockHitResult.miss(to, Direction.getNearest(back.x, back.y, back.z), BlockPos.containing(to));
	}

	/**
	 * 射线（参数 0..1）在 XZ 区块网格上逐格走，返回进入第一个未加载区块时的参数；全程已加载返回 1。
	 * 只用 {@code getChunkNow}（不触发加载）。
	 */
	@Unique
	private static double radar$loadedFraction(Level level, Vec3 from, Vec3 to) {
		double x0 = from.x / 16.0, z0 = from.z / 16.0;
		double dx = to.x / 16.0 - x0, dz = to.z / 16.0 - z0;
		int cx = (int) Math.floor(x0), cz = (int) Math.floor(z0);
		int ex = (int) Math.floor(x0 + dx), ez = (int) Math.floor(z0 + dz);
		int sx = dx > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
		double tdx = dx != 0 ? 1.0 / Math.abs(dx) : Double.POSITIVE_INFINITY;
		double tdz = dz != 0 ? 1.0 / Math.abs(dz) : Double.POSITIVE_INFINITY;
		double tmx = dx != 0 ? (dx > 0 ? (cx + 1 - x0) : (x0 - cx)) * tdx : Double.POSITIVE_INFINITY;
		double tmz = dz != 0 ? (dz > 0 ? (cz + 1 - z0) : (z0 - cz)) * tdz : Double.POSITIVE_INFINITY;
		double entry = 0.0;
		for (int i = 0; i < RADAR_MAX_CELLS; i++) {
			if (level.getChunkSource().getChunkNow(cx, cz) == null) {
				return entry;
			}
			if (cx == ex && cz == ez) {
				return 1.0;
			}
			if (tmx < tmz) {
				entry = tmx;
				tmx += tdx;
				cx += sx;
			} else {
				entry = tmz;
				tmz += tdz;
				cz += sz;
			}
			if (entry >= 1.0) {
				return 1.0;
			}
		}
		return entry;
	}
}
