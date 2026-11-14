package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;

/**
 * GT-1 R2 巨型部件放在哪（用户 11-14「需要优化方块的放置，超级难放」；服务端放置 {@link GiantPartItem} 与客户端预览框
 * {@code client.GiantPlacePreview} 同一份算法，顶层类）：
 * <ul>
 *   <li>点在已有巨型部件上 → 接着它摆（朝向 / 4 格宽对齐跟它一样）：点它沿履带的前 / 后端面 = 紧挨着接在那头；拿悬挂点负重轮顶面 = 正好压在
 *       那只负重轮上。高度照标准摆法：负重轮旁接主动轮 / 诱导轮高 1 格、主动轮 / 诱导轮旁接负重轮低 1 格、同类同高；挨着悬挂接 = 按它下面那只负重轮算；</li>
 *   <li>别处 → 原来的放法（点的那格 = 根格，沿玩家朝向往前、往上、往右铺开）。</li>
 * </ul>
 * {@link #fits} = 占格都能放（在世界里、可替换）。
 */
public final class GiantPlacement {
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

	/**
	 * @param hitPos      准星点中的方块
	 * @param face        点中的面
	 * @param defaultRoot 不接着摆时的根格（= 原版放置位置：点中的格可替换就是它，否则它朝 face 那一格）
	 * @param playerFacing 玩家水平朝向（不接着摆时的部件朝向）
	 */
	public static GiantPlacement plan(Level level, BlockPos hitPos, Direction face, BlockPos defaultRoot, Direction playerFacing, GiantKind k) {
		BlockPos root = defaultRoot;
		Direction f = playerFacing;
		boolean snapped = false;
		BlockState hs = level.getBlockState(hitPos);
		GiantKind k0 = GiantParts.kindOf(hs);
		if (k0 != null) {
			Direction f0 = hs.getValue(GiantParts.FACING);
			BlockPos r0 = GiantParts.rootOf(hitPos, hs, k0);
			BlockPos at = null;
			if (face == Direction.UP && k == GiantKind.SUSP && k0 == GiantKind.ROAD) {
				at = r0.above(GiantKind.ROAD.up);
			} else if (face == f0) {
				at = r0.relative(f0, k0.along);
			} else if (face == f0.getOpposite()) {
				at = r0.relative(f0, -k.along);
			}
			if (at != null) {
				int y = at.getY();
				if (face.getAxis().isHorizontal()) y = r0.getY() + dy(k0, k);
				root = new BlockPos(at.getX(), y, at.getZ());
				f = f0;
				snapped = true;
			}
		}
		return new GiantPlacement(root, f, k, snapped, fits(level, root, f, k));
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

	/** 占格都在世界里、都可替换。 */
	public static boolean fits(Level level, BlockPos root, Direction f, GiantKind k) {
		for (int i = 0; i < k.parts(); i++) {
			BlockPos p = GiantParts.partPos(root, f, k, i);
			if (!level.isInWorldBounds(p) || !level.getWorldBorder().isWithinBounds(p) || !level.getBlockState(p).canBeReplaced()) return false;
		}
		return true;
	}

	/** 占格的外框（方块坐标；预览画框用）。 */
	public AABB box() {
		BlockPos far = GiantParts.partPos(root, facing, kind, kind.parts() - 1);
		return new AABB(Math.min(root.getX(), far.getX()), Math.min(root.getY(), far.getY()), Math.min(root.getZ(), far.getZ()),
				Math.max(root.getX(), far.getX()) + 1, Math.max(root.getY(), far.getY()) + 1, Math.max(root.getZ(), far.getZ()) + 1);
	}

	/** 手里这个物品是巨型部件 → 种类，否则 null。 */
	@Nullable
	public static GiantKind kindOf(net.minecraft.world.item.ItemStack stack) {
		return stack.getItem() instanceof net.minecraft.world.item.BlockItem bi ? GiantParts.kindOf(bi.getBlock().defaultBlockState()) : null;
	}
}
