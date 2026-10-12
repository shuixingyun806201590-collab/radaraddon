package com.yourname.radaraddon.bread.cannon;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ContraptionType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.CBCCannonContraptionTypes;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.ICannonContraptionType;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import javax.annotation.Nonnull;

/**
 * CBC {@code cannon_mount}：火焰喷射器本体 + 炮口方向连续炮管，跟底座俯仰偏航。
 * 无限弹药；最长喷 20 秒，打满后冷却 15 秒，炮管过热变红。
 */
public class MountedFlameLauncherContraption extends AbstractMountedCannonContraption {

	private int powered;
	private int heat;
	private int cool;
	private boolean lastOverheat;
	private long heatGameTime = Long.MIN_VALUE;
	private boolean canFireThisTick;
	private final int[] heatScratch = new int[2];

	@Override
	public boolean assemble(Level level, BlockPos pos) throws AssemblyException {
		BlockState start = level.getBlockState(pos);
		if (!FlameLauncherOps.isLauncher(start.getBlock())) {
			return false;
		}
		this.initialOrientation = FlameLauncherOps.facing(start);
		this.anchor = pos;
		this.startPos = BlockPos.ZERO;
		this.frontExtensionLength = 0;
		this.backExtensionLength = 0;
		if (!FlameLauncherOps.fillMounted(this, level, pos, this::getBlockEntityNBT)) {
			return false;
		}
		this.bounds = FlameLauncherOps.boundsOf(this);
		FlameLauncherOps.paintMounted(this, false);
		return true;
	}

	@Override
	public void tick(Level level, PitchOrientedContraptionEntity entity) {
		this.bounds = FlameLauncherOps.boundsOf(this);
		if (level == null || entity == null) {
			return;
		}
		if (level.isClientSide) {
			if (this.cool > 0) {
				this.cool--;
			}
			FlameLauncherOps.paintMounted(this, this.cool > 0);
			return;
		}
		if (!(level instanceof ServerLevel sl)) {
			return;
		}
		boolean want = this.powered > 0;
		if (advanceHeat(sl, entity, want) && want) {
			FlameLauncherOps.fireMounted(sl, entity, this);
		}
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
		this.powered = firePower;
	}

	@Override
	public void fireShot(ServerLevel level, PitchOrientedContraptionEntity entity) {
		if (level == null || entity == null) {
			return;
		}
		if (advanceHeat(level, entity, true)) {
			FlameLauncherOps.fireMounted(level, entity, this);
		}
	}

	void applyClientOverheat(boolean overheat) {
		this.cool = overheat ? FlameHeat.COOL_TICKS : 0;
		if (!overheat) {
			this.heat = 0;
		}
		FlameLauncherOps.paintMounted(this, overheat);
	}

	private boolean advanceHeat(ServerLevel sl, PitchOrientedContraptionEntity poce, boolean wantFire) {
		long t = sl.getGameTime();
		if (t != this.heatGameTime) {
			this.heatScratch[0] = this.heat;
			this.heatScratch[1] = this.cool;
			boolean was = FlameHeat.overheat(this.cool);
			this.canFireThisTick = FlameHeat.tick(this.heatScratch, wantFire);
			this.heat = this.heatScratch[0];
			this.cool = this.heatScratch[1];
			this.heatGameTime = t;
			boolean now = FlameHeat.overheat(this.cool);
			if (was != now || now != this.lastOverheat) {
				this.lastOverheat = now;
				FlameLauncherOps.paintMounted(this, now);
				sl.broadcastEntityEvent(poce, now ? FlameHeat.EVT_ON : FlameHeat.EVT_OFF);
			}
		}
		return this.canFireThisTick;
	}

	@Override
	public float getWeightForStress() {
		return Math.max(1.0F, this.blocks.size() * 2.0F);
	}

	@Override
	public Vec3 getInteractionVec(PitchOrientedContraptionEntity poce) {
		return poce.toGlobalVector(Vec3.atCenterOf(this.startPos), 1.0F);
	}

	@Override
	public ICannonContraptionType getCannonType() {
		return CBCCannonContraptionTypes.BIG_CANNON;
	}

	@Override
	public ContraptionType getType() {
		return RadarAddonContraptionTypes.MOUNTED_FLAME_LAUNCHER;
	}

	@Override
	public CompoundTag writeNBT(boolean spawnPacket) {
		CompoundTag tag = super.writeNBT(spawnPacket);
		tag.putInt("FlamePowered", this.powered);
		tag.putInt("FlameHeat", this.heat);
		tag.putInt("FlameCool", this.cool);
		return tag;
	}

	@Override
	public void readNBT(Level world, CompoundTag tag, boolean spawnData) {
		super.readNBT(world, tag, spawnData);
		this.powered = tag.getInt("FlamePowered");
		this.heat = tag.getInt("FlameHeat");
		this.cool = tag.getInt("FlameCool");
		this.lastOverheat = FlameHeat.overheat(this.cool);
		FlameLauncherOps.paintMounted(this, this.lastOverheat);
	}
}
