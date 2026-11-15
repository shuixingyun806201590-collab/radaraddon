package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

import javax.annotation.Nullable;

/**
 * GT-1 R2 巨型部件放在哪（用户 11-14「需要优化方块的放置，超级难放」；顶层类）。服务端放置 {@link GiantPartItem} 与客户端预览框
 * {@code client.GiantPlacePreview} 都用同一个 {@link #plan(BlockPlaceContext, GiantKind)}，输入同一份放置上下文，结果就是实际放的位置。
 * <ul>
 *   <li>点在已有巨型部件上（任意面）→ 接着它摆（朝向 / 4 格宽对齐跟它一样）。拿悬挂点负重轮 = 压在那只负重轮上；拿负重轮点悬挂 =
 *       塞到它下面（下面已有就接到旁边）。其余 = 沿履带接在它前头或后头：点它前 / 后端面就是那头，点侧面 / 顶面按点中的位置在它前半还是后半。
 *       高度照标准摆法：负重轮旁接主动轮 / 诱导轮高 1 格，主动轮 / 诱导轮旁接负重轮低 1 格，同类同高；挨着悬挂接 = 按它下面那只负重轮算。</li>
 *   <li>别处 → 点的那格起往前（玩家朝向）、往上铺开，横向以点的那格为中心（宽 4 格里的第 2 格）。在 VS 船上按船坐标里的朝向算。</li>
 * </ul>
 * GT-1 R3（用户 11-15「绿框根本不是最终放的」「能放下的给我说放不下」）：原来不接着摆时用玩家世界朝向，VS 放方块时会把玩家临时换成
 * 船坐标再定朝向（VS MixinBlockItem），船转过角度后两边差 90° / 180°：框画在一处、实际按另一处查空间。现在朝向在这里按船坐标定，
 * 放置一律走 {@link GiantPlaceContext}（根格 / 朝向写死），不再交给原版或 VS 重新算。
 * {@link #fits} = 占格都能放（在世界里、可替换、没有挡着的生物 / 玩家）。
 */
public final class GiantPlacement {
	/** 不接着摆时点的那格在宽度方向是第几格（0..3，横向居中）。 */
	static final int CENTRE_C = 1;

	public final BlockPos root;
	public final Direction facing;
	public final GiantKind kind;
	/** 接着已有部件摆的。 */
	public final boolean snapped;
	public final boolean fits;

	private GiantPlacement(BlockPos root, Direction facing, GiantKind kind, boolean snapped, boolean fits) {
		this.root = root;
		this.facing = facing;
		this.kind = kind;
		this.snapped = snapped;
		this.fits = fits;
	}

	/** 放置上下文 → 放哪（服务端放置与客户端预览同一份；{@code ctx} = 原版那份，不是 {@link GiantPlaceContext}）。 */
	public static GiantPlacement plan(BlockPlaceContext ctx, GiantKind k) {
		Level level = ctx.getLevel();
		Direction face = ctx.getClickedFace();
		BlockPos hitPos = ctx.replacingClickedOnBlock() ? ctx.getClickedPos() : ctx.getClickedPos().relative(face.getOpposite());
		BlockState hs = level.getBlockState(hitPos);
		GiantKind k0 = GiantParts.kindOf(hs);
		if (k0 != null) return attach(ctx, hitPos, hs, k0, face, k);
		Direction f = facing(ctx);
		BlockPos root = ctx.getClickedPos().relative(GiantParts.lateral(f), -CENTRE_C);
		return new GiantPlacement(root, f, k, false, fits(ctx, root, f, k));
	}

	private static GiantPlacement attach(BlockPlaceContext ctx, BlockPos hitPos, BlockState hs, GiantKind k0, Direction face, GiantKind k) {
		Direction f0 = hs.getValue(GiantParts.FACING);
		BlockPos r0 = GiantParts.rootOf(hitPos, hs, k0);
		BlockPos stack = k == GiantKind.SUSP && k0 == GiantKind.ROAD ? r0.above(GiantKind.ROAD.up)
				: k == GiantKind.ROAD && k0 == GiantKind.SUSP ? r0.below(GiantKind.ROAD.up) : null;
		if (stack != null) {
			boolean ok = fits(ctx, stack, f0, k);
			// 悬挂只压在点的那只负重轮上（挡住 = 红框，不跑去旁边悬空摆）；负重轮下面已有 = 接到旁边
			if (ok || k == GiantKind.SUSP) return new GiantPlacement(stack, f0, k, true, ok);
		}
		boolean front = face == f0 || (face != f0.getOpposite() && alongFrac(ctx.getClickLocation(), hitPos, hs, k0, r0, f0) >= 0.5);
		BlockPos at = front ? r0.relative(f0, k0.along) : r0.relative(f0, -k.along);
		BlockPos root = new BlockPos(at.getX(), r0.getY() + dy(k0, k), at.getZ());
		return new GiantPlacement(root, f0, k, true, fits(ctx, root, f0, k));
	}

	/** 点中的位置在那件部件沿履带的第几成（0 = 后端、1 = 前端）：点中位置不在命中格里（VS 给的世界坐标）就按命中格是第几排。 */
	static double alongFrac(@Nullable Vec3 loc, BlockPos hitPos, BlockState hs, GiantKind k0, BlockPos r0, Direction f0) {
		Vec3 c = Vec3.atCenterOf(hitPos);
		if (loc != null && Math.abs(loc.x - c.x) <= 0.51 && Math.abs(loc.y - c.y) <= 0.51 && Math.abs(loc.z - c.z) <= 0.51) {
			double t = loc.subtract(Vec3.atCenterOf(r0)).dot(Vec3.atLowerCornerOf(f0.getNormal())) + 0.5;
			return t / k0.along;
		}
		return (k0.a(hs.getValue(GiantParts.PART)) + 0.5) / k0.along;
	}

	/** 不接着摆时的部件朝向 = 玩家水平朝向；点在 VS 船上 = 换到船坐标里取最近的水平方向（同 VS 放方块时的换算）。 */
	static Direction facing(BlockPlaceContext ctx) {
		Direction f = ctx.getHorizontalDirection();
		Player p = ctx.getPlayer();
		if (p == null) return f;
		Object ship = VsPhysics.shipAt(ctx.getLevel(), ctx.getClickedPos());
		if (ship == null) return f;
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 local = VsPhysics.directionToLocal(ship, new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw)), ctx.getLevel().isClientSide);
		if (local == null || local.x * local.x + local.z * local.z < 1e-6) return f;
		return Direction.getNearest(local.x, 0.0, local.z);
	}

	/** 沿履带挨着接时新部件底比旁边那件底高几格（标准摆法：诱导轮 / 主动轮比负重轮高 1 格，悬挂压在负重轮上）。 */
	static int dy(GiantKind beside, GiantKind k) {
		int base = beside == GiantKind.SUSP ? -GiantKind.ROAD.up : 0;   // 挨着悬挂 = 按它下面那只负重轮
		GiantKind b = beside == GiantKind.SUSP ? GiantKind.ROAD : beside;
		boolean bEnd = b != GiantKind.ROAD, kEnd = k == GiantKind.SPROCKET || k == GiantKind.IDLER;
		if (k == GiantKind.SUSP) return base + (bEnd ? -1 : 0) + GiantKind.ROAD.up;
		if (bEnd == kEnd) return base;
		return base + (kEnd ? 1 : -1);
	}

	/** 占格都在世界里、都可替换（与 {@link GiantParts#placement} 同一判据）、没有挡着放方块的生物 / 玩家。 */
	static boolean fits(BlockPlaceContext ctx, BlockPos root, Direction f, GiantKind k) {
		Level level = ctx.getLevel();
		for (int i = 0; i < k.parts(); i++) {
			BlockPos p = GiantParts.partPos(root, f, k, i);
			if (!level.isInWorldBounds(p) || !level.getWorldBorder().isWithinBounds(p) || !level.getBlockState(p).canBeReplaced(ctx)) return false;
		}
		return level.isUnobstructed(null, Shapes.create(box(root, f, k)));
	}

	/** 占格的外框（方块坐标；预览画框用）。 */
	public AABB box() {
		return box(root, facing, kind);
	}

	static AABB box(BlockPos root, Direction f, GiantKind k) {
		BlockPos far = GiantParts.partPos(root, f, k, k.parts() - 1);
		return new AABB(Math.min(root.getX(), far.getX()), Math.min(root.getY(), far.getY()), Math.min(root.getZ(), far.getZ()),
				Math.max(root.getX(), far.getX()) + 1, Math.max(root.getY(), far.getY()) + 1, Math.max(root.getZ(), far.getZ()) + 1);
	}

	/** 手里这个物品是巨型部件 → 种类，否则 null。 */
	@Nullable
	public static GiantKind kindOf(net.minecraft.world.item.ItemStack stack) {
		return stack.getItem() instanceof net.minecraft.world.item.BlockItem bi ? GiantParts.kindOf(bi.getBlock().defaultBlockState()) : null;
	}
}
