package com.yourname.radaraddon.ai.ground.core;

import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvCombat;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 地面 AI 核心的方块实体（GV-1）：向 {@link GroundCores} 报到 / 注销；服务端每 tick 让 {@link GroundPilots} 跑本船驾驶员并写驱动覆盖。
 * 可选 DriveModel NBT 保存卡车测试车型；旧核心仍自动识别履带/轮胎。被拆（不是区块卸载）→ AI 放手、本船驻车（{@code GroundDriveOverride.park}）。顶层类。
 */
public class GroundCoreBlockEntity extends BlockEntity {
	private boolean unloading;
	private String driveModel="";
    private com.yourname.radaraddon.limb.StalkerCore stalker;
	/** A failed IFV8 build must not arm itself later merely because it left the spawn queue. */
	private boolean ifvCombatBlocked;
	private boolean guardCombatBlocked;

	public GroundCoreBlockEntity(BlockPos pos, BlockState state) {
		super(GroundCoreRegistry.CORE_BE.get(), pos, state);
	}

	/** 服务端 tick（{@link GroundCoreTicker}）。 */
	void serverTick() {
		if (level == null || level.isClientSide || !VsPhysics.isLiveLevel(level)) return;
        if (stalker!=null && level instanceof net.minecraft.server.level.ServerLevel server) {
            stalker.tick(server);
            return; // The limb walker is the sole driver. A GroundPilot would take its lease.
        }
		if (level instanceof net.minecraft.server.level.ServerLevel server
				&& !GroundGuardCasualties.tick(server, this, driveModel)) return;
		GroundPilots.coreTick(level, worldPosition, facing(), driveModel);
        if(("truck".equals(driveModel) || "ifv8".equals(driveModel)) && getPersistentData().hasUUID("SupportOwner")
                && level instanceof net.minecraft.server.level.ServerLevel server){
            long ship=getPersistentData().getLong("SupportHull");
            if(ship<=0 || VsPhysics.shipId(VsPhysics.shipAt(server,worldPosition))!=ship
                    || !com.yourname.radaraddon.campaign.FriendlyArmor.ready(server,ship,this))return;
        }
		if ("ifv8".equals(driveModel) && level instanceof net.minecraft.server.level.ServerLevel server) {
			if (ifvCombatBlocked) GroundIfvCombat.coreRemoved(level, worldPosition);
			else GroundIfvCombat.coreTick(server, worldPosition, driveModel);
		}
		if (GroundGuardCombat.supports(driveModel) && level instanceof net.minecraft.server.level.ServerLevel server) {
			if (guardCombatBlocked) GroundGuardCombat.coreRemoved(level, worldPosition);
			else GroundGuardCombat.coreTick(server, worldPosition, driveModel);
		}
	}

	@Override
	public void load(net.minecraft.nbt.CompoundTag tag) {
		if (level != null && !level.isClientSide) {
			GroundGuardCombat.coreRemoved(level, worldPosition);
			GroundGuardCasualties.coreUnloaded(level, worldPosition);
		}
        if (stalker!=null) stalker.detach();
		super.load(tag);
		driveModel = tag.getString("DriveModel");
        stalker = "s50".equals(driveModel) ? new com.yourname.radaraddon.limb.StalkerCore(this,tag) : null;
		ifvCombatBlocked = tag.getBoolean("IfvCombatBlocked");
		guardCombatBlocked = tag.getBoolean("GuardCombatBlocked");
	}

	@Override
	protected void saveAdditional(net.minecraft.nbt.CompoundTag tag) {
		super.saveAdditional(tag);
        if (stalker!=null) stalker.save(tag);
		if (!driveModel.isEmpty()) tag.putString("DriveModel", driveModel);
		if (ifvCombatBlocked) tag.putBoolean("IfvCombatBlocked", true);
		else tag.remove("IfvCombatBlocked");
		if (guardCombatBlocked) tag.putBoolean("GuardCombatBlocked", true);
		else tag.remove("GuardCombatBlocked");
	}

	/** Spawn-result latch, persisted only when blocked; old successful cores keep their existing default-on behavior. */
	public void setIfvCombatBlocked(boolean blocked) {
		if (ifvCombatBlocked == blocked) return;
		ifvCombatBlocked = blocked;
		setChanged();
	}

	public void setGuardCombatBlocked(boolean blocked) {
		if (guardCombatBlocked == blocked) return;
		guardCombatBlocked = blocked;
		setChanged();
	}

	private Direction facing() {
		BlockState s = getBlockState();
		return s.hasProperty(HorizontalDirectionalBlock.FACING) ? s.getValue(HorizontalDirectionalBlock.FACING) : Direction.NORTH;
	}

	@Override
	public void onLoad() {
		super.onLoad();
		unloading = false;
		if (level != null && !level.isClientSide) GroundCores.loaded(level, worldPosition);
	}

	@Override
	public void setRemoved() {
        if (stalker!=null) stalker.detach();
		if (level != null && !level.isClientSide) {
			GroundIfvCombat.coreRemoved(level, worldPosition);
			GroundGuardCombat.coreRemoved(level, worldPosition);
			GroundGuardCasualties.coreUnloaded(level, worldPosition);
			GroundCores.removed(level, worldPosition);
			// 区块卸载也会走到这里：只有真被拆 / 打掉才让 AI 放手并驻车
			if (!unloading && stalker==null && VsPhysics.isLiveLevel(level)) GroundPilots.coreBroken(level, worldPosition, facing());
		}
		super.setRemoved();
	}

	@Override
	public void onChunkUnloaded() {
        if (stalker!=null) stalker.detach();
		unloading = true;
		if (level != null && !level.isClientSide) {
			GroundIfvCombat.coreRemoved(level, worldPosition);
			GroundGuardCombat.coreRemoved(level, worldPosition);
			GroundGuardCasualties.coreUnloaded(level, worldPosition);
			GroundCores.removed(level, worldPosition);
			GroundPilots.coreUnloaded(level, worldPosition);
		}
		super.onChunkUnloaded();
	}
}
