package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.FighterAirPilot;
import com.yourname.radaraddon.deadlystrike.DsBomberAirframe;
import com.yourname.radaraddon.deadlystrike.DsConsoleHost;
import com.yourname.radaraddon.deadlystrike.DsAirPilotClaim;
import com.yourname.radaraddon.deadlystrike.DsConsoleOps;
import com.yourname.radaraddon.deadlystrike.DsEngagePolicy;
import com.yourname.radaraddon.deadlystrike.DsGraphProgram;
import com.yourname.radaraddon.deadlystrike.DsHooks;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * BVR 空战脑：飞行员 + 总控策略/程序图。
 */
public class BvrAirBrainBlockEntity extends BlockEntity implements DsConsoleHost {

	private final FighterAirPilot pilot = new FighterAirPilot();
	private DsEngagePolicy policy = DsEngagePolicy.fromDifficulty(2);
	private boolean customProgram;
	private DsGraphProgram program;
	private boolean bomber;
	private boolean agm;
	private boolean fox2;
	private boolean bvr;
	private boolean heli;
	private boolean heliAgm;
	private int bomberScanLeft;

	public BvrAirBrainBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.BVR_AIR_BRAIN_ENTITY.get(), pos, state);
	}

	@Override
	public DsEngagePolicy policy() {
		return policy;
	}

	@Override
	public boolean customProgram() {
		return customProgram;
	}

	@Override
	public DsGraphProgram program() {
		return program;
	}

	@Override
	public DsGraphProgram defaultProgram() {
		rememberBomber();
		rememberBvr();
		rememberFox2();
		rememberHeli();
		if (agm) {
			return DsGraphProgram.agmDefault();
		}
		if (bvr) {
			return DsGraphProgram.bvrDefault();
		}
		if (fox2) {
			return DsGraphProgram.fox2Default();
		}
		if (heliAgm) {
			return DsGraphProgram.heliAgmDefault();
		}
		if (heli) {
			return DsGraphProgram.heliGunDefault();
		}
		return com.yourname.radaraddon.deadlystrike.DsLibraryOps.worldDefault(getLevel(), true, bomber);
	}

	@Override
	public boolean airConsole() {
		return true;
	}

	@Override
	public void applyLocal(DsEngagePolicy next, boolean custom, DsGraphProgram graph) {
		policy = next == null ? DsEngagePolicy.fromDifficulty(2) : next;
		customProgram = custom && graph != null && !graph.isEmpty();
		program = customProgram ? new DsGraphProgram(graph.copyNodes()) : null;
		setChanged();
		DsConsoleOps.push(this);
	}

	@Override
	public void detach() {
		Level world = getLevel();
		long ship = DsConsoleOps.shipOf(world, getBlockPos());
		if (ship > 0L) {
			DsHooks.clear(ship);
		}
	}

	public static void tick(Level level, BlockPos pos, BlockState state, BvrAirBrainBlockEntity e) {
		if (level.isClientSide || !(level instanceof ServerLevel sl)) {
			return;
		}
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
			return;
		}
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		long myId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
		if (myId == 0L) {
			return;
		}
		if (!e.agm && (sl.getGameTime() % 20L) == 0L && e.bomberScanLeft < 40) {
			e.rememberBomber();
			if (!e.agm) {
				e.bomberScanLeft++;
			}
		}
		if (!e.bvr && !e.fox2 && !e.heli && (sl.getGameTime() % 20L) == 0L) {
			e.rememberBvr();
			e.rememberFox2();
			e.rememberHeli();
		}
		DsConsoleOps.push(e);
		if (DsAirPilotClaim.tryOnce(myId, sl.getGameTime())) {
			e.pilot.tick(sl, pos, ship, myId);
		}
		e.setChanged();
	}

	@Override
	public void setRemoved() {
		if (level instanceof ServerLevel sl) {
			pilot.onRemoved(sl, worldPosition);
			if (VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
				detach();
			}
		}
		super.setRemoved();
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		pilot.save(tag);
		tag.put("pol", policy.save());
		tag.putBoolean("custom", customProgram);
		if (bomber) {
			tag.putBoolean("dsBomber", true);
		}
		if (agm) {
			tag.putBoolean("dsAgm", true);
		}
		if (fox2) {
			tag.putBoolean("dsFox2", true);
		}
		if (bvr) {
			tag.putBoolean("dsBvr", true);
		}
		if (heli) {
			tag.putBoolean("dsHeli", true);
		}
		if (heliAgm) {
			tag.putBoolean("dsHeliAgm", true);
		}
		if (customProgram && program != null) {
			tag.put("prog", program.save());
		}
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		pilot.load(tag);
		policy = DsEngagePolicy.load(tag.getCompound("pol"));
		customProgram = tag.getBoolean("custom");
		program = customProgram ? DsGraphProgram.load(tag.getCompound("prog")) : null;
		if (program != null && program.isEmpty()) {
			customProgram = false;
			program = null;
		}
		agm = tag.getBoolean("dsAgm") || DsGraphProgram.looksLikeAgm(program);
		bvr = tag.getBoolean("dsBvr") || DsGraphProgram.looksLikeBvr(program);
		fox2 = !bvr && (tag.getBoolean("dsFox2") || DsGraphProgram.looksLikeFox2(program));
		heliAgm = tag.getBoolean("dsHeliAgm") || DsGraphProgram.looksLikeHeliAgm(program);
		heli = !bvr && !fox2 && !agm && (tag.getBoolean("dsHeli") || heliAgm
				|| DsGraphProgram.looksLikeHeliGun(program));
		bomber = tag.getBoolean("dsBomber") || agm || DsGraphProgram.looksLikeBomber(program);
		bomberScanLeft = agm ? 40 : 0;
	}

	private void rememberBvr() {
		if (bvr || fox2 || agm) {
			return;
		}
		if (com.yourname.radaraddon.deadlystrike.DsNoxesSpar.aroundBvr(getLevel(), getBlockPos())) {
			bvr = true;
			if (policy != null) {
				policy.allowAam = true;
			}
			setChanged();
		}
	}

	private void rememberFox2() {
		if (fox2 || bvr || agm) {
			return;
		}
		if (com.yourname.radaraddon.deadlystrike.DsNoxesSpar.aroundFox2(getLevel(), getBlockPos())) {
			fox2 = true;
			if (policy != null) {
				policy.allowAam = true;
			}
			setChanged();
		}
	}

	private void rememberHeli() {
		if (fox2 || bvr || agm) {
			return;
		}
		if (!heli) {
			if (!com.yourname.radaraddon.deadlystrike.DsHeliAirframe.around(getLevel(), getBlockPos())) {
				return;
			}
			heli = true;
			setChanged();
		}
		if (!heliAgm && com.yourname.radaraddon.deadlystrike.DsHeliAirframe.aroundAgm(getLevel(), getBlockPos())) {
			heliAgm = true;
			if (policy != null) {
				policy.allowAgm = true;
			}
			setChanged();
		}
	}

	private void rememberBomber() {
		if (!agm && DsBomberAirframe.aroundAgm(getLevel(), getBlockPos())) {
			agm = true;
			bomber = true;
			if (policy != null) {
				policy.allowAgm = true;
			}
			bomberScanLeft = 40;
			setChanged();
			return;
		}
		if (agm || bomber) {
			return;
		}
		if (DsBomberAirframe.around(getLevel(), getBlockPos())) {
			bomber = true;
			bomberScanLeft = 30;
			setChanged();
		}
	}
}
