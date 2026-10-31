package com.yourname.radaraddon.ai.ground.body;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.campaign.CampaignProtection;
import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelContraption;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * GV-8: after a failed turret assembly, read what decides each of {@code OrdinanceTelBlockEntity.assemble()}'s silent returns and name the
 * path with {@link GroundTurretWhy}: the TEL at {@code telYard} (and any other TEL in the hull), its block state / facing, the bearing's
 * running flag and structure entity, Create's {@code AssemblyException} (the TEL keeps the last one; a bare Create dry run of the same TEL
 * gives its own), the anchor cell, the campaign capture guard on it, the glue round the turret and the gun's Connections. Read only: the
 * dry run is Create's own search (it captures, it does not remove blocks). Server thread. Top-level class.
 */
public final class GroundTurretProbe {
	private GroundTurretProbe() {
	}

	/** {code, one-line detail}. */
	static String[] explain(GroundTankBuild b, ServerLevel yard) {
		BlockEntity be = ExistingBlockEntities.get(yard, b.telYard);
		StringBuilder sb = new StringBuilder();
		sb.append("telYard ").append(b.telYard.toShortString());
		List<BlockPos> tels = tels(b, yard);
		sb.append(" | TEL BE in hull ").append(tels.isEmpty() ? "none" : join(tels));
		sb.append(" | cannon links broken ").append(b.cannonLinksBroken(yard)).append(" (restamped ").append(b.restamped).append(")");
		if (!(be instanceof OrdinanceTelBlockEntity tel)) {
			sb.append(" | at telYard ").append(be == null ? "no BE (" + id(yard.getBlockState(b.telYard)) + ")" : be.getClass().getSimpleName());
			String code = GroundTurretWhy.classify(false, false, false, false, false, "", false, false, false);
			return new String[] {code, sb.toString()};
		}
		BlockState st = tel.getBlockState();
		Direction facing = tel.facing();
		boolean live = VS2ReflectionHelper.isLiveMinecraftLevel(tel.getLevel());
		boolean bearing = st.getBlock() instanceof BearingBlock;
		Entity moved = tel.moved();
		boolean running = tel.isRunning();
		boolean alive = moved != null && moved.isAlive();
		BlockPos anchor = b.telYard.relative(facing);
		BlockState anchorState = yard.getBlockState(anchor);
		boolean guard = CampaignProtection.locked(yard, anchor);
		String last = text(tel.getLastAssemblyException());
		String dry = "";
		boolean dryOk = false;
		int dryBlocks = 0;
		try {
			OrdinanceTelContraption c = new OrdinanceTelContraption(facing);
			dryOk = c.assemble(yard, b.telYard);
			dryBlocks = c.getBlocks() == null ? 0 : c.getBlocks().size();
		} catch (AssemblyException e) {
			dry = text(e);
		} catch (RuntimeException e) {
			dry = "dry run threw " + e;
		}
		AABB around = new AABB(b.telYard).inflate(4.0);
		int glue = yard.getEntitiesOfClass(SuperGlueEntity.class, around).size();
		boolean glued = SuperGlueEntity.isGlued(yard, anchor, Direction.EAST, null) || SuperGlueEntity.isGlued(yard, anchor, Direction.WEST, null);
		String exception = !last.isEmpty() ? last : dry;
		String code = GroundTurretWhy.classify(true, live, bearing, running, alive, exception, anchorState.isAir(), guard, dryOk);
		sb.append(" | TEL ").append(id(st)).append(" facing ").append(facing).append(" live ").append(live).append(" bearing ").append(bearing)
				.append(" running ").append(running).append(" moved ").append(moved == null ? "none" : alive ? "alive" : "removed");
		sb.append(" | anchor ").append(anchor.toShortString()).append(' ').append(id(anchorState)).append(" loaded ").append(yard.isLoaded(anchor))
				.append(" guard ").append(guard);
		sb.append(" | glue ").append(glue).append(" anchor glued ").append(glued);
		sb.append(" | Create last ").append(last.isEmpty() ? "-" : last).append(" | dry run ").append(dryOk ? "ok" : "fail")
				.append(" blocks ").append(dryBlocks).append(dry.isEmpty() ? "" : " " + dry);
		return new String[] {code, sb.toString()};
	}

	/** GV-9: the CBC gun of an assembled mount (TAOV duck), null when none. */
	@Nullable
	public static PitchOrientedContraptionEntity mountGun(com.verr1.taov.mixinduck.ICannonAccess acc) {
		PitchOrientedContraptionEntity p = acc.taov$getContraption();
		return p != null && p.isAlive() && p.getContraption() instanceof MountedBigCannonContraption ? p : null;
	}

	public static String mountWhyPublic(@Nullable BlockEntity be, ServerLevel yard, BlockPos mount) {
		return mountWhy(be, yard, mount);
	}

	/** GV-9: one line on a mount that will not assemble: BE, assembled, gun, CBC's last assembly exception, the cell two above. */
	static String mountWhy(@Nullable BlockEntity be, ServerLevel yard, BlockPos mount) {
		StringBuilder sb = new StringBuilder("mount ").append(mount.toShortString()).append(' ').append(id(yard.getBlockState(mount)));
		if (!(be instanceof com.verr1.taov.mixinduck.ICannonAccess acc)) {
			return sb.append(" BE ").append(be == null ? "none" : be.getClass().getSimpleName()).toString();
		}
		sb.append(" assembled ").append(acc.taov$isAssembled()).append(" gun ").append(mountGun(acc) != null);
		if (be instanceof com.simibubi.create.content.contraptions.IDisplayAssemblyExceptions d) {
			String t = text(d.getLastAssemblyException());
			sb.append(" | CBC last ").append(t.isEmpty() ? "-" : t);
		}
		BlockPos two = mount.above(2);
		sb.append(" | above2 ").append(id(yard.getBlockState(two)));
		return sb.append(" | CBC dry run ").append(dryRun(yard, mount)).toString();
	}

	/**
	 * GV-9: what CBC's own {@code CannonMountBlockEntity.assemble()} would decide, without moving anything ({@code taov$assemble} swallows
	 * the AssemblyException): the gun collected from mount + 2 ({@code collectCannonBlocks} only reads), then CBC's silent axis check (the
	 * mount's horizontal facing against the gun's direction).
	 */
	static String dryRun(ServerLevel yard, BlockPos mount) {
		BlockPos at = mount.above(2);
		BlockState s = yard.getBlockState(at);
		if (!(s.getBlock() instanceof rbasamoyai.createbigcannons.cannons.CannonContraptionProviderBlock prov)) {
			return "no cannon block at mount+2 (" + id(s) + ")";
		}
		try {
			rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption c = prov.getCannonContraption();
			if (c == null || !c.assemble(yard, at)) {
				return "CBC collected no gun";
			}
			Direction gun = c.initialOrientation();
			BlockState ms = yard.getBlockState(mount);
			Direction facing = ms.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ? ms.getValue(BlockStateProperties.HORIZONTAL_FACING) : null;
			if (facing != null && gun != null && facing.getAxis() != gun.getAxis() && gun.getAxis().isHorizontal()) {
				return "gun " + gun + " across the mount facing " + facing + " (CBC refuses silently)";
			}
			return "ok, " + c.getBlocks().size() + " blocks, gun " + gun;
		} catch (AssemblyException e) {
			return text(e);
		} catch (RuntimeException e) {
			return "threw " + e;
		}
	}

	/** GV-3's condition (GroundTurretMount.resolve): a CBC gun rides the assembled TEL. */
	static boolean gunMounted(OrdinanceTelBlockEntity tel) {
		for (AbstractContraptionEntity e : OrdinanceTelNestOps.tree(tel.moved())) {
			if (e instanceof PitchOrientedContraptionEntity p && p.isAlive() && p.getContraption() instanceof MountedBigCannonContraption) return true;
		}
		return false;
	}

	/** Every TEL block entity inside the hull's shipyard box (the build's telYard should be the only one). */
	private static List<BlockPos> tels(GroundTankBuild b, ServerLevel yard) {
		List<BlockPos> out = new ArrayList<>();
		AABB box = VsPhysics.localBounds(b.ship);
		if (box == null) return out;
		for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			if (ExistingBlockEntities.get(yard, p) instanceof OrdinanceTelBlockEntity) out.add(p.immutable());
			if (out.size() >= 4) break;
		}
		return out;
	}

	static String text(@Nullable AssemblyException e) {
		if (e == null) return "";
		String s = e.component.getContents() instanceof TranslatableContents tc ? tc.getKey() + Arrays.toString(tc.getArgs()) : e.component.getString();
		return e.hasPosition() ? s + " @" + e.getPosition().toShortString() : s;
	}

	private static String id(BlockState s) {
		return String.valueOf(BuiltInRegistries.BLOCK.getKey(s.getBlock()));
	}

	private static String join(List<BlockPos> ps) {
		StringBuilder sb = new StringBuilder();
		for (BlockPos p : ps) sb.append(sb.length() == 0 ? "" : ",").append(p.toShortString());
		return sb.toString();
	}
}
