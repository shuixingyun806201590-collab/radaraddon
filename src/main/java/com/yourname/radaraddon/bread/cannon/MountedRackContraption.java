package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ContraptionType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.forge.mixin_interface.GetItemStorage;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.CBCCannonContraptionTypes;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.ICannonContraptionType;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import javax.annotation.Nonnull;

/**
 * CBC {@code cannon_mount} assembly for {@code radaraddon:rack} and loaded pylons.
 * Pitch/yaw come from the mount; FCR / airborne radar fire via {@link ContraptionRackAccess}.
 */
public class MountedRackContraption extends AbstractMountedCannonContraption implements GetItemStorage {

	public static AbstractMountedCannonContraption aircraftMount(BlockState state) {
		return state.getBlock() instanceof com.yourname.radaraddon.cannon.AircraftCannonBlock
				? new com.yourname.radaraddon.cannon.MountedAircraftCannonContraption() : null;
	}

	public static boolean canAssemble(BlockState state) {
		return MountableWeaponRack.isFamily(state);
	}

	@Override
	public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
		BlockState startState = level.getBlockState(pos);
		if (!canAssemble(startState)) {
			return false;
		}
		this.initialOrientation = MountableWeaponRack.facing(startState);
		this.anchor = pos;
		this.startPos = BlockPos.ZERO;
		this.frontExtensionLength = 0;
		this.backExtensionLength = 0;
		if (!fillOrigin(level, pos)) {
			return false;
		}
		this.bounds = tightBounds();
		return true;
	}

	/**
	 * One pylon per mount. Adjacent family blocks used to BFS into one huge
	 * contraption whose inflated AABB overlapped the hull and stalled the turret.
	 */
	private boolean fillOrigin(Level level, BlockPos origin) {
		this.getBlocks().clear();
		this.presentBlockEntities.clear();
		BlockState state = level.getBlockState(origin);
		if (!MountableWeaponRack.isFamily(state)) {
			return false;
		}
        if (state.getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock) {
            for (BlockPos offset : com.yourname.radaraddon.fleet.FleetStructure.cells(state)) {
                if (offset.equals(BlockPos.ZERO)) continue;
                BlockPos partPos=origin.offset(offset);
                if (!com.yourname.radaraddon.fleet.FleetStructure.owns(level,partPos,origin)) return false;
                CompoundTag partTag=this.getBlockEntityNBT(level,partPos);
                this.getBlocks().put(offset,new StructureBlockInfo(offset,level.getBlockState(partPos),partTag));
                BlockEntity part=BlockEntity.loadStatic(offset,level.getBlockState(partPos),partTag);
                if(part!=null){part.setLevel(level);this.presentBlockEntities.put(offset,part);}
            }
        }
		CompoundTag nbt = this.getBlockEntityNBT(level, origin);
		this.getBlocks().put(BlockPos.ZERO, new StructureBlockInfo(BlockPos.ZERO, state, nbt));
		if (nbt != null) {
			BlockEntity be = BlockEntity.loadStatic(BlockPos.ZERO, state, nbt);
			if (be != null) {
				be.setLevel(level);
				this.presentBlockEntities.put(BlockPos.ZERO, be);
			}
		}
		return true;
	}

	private AABB tightBounds() {
		AABB bb = new AABB(BlockPos.ZERO);
		for (BlockPos p : this.getBlocks().keySet()) {
			bb = bb.minmax(new AABB(p));
		}
		return bb;
	}

	@Override
	public void tick(Level level, PitchOrientedContraptionEntity entity) {
		// Fleet launch lids finish before the server creates the projectile, also while mounted.
        if (!level.isClientSide) for (var entry : new java.util.ArrayList<>(presentBlockEntities.entrySet())) {
            if (entry.getValue() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlockEntity fleet) {
                var info = getBlocks().get(entry.getKey());
                if (info != null) fleet.setBlockState(info.state());
                fleet.advance(entity, entry.getKey(), anchor.offset(entry.getKey()));
            }
        }
        // Do not call super: CBC bakes rotation into an inflated AABB that overlaps the ship.
		this.bounds = tightBounds();
	}

	@Override
	public float maximumDepression(@Nonnull ControlPitchContraption controller) {
		return 90.0F;
	}

	@Override
	public float maximumElevation(@Nonnull ControlPitchContraption controller) {
		return 90.0F;
	}

	@Override
	public void onRedstoneUpdate(ServerLevel level, PitchOrientedContraptionEntity entity, boolean togglePower,
			int firePower, ControlPitchContraption controller) {
		if (togglePower && firePower > 0) {
			fireShot(level, entity);
		}
	}

	@Override
	public void fireShot(ServerLevel level, PitchOrientedContraptionEntity entity) {
		ContraptionRackAccess.fireAllOn(level, entity);
	}

	@Override
	public float getWeightForStress() {
		return Math.max(1.0F, this.blocks.size() * 1.5F);
	}

	@Override
	public Vec3 getInteractionVec(PitchOrientedContraptionEntity poce) {
		return poce.toGlobalVector(Vec3.atCenterOf(this.startPos), 1.0F);
	}

	@Override
	public LazyOptional<IItemHandler> getItemStorage() {
		return LazyOptional.of(() -> new ContraptionRackItemHandler(this));
	}

	@Override
	public ICannonContraptionType getCannonType() {
		return CBCCannonContraptionTypes.BIG_CANNON;
	}

	@Override
	public ContraptionType getType() {
		return RadarAddonContraptionTypes.MOUNTED_WEAPON_RACK;
	}
}
