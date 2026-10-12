package com.yourname.radaraddon.cannon.naval;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBehavior;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.IBigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.sliding_breech.SlidingBreechBlock;
import rbasamoyai.createbigcannons.cannons.big_cannons.cannon_end.BigCannonEndBlock;

/**
 * 巨炮只能跟配套螺纹炮闩组段。CBC 滑动闩/速射闩/钢螺闩/炮尾不能接上，
 * 这样动力臂和弹药架（都要求速射闩）装不进去。顶层类，禁止内部类型。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class NavalCannonJoin {

	private NavalCannonJoin() {}

	public static boolean allows(@Nullable Block a, @Nullable Block b) {
		if (a == null || b == null) {
			return true;
		}
		if (!NavalCannonIds.isNavalBlock(a) && !NavalCannonIds.isNavalBlock(b)) {
			return true;
		}
		return !isForbiddenBreech(a) && !isForbiddenBreech(b);
	}

	public static boolean isForbiddenBreech(@Nullable Block block) {
		if (block == null) {
			return false;
		}
		if (block instanceof NavalScrewBreechBlock) {
			return false;
		}
		if (block instanceof ScrewBreechBlock
				|| block instanceof SlidingBreechBlock
				|| block instanceof QuickfiringBreechBlock
				|| block instanceof BigCannonEndBlock) {
			return true;
		}
		String n = block.getClass().getName();
		return n.contains("IncompleteSlidingBreech") || n.contains("IncompleteScrewBreech");
	}

	@SubscribeEvent
	public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
		if (!(event.getLevel() instanceof Level level)) {
			return;
		}
		afterPlace(level, event.getPos());
	}

	public static void afterPlace(@Nullable Level level, @Nullable BlockPos pos) {
		if (level == null || pos == null || level.isClientSide) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		Block self = state.getBlock();
		if (!(self instanceof BigCannonBlock cBlock)) {
			return;
		}
		if (!NavalCannonIds.isNavalBlock(self) && !touchesNaval(level, pos, cBlock, state)) {
			return;
		}
		Direction facing = cBlock.getFacing(state);
		if (facing == null) {
			return;
		}
		disconnectIfIllegal(level, pos, facing);
		disconnectIfIllegal(level, pos, facing.getOpposite());
	}

	private static boolean touchesNaval(Level level, BlockPos pos, BigCannonBlock cBlock, BlockState state) {
		Direction facing = cBlock.getFacing(state);
		if (facing == null) {
			return false;
		}
		return NavalCannonIds.isNavalBlock(level.getBlockState(pos.relative(facing)).getBlock())
				|| NavalCannonIds.isNavalBlock(level.getBlockState(pos.relative(facing.getOpposite())).getBlock());
	}

	private static void disconnectIfIllegal(Level level, BlockPos pos, Direction dir) {
		BlockPos npos = pos.relative(dir);
		Block self = level.getBlockState(pos).getBlock();
		Block other = level.getBlockState(npos).getBlock();
		if (allows(self, other)) {
			return;
		}
		clearFace(level, pos, dir);
		clearFace(level, npos, dir.getOpposite());
	}

	private static void clearFace(Level level, BlockPos pos, Direction dir) {
		BlockEntity be = level.getBlockEntity(pos);
		if (!(be instanceof IBigCannonBlockEntity cbe)) {
			return;
		}
		Object raw = cbe.cannonBehavior();
		if (!(raw instanceof BigCannonBehavior bb)) {
			return;
		}
		bb.setConnectedFace(dir, false);
		bb.setWelded(dir, false);
	}
}
