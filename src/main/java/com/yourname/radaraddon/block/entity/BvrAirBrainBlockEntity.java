package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.FighterAirPilot;
import com.yourname.radaraddon.deadlystrike.DsBrainV2Attach;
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
	private String brainV2 = "";
    private net.minecraft.nbt.Tag rawBrainV2;
    private String runtimeV2 = "";
	private String deployMarker = "";
	private boolean savedBomber;
	private boolean savedAgm;
	private boolean savedBvr;
	private boolean savedFox2;
	private boolean savedHeli;
	private boolean savedHeliAgm;
	private boolean savedTorpedo;
	private boolean savedMine;
	private boolean savedArm;
	private boolean savedJdam;
	private boolean bomber;
	private boolean agm;
	private boolean torpedo;
	private boolean mine;
	private boolean arm;
	private boolean jdam;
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

	public void applyBrainV2(String text) {
		rawBrainV2 = null;
        brainV2 = text == null ? "" : text;
		setChanged();
	}

	public String brainText() {
		return rawBrainV2 != null && !(rawBrainV2 instanceof net.minecraft.nbt.StringTag) ? "invalid-v2-nbt" : (brainV2 == null ? "" : brainV2);
	}

	public String deployMarker() {
		return deployMarker == null ? "" : deployMarker;
	}

	public void savedTokens(java.util.List<String> into) {
		if (into == null) {
			return;
		}
		if (savedBomber) into.add("flag:dsBomber");
		if (savedAgm) into.add("flag:dsAgm");
		if (savedTorpedo) into.add("flag:dsTorpedo");
		if (savedMine) into.add("flag:dsMine");
		if (savedArm) into.add("flag:dsArm");
		if (savedJdam) into.add("flag:dsJdam");
		if (savedBvr) into.add("flag:dsBvr");
		if (savedFox2) into.add("flag:dsFox2");
		if (savedHeli) into.add("flag:dsHeli");
		if (savedHeliAgm) into.add("flag:dsHeliAgm");
	}

	/** Game time of the last loadout scan from {@link #defaultProgram()}. */
	private long rememberedAt = -20L;
	private long scanHull;
	private long bomberAt = Long.MIN_VALUE, fighterAt = Long.MIN_VALUE;

	private void scanBomber(long now) {
		if (bomberAt == now && level != null) return;
		rememberBomber();
		bomberAt = now;
	}

	private void scanFighter(long now) {
		if (fighterAt == now && level != null) return;
		rememberBvr();
		rememberFox2();
		rememberHeli();
		fighterAt = now;
	}

	@Override
	public DsGraphProgram defaultProgram() {
		if (!brainText().isBlank()) {
			return program == null ? DsGraphProgram.starter() : program;
		}
		// The console asks for this every tick (DsConsoleOps.push); the loadout scans walk the nearby block entities, so they run
		// at most once a second (spark rQynPgudQC: rememberBomber alone was 0.9 % of the server tick).
		long now = level == null ? 0L : level.getGameTime();
		if (level == null || com.yourname.radaraddon.ai.AirScanPeriod.due(now, rememberedAt, scanHull, 20)) {
			rememberedAt = now;
			scanBomber(now);
			scanFighter(now);
		}
		if (mine) {
			return DsGraphProgram.mineDefault();
		}
		if (arm) {
			return DsGraphProgram.armDefault();
		}
		if (jdam) {
			return DsGraphProgram.pgmDefault();
		}
		if (torpedo) {
			return DsGraphProgram.torpedoDefault();
		}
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
        if (!brainText().isBlank()) return;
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
		if (ship > 0L && DsBrainV2Attach.release(getLevel(), getBlockPos(), ship)) {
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
		if (myId == 0L || com.yourname.radaraddon.campaign.CampaignFlightRuntime.ownsBrain(sl,myId,e)) return;
		drive(sl,pos,e,ship,myId);
	}

	/** The campaign dispatches the same saved pilot even when a shipyard block
	 * isn't ticking. Its console and program keep their existing lifecycle. */
	public static void drive(ServerLevel sl, BlockPos pos, BvrAirBrainBlockEntity e, Object ship, long myId) {
		if (!com.yourname.radaraddon.deadlystrike.DsRtbExchange.hostReady(sl, pos, e.deployMarker())) return;
        DsBrainV2Attach.ensure(sl, pos, e.brainText(), e.runtimeV2);
		if (e.jdam && e.customProgram && !DsGraphProgram.looksLikePgm(e.program)) {
			e.customProgram = false;
			e.program = null;
			e.setChanged();
		}
		if (e.scanHull != myId) {
			e.scanHull = myId;
			e.rememberedAt = -20L;
			e.bomberAt = e.fighterAt = Long.MIN_VALUE;
		}
		long now = sl.getGameTime();
		if (e.brainText().isBlank() && now % 20L == Math.floorMod(myId ^ (myId >>> 32), 20)) {
			if (!e.agm && !e.mine && !e.arm && !e.jdam && e.bomberScanLeft < 40) {
				e.scanBomber(now);
				if (!e.agm && !e.mine && !e.arm && !e.jdam) {
					e.bomberScanLeft++;
				}
			}
			if (!e.bvr && !e.fox2 && !e.heli) {
				e.scanFighter(now);
			}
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
        if (!deployMarker().isBlank()) tag.putString("dsDeploy", deployMarker());
		pilot.save(tag);
		tag.put("pol", policy.save());
		tag.putBoolean("custom", customProgram);
		if (bomber) {
			tag.putBoolean("dsBomber", true);
		}
		if (agm) {
			tag.putBoolean("dsAgm", true);
		}
		if (torpedo) {
			tag.putBoolean("dsTorpedo", true);
		}
		if (mine) {
			tag.putBoolean("dsMine", true);
		}
		if (arm) {
			tag.putBoolean("dsArm", true);
		}
		if (jdam) {
			tag.putBoolean("dsJdam", true);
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
		if (rawBrainV2 != null) tag.put("dsBrainV2", rawBrainV2.copy());
        else if (brainV2 != null && !brainV2.isBlank()) tag.putString("dsBrainV2", brainV2);
        if (!brainText().isBlank()) {
            runtimeV2 = DsBrainV2Attach.state(level, worldPosition, runtimeV2);
            tag.putString("dsBrainV2Runtime", runtimeV2);
        }
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		rememberedAt = -20L;
		bomberAt = fighterAt = Long.MIN_VALUE;
		pilot.load(tag);
		policy = DsEngagePolicy.load(tag.getCompound("pol"));
		customProgram = tag.getBoolean("custom");
		program = customProgram ? DsGraphProgram.load(tag.getCompound("prog")) : null;
		rawBrainV2 = tag.contains("dsBrainV2") ? tag.get("dsBrainV2").copy() : null;
        brainV2 = tag.getString("dsBrainV2");
        runtimeV2 = tag.getString("dsBrainV2Runtime");
		deployMarker = tag.getString("dsDeploy");
		savedBomber = tag.getBoolean("dsBomber");
		savedAgm = tag.getBoolean("dsAgm");
		savedTorpedo = tag.getBoolean("dsTorpedo");
		savedMine = tag.getBoolean("dsMine");
		savedArm = tag.getBoolean("dsArm");
		savedJdam = tag.getBoolean("dsJdam");
		savedBvr = tag.getBoolean("dsBvr");
		savedFox2 = tag.getBoolean("dsFox2");
		savedHeli = tag.getBoolean("dsHeli");
		savedHeliAgm = tag.getBoolean("dsHeliAgm");
		if (program != null && program.isEmpty() && (brainV2 == null || brainV2.isBlank())) {
			customProgram = false;
			program = null;
		}
		if (!brainText().isBlank()) {
			agm = tag.getBoolean("dsAgm");
			torpedo = tag.getBoolean("dsTorpedo");
			mine = tag.getBoolean("dsMine");
			arm = tag.getBoolean("dsArm");
			jdam = tag.getBoolean("dsJdam");
			bvr = tag.getBoolean("dsBvr");
			fox2 = tag.getBoolean("dsFox2");
			heliAgm = tag.getBoolean("dsHeliAgm");
			heli = tag.getBoolean("dsHeli");
			bomber = tag.getBoolean("dsBomber");
			bomberScanLeft = agm || torpedo || mine || arm || jdam ? 40 : 0;
			return;
		}
		if (program != null && program.isEmpty()) {
			customProgram = false;
			program = null;
		}
		mine = tag.getBoolean("dsMine") || DsGraphProgram.looksLikeMine(program);
		arm = tag.getBoolean("dsArm") || DsGraphProgram.looksLikeArm(program);
		jdam = tag.getBoolean("dsJdam") || DsGraphProgram.looksLikePgm(program);
		agm = !arm && (tag.getBoolean("dsAgm") || DsGraphProgram.looksLikeAgm(program));
		torpedo = !mine && !arm && !jdam && (tag.getBoolean("dsTorpedo") || DsGraphProgram.looksLikeTorpedo(program));
		bvr = tag.getBoolean("dsBvr") || DsGraphProgram.looksLikeBvr(program);
		fox2 = !bvr && (tag.getBoolean("dsFox2") || DsGraphProgram.looksLikeFox2(program));
		heliAgm = tag.getBoolean("dsHeliAgm") || DsGraphProgram.looksLikeHeliAgm(program);
		heli = !bvr && !fox2 && !agm && !torpedo && !mine && !arm && !jdam && (tag.getBoolean("dsHeli") || heliAgm
				|| DsGraphProgram.looksLikeHeliGun(program));
		bomber = tag.getBoolean("dsBomber") || agm || torpedo || mine || arm || jdam
				|| DsGraphProgram.looksLikeBomber(program);
		bomberScanLeft = agm || torpedo || mine || arm || jdam ? 40 : 0;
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
		if (!mine && DsBomberAirframe.aroundMine(getLevel(), getBlockPos())) {
			mine = true;
			bomber = true;
			agm = false;
			arm = false;
			torpedo = false;
			bomberScanLeft = 40;
			setChanged();
			return;
		}
		if (!arm && DsBomberAirframe.aroundArm(getLevel(), getBlockPos())) {
			arm = true;
			bomber = true;
			agm = false;
			if (policy != null) {
				policy.allowAgm = true;
			}
			bomberScanLeft = 40;
			setChanged();
			return;
		}
		if (!torpedo && DsBomberAirframe.aroundTorpedo(getLevel(), getBlockPos())) {
			torpedo = true;
			bomber = true;
			agm = false;
			bomberScanLeft = 40;
			setChanged();
			return;
		}
		if (!agm && !torpedo && !mine && !arm && DsBomberAirframe.aroundAgm(getLevel(), getBlockPos())) {
			agm = true;
			bomber = true;
			if (policy != null) {
				policy.allowAgm = true;
			}
			bomberScanLeft = 40;
			setChanged();
			return;
		}
		if (!jdam && !mine && !arm && !torpedo && !agm && DsBomberAirframe.aroundJdam(getLevel(), getBlockPos())) {
			jdam = true;
			bomber = true;
			bomberScanLeft = 40;
			setChanged();
			return;
		}
		if (agm || torpedo || mine || arm || jdam || bomber) {
			return;
		}
		if (DsBomberAirframe.around(getLevel(), getBlockPos())) {
			bomber = true;
			bomberScanLeft = 30;
			setChanged();
		}
	}
}
