package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.ship.ShipAttackLog;
import com.yourname.radaraddon.campaign.CampaignPlayerShip;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.item.LaserPointerOps;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.Nullable;

/**
 * IFF-1: who launched a munition, in one place. Launcher hulls are the existing stamps (launch_ship, radaraddon_host_ship,
 * ShipAiFrom); the launcher's IFF code rides LaserPointerOps.NBT_LAUNCH_IFF ("radaraddon_launch_iff", existing key). Stamping writes
 * only that IFF key (never launch_ship, never coordinates: CBC / TAOV rounds are only read). Server thread. Top-level class.
 */
public final class LaunchIdentity {
	public static final String NBT_HOST_SHIP = "radaraddon_host_ship";

	private LaunchIdentity() {
	}

	public static long hostShip(Entity e) {
		return e == null ? 0L : e.getPersistentData().getLong(NBT_HOST_SHIP);
	}

	public static long fromShip(Entity e) {
		return e == null ? 0L : e.getPersistentData().getLong(ShipAttackLog.FROM);
	}

	public static int stampCode(Entity e) {
		return e == null ? 0 : e.getPersistentData().getInt(LaserPointerOps.NBT_LAUNCH_IFF);
	}

	/** The munition's owner when it is a real, live, non-spectator player (fake players / deployers never count). */
	@Nullable
	public static ServerPlayer ownerPlayer(Entity e) {
		if (!(e instanceof Projectile p)) return null;
		Entity owner = p.getOwner();
		if (!(owner instanceof ServerPlayer sp)) return null;
		if (FarCoordEntityGuard.isForgeFakePlayer(sp) || !sp.isAlive() || sp.isSpectator()) return null;
		return sp;
	}

	/** IFF code of the vehicle a player is aboard now (0 = on foot / no code). */
	public static int playerShipCode(ServerLevel level, @Nullable ServerPlayer p) {
		if (level == null || p == null) return 0;
		long sid = CampaignPlayerShip.of(p);
		return sid == 0L ? 0 : IffRegistry.get(level, sid);
	}

	/**
	 * Write the launcher hull's IFF code at launch. A launch hull with a code always wins (as BreadMissileVsSafety does). Otherwise an
	 * existing stamp is kept; other mods' rounds (CBC / TAOV) then take the host hull, else the hull they spawned on (ShipAiFrom).
	 * This mod's rounds get no host / spawn-hull stamp: LaserIlluminationIndex pairs a stamped round with same-code designators only,
	 * so their stamp keeps its old meaning (launch hull). Player / ground-area codes are never stamped (judged live in facts). A
	 * result of 0 writes nothing: an unset launcher stays unknown.
	 */
	public static void stampAtLaunch(ServerLevel level, Entity e) {
		if (level == null || e == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		CompoundTag t = e.getPersistentData();
		long launch = BreadMissileVsSafety.launchShipId(e);
		int launchCode = launch == 0L ? 0 : IffRegistry.get(level, launch);
		if (launchCode != 0) {
			// keep a stamp a launch path already wrote (e.g. a radio-net strike job's code): LaserIlluminationIndex pairs on it
			if (t.getInt(LaserPointerOps.NBT_LAUNCH_IFF) == 0) t.putInt(LaserPointerOps.NBT_LAUNCH_IFF, launchCode);
			return;
		}
		if (t.getInt(LaserPointerOps.NBT_LAUNCH_IFF) != 0 || BreadMissileVsSafety.isRadaraddonEntity(e)) return;
		long host = hostShip(e), from = fromShip(e);
		int code = MunitionIffRule.launchCode(0, host == 0L ? 0 : IffRegistry.get(level, host), from == 0L ? 0 : IffRegistry.get(level, from));
		if (code != 0) t.putInt(LaserPointerOps.NBT_LAUNCH_IFF, code);
	}

	/** Ground area code for a round with no launcher hull: its launch point (spawn stamp, not a late one), else its on-foot player. */
	static int areaCode(ServerLevel level, Entity e, @Nullable ServerPlayer player) {
		CompoundTag t = e.getPersistentData();
		if (t.contains(BreadMissileVsSafety.NBT_SPAWN_X) && !t.getBoolean(BreadMissileVsSafety.NBT_CTX_LATE)) {
			return StationIff.area(level, BlockPos.containing(t.getDouble(BreadMissileVsSafety.NBT_SPAWN_X),
					t.getDouble(BreadMissileVsSafety.NBT_SPAWN_Y), t.getDouble(BreadMissileVsSafety.NBT_SPAWN_Z)));
		}
		if (player != null && CampaignPlayerShip.of(player) == 0L) return StationIff.area(level, player.blockPosition());
		return 0;
	}

	/** Gather the facts MunitionIffRule judges, for one defender and one munition. */
	public static MunitionIffFacts facts(ServerLevel level, long ownShipId, int ownCode, Entity e) {
		MunitionIffFacts f = new MunitionIffFacts();
		f.ownShipId = ownShipId;
		f.ownCode = ownCode;
		f.launchShip = IncomingMunitionFilter.resolveLaunchShip(level, e);
		f.hostShip = hostShip(e);
		f.fromShip = fromShip(e);
		f.stampCode = stampCode(e);
		if (ownCode != 0) {
			f.launchCode = f.launchShip == 0L ? 0 : IffRegistry.get(level, f.launchShip);
			f.hostCode = f.hostShip == 0L ? 0 : IffRegistry.get(level, f.hostShip);
			f.fromCode = f.fromShip == 0L ? 0 : IffRegistry.get(level, f.fromShip);
		}
		ServerPlayer player = ownerPlayer(e);
		if (ownCode != 0) f.playerShipCode = playerShipCode(level, player);
		if (ownCode != 0 && f.launchShip == 0L && f.hostShip == 0L && f.fromShip == 0L && f.playerShipCode == 0) {
			f.areaCode = areaCode(level, e, player);
		}
		if (ownShipId != 0L) {
			f.launcherAlly = ally(level, ownShipId, f.launchShip) || ally(level, ownShipId, f.hostShip) || ally(level, ownShipId, f.fromShip);
			f.playerAlly = player != null && TaovAllyIff.isFriendlyPlayer(level, ownShipId, player);
		}
		return f;
	}

	private static boolean ally(ServerLevel level, long own, long other) {
		if (other == 0L || other == own) return false;
		return IffRegistry.isFriend(level, own, other) || TaovAllyIff.isSameTeamOrAlly(level, own, other);
	}
}
