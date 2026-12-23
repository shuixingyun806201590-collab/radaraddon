package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.FighterAirPilot;
import com.yourname.radaraddon.deadlystrike.DsAirPilotClaim;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 船上的空战脑。逻辑在 {@link FighterAirPilot}，勿在本类写内部 record。
 */
public class FighterAirBrainBlockEntity extends BlockEntity {

	private final FighterAirPilot pilot = new FighterAirPilot();

	public FighterAirBrainBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.FIGHTER_AIR_BRAIN_ENTITY.get(), pos, state);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, FighterAirBrainBlockEntity e) {
		if (level.isClientSide || !(level instanceof ServerLevel sl)) return;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		long myId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (myId == 0L || com.yourname.radaraddon.campaign.CampaignFlightRuntime.ownsBrain(sl,myId,e)) return;
		drive(sl,pos,e,ship,myId);
	}

	/** The campaign dispatches the same saved pilot even when a shipyard block
	 * isn't ticking. Its console and program keep their existing lifecycle. */
	public static void drive(ServerLevel sl, BlockPos pos, FighterAirBrainBlockEntity e, Object ship, long myId) {
		if (!DsAirPilotClaim.tryOnce(myId, sl.getGameTime())) {
			return;
		}
		e.pilot.tick(sl, pos, ship, myId);
		e.setChanged();
	}

	@Override
	public void setRemoved() {
		if (level instanceof ServerLevel sl) {
			pilot.onRemoved(sl, worldPosition);
		}
		super.setRemoved();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		pilot.save(tag);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		pilot.load(tag);
	}
}
