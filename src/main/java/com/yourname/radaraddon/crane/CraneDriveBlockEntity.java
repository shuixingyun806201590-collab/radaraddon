package com.yourname.radaraddon.crane;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity;
import com.yourname.radaraddon.crane.rig.CraneRigLayout;
import com.yourname.radaraddon.ordnance.KineticDriveMath;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Turret drive (KD-1): a Create stress consumer that turns its shaft speed into commands for one channel of the
 * turret tree it is linked to (server). Speed != 0: every level of the channel heads for the limit on that side at a
 * speed from the RPM (Create bearing / piston rates); speed back to 0: they hold once, after which the seat keys and
 * the GUI work again. Stress: Create's bearing default; on the hoist channel plus a little per tonne hanging from the
 * hooks (LIFT-3, refreshed once a second, the network told only on a change over 5%). RIG-3: linked to a crane base
 * instead, it only reports its channel's speed to the base every tick (CraneBaseBlockEntity.reportDrive). Top-level class.
 */
public class CraneDriveBlockEntity extends KineticBlockEntity {

	/** Most drive blocks walked through to find the turret. */
	static final int MAX_CHAIN = 16;
	private static final int RELINK_TICKS = 20;
	private static final int STRESS_REFRESH_TICKS = 20;

	@Nullable
	private BlockPos linked;
	/** RIG-P: the last logged link was a crane base. */
	private boolean rigWas;
	private int relink;
	private float lastRpm;
	private float stressImpact = KineticDriveMath.STRESS_IMPACT;
	private int stressCooldown;

	public CraneDriveBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public CraneDriveBlockEntity(BlockPos pos, BlockState state) {
		this(RadarAddonMod.CRANE_DRIVE_BE.get(), pos, state);
	}

	@Override
	public float calculateStressApplied() {
		if (level != null && level.isClientSide() && lastStressApplied > 0.0F) {
			// goggles: the load is only known on the server; Create syncs its figure (network tag AddedStress)
			return lastStressApplied;
		}
		this.lastStressApplied = stressImpact;
		return stressImpact;
	}

	public CraneDriveChannel channel() {
		BlockState st = getBlockState();
		return st.hasProperty(CraneDriveBlock.CHANNEL) ? st.getValue(CraneDriveBlock.CHANNEL) : CraneDriveChannel.LUFF;
	}

	@Override
	public void tick() {
		super.tick();
		if (level == null || level.isClientSide()) {
			return;
		}
		if (linked == null || --relink <= 0 || !isTarget(level.getBlockEntity(linked))) {
			BlockPos was = linked;
			linked = findTurret(level, worldPosition);
			relink = RELINK_TICKS;
			if (!java.util.Objects.equals(was, linked) && com.yourname.radaraddon.crane.rig.CraneRigProbeLog.on()
					&& (linked != null && level.getBlockEntity(linked) instanceof CraneBaseBlockEntity || rigWas)) {
				// RIG-P: a crane base link changed (turret links are not probed here)
				rigWas = linked != null && level.getBlockEntity(linked) instanceof CraneBaseBlockEntity;
				com.yourname.radaraddon.crane.rig.CraneRigProbeLog.driveLink(worldPosition, channel().getSerializedName(),
						linked == null ? "nothing" : (rigWas ? "crane base " : "turret ") + linked.toShortString());
			}
		}
		OrdinanceTelBlockEntity tel = linked != null && level.getBlockEntity(linked) instanceof OrdinanceTelBlockEntity t ? t : null;
		CraneBaseBlockEntity base = tel == null && linked != null && level.isLoaded(linked)
				&& level.getBlockEntity(linked) instanceof CraneBaseBlockEntity b ? b : null;
		if (--stressCooldown <= 0) {
			stressCooldown = STRESS_REFRESH_TICKS;
			refreshStress(tel, base);
		}
		if (base != null) {
			// RIG-3: a crane base takes this channel's speed as a report; its own tick turns it into joint commands
			if (base.assembled()) {
				base.reportDrive(rigKind(channel()), getSpeed());
			}
			return;
		}
		float rpm = getSpeed();
		if (rpm == 0.0F && lastRpm == 0.0F) {
			return;
		}
		lastRpm = rpm;
		if (tel == null || !tel.taov$isAssembled()) {
			return;
		}
		try {
			CraneDriveChannel ch = channel();
			if (ch == CraneDriveChannel.TURRET) {
				// the turret itself turns too (user 11-03: the drive must work from any side, not by feeding its shaft)
				tel.driveTurret(rpm);
			}
			OrdinanceTelNestOps.driveChannel(tel.getMovedContraption(), ch, rpm);
		} catch (Throwable t) {
			OrdinanceTelNestOps.warnDrive(t);
		}
	}

	/**
	 * LIFT-3: the hoist channel's stress follows the load hanging from the hooks; the other channels stay at the default.
	 * RIG-5: the same for a crane base's hooks.
	 */
	private void refreshStress(@Nullable OrdinanceTelBlockEntity tel, @Nullable CraneBaseBlockEntity base) {
		double load = 0.0;
		if (channel() == CraneDriveChannel.HOIST && tel != null && tel.taov$isAssembled()) {
			try {
				load = CraneLiftOps.liftedMass(level, tel);
			} catch (Throwable t) {
				OrdinanceTelNestOps.warnDrive(t);
			}
		} else if (channel() == CraneDriveChannel.HOIST && base != null && base.assembled()) {
			try {
				load = com.yourname.radaraddon.crane.rig.CraneRigLift.liftedMass(level, base);
			} catch (Throwable t) {
				OrdinanceTelNestOps.warnDrive(t);
			}
			float to = KineticDriveMath.driveStress(load);
			if (Math.abs(to - stressImpact) > 0.05F * Math.max(stressImpact, 1.0E-3F)
					&& com.yourname.radaraddon.crane.rig.CraneRigProbeLog.on()) {
				com.yourname.radaraddon.crane.rig.CraneRigProbeLog.driveStress(worldPosition, to, load);
			}
		}
		float next = KineticDriveMath.driveStress(load);
		if (Math.abs(next - stressImpact) <= 0.05F * Math.max(stressImpact, 1.0E-3F)) {
			return;
		}
		stressImpact = next;
		lastStressApplied = next;
		if (hasNetwork()) {
			getOrCreateNetwork().updateStressFor(this, next);
		}
	}

	/** What a drive works on: an ordinance_tel, or (RIG-3) a crane base. */
	static boolean isTarget(@Nullable net.minecraft.world.level.block.entity.BlockEntity be) {
		return be instanceof OrdinanceTelBlockEntity || be instanceof CraneBaseBlockEntity;
	}

	/** RIG-3: the crane rig joint kind (drive source) a channel works: turret = slew, luff, boom = slide, hoist. */
	static int rigKind(CraneDriveChannel ch) {
		return switch (ch) {
			case TURRET -> CraneRigLayout.ROOT;
			case LUFF -> CraneRigLayout.LUFF;
			case BOOM -> CraneRigLayout.SLIDE;
			case HOIST -> CraneRigLayout.HOIST;
		};
	}

	/**
	 * The ordinance_tel (or, RIG-3, crane base) this drive works on: one touching it, or touching another drive block
	 * that touches it (walked through at most MAX_CHAIN drive blocks); the first found. Null if none.
	 */
	@Nullable
	public static BlockPos findTurret(Level level, BlockPos start) {
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		Set<BlockPos> seen = new HashSet<>();
		q.add(start);
		seen.add(start);
		while (!q.isEmpty() && seen.size() <= MAX_CHAIN) {
			BlockPos at = q.removeFirst();
			for (Direction d : Direction.values()) {
				BlockPos n = at.relative(d);
				if (!level.isLoaded(n)) {
					continue;
				}
				if (isTarget(level.getBlockEntity(n))) {
					return n.immutable();
				}
				if (CraneDriveBlock.isDrive(level.getBlockState(n)) && seen.add(n.immutable())) {
					q.add(n.immutable());
				}
			}
		}
		return null;
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		CraneDriveChannel ch = channel();
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.crane_drive.goggles",
				Component.translatable("radaraddon.crane_drive.channel." + ch.getSerializedName())))
				.withStyle(ChatFormatting.GRAY));
		BlockPos at = level == null ? null : findTurret(level, worldPosition);
		tooltip.add(Component.literal("    ").append(Component.translatable(at != null ? "radaraddon.crane_drive.linked"
				: "radaraddon.crane_drive.unlinked")).withStyle(at != null ? ChatFormatting.DARK_GREEN : ChatFormatting.RED));
		tooltip.add(Component.literal("    ").append(Component.translatable("radaraddon.crane_drive.dir." + ch.getSerializedName()))
				.withStyle(ChatFormatting.DARK_GRAY));
		if (at != null && level.getBlockEntity(at) instanceof OrdinanceTelBlockEntity tel) {
			for (Component line : CraneDriveStatus.lines(tel, ch)) {
				tooltip.add(Component.literal("    ").append(line));
			}
		}
		super.addToGoggleTooltip(tooltip, isPlayerSneaking);
		return true;
	}
}
