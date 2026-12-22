package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.ai.AiLockWarnServer;
import com.yourname.radaraddon.ai.AiMissileKind;
import com.yourname.radaraddon.ai.AiMissileTargeting;
import com.yourname.radaraddon.ai.BvrShotWindow;
import com.yourname.radaraddon.bread.procedures.RackLaunchSpawn;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.eo.OpticalAiLaunches;
import com.yourname.radaraddon.eo.OpticalWeaponService;
import com.yourname.radaraddon.eo.WeaponLaunchContext;
import com.yourname.radaraddon.menu.AIMissileMenu;
import com.yourname.radaraddon.munition.VlsFlight;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.network.AiMissileSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

public class AIMissileBlockEntity extends BlockEntity implements MenuProvider {
	public static final int SCAN_INTERVAL = 20;
	public static final int SALVO_GAP = 4;
	public static final int DEFAULT_LOCK = 60;
	public static final double DEFAULT_MIN_RANGE = 80.0;
	public static final double DEFAULT_MAX_RANGE = 1200.0;

		private boolean powered = true;
	private int kindId = 0;
	private float hePower = TaovHeBlast.AGM2_POWER;
	private int lockTimeTicks = DEFAULT_LOCK;
	private double minRange = DEFAULT_MIN_RANGE;
	private double maxRange = DEFAULT_MAX_RANGE;
	private int cooldownTicks = 1200;
	private int salvoSize = 1;
	private boolean vls = false;
	private boolean seaSkimming = false;

	private int tickCounter = 0;
	private int state = 0;
	private int lockTimer = 0;
	private int cooldownLeft = 0;
	private int fireIndex = 0;
	private int salvoGap = 0;
	private long targetShipId = 0L;

	public AIMissileBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.AI_MISSILE_ENTITY.get(), pos, state);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, AIMissileBlockEntity e) {
		if (level.isClientSide || !e.powered) return;
		e.tickCounter++;
		ServerLevel sl = (ServerLevel) level;
		switch (e.state) {
			case 0 -> {
				if (e.tickCounter % SCAN_INTERVAL == 0) {
					e.beginLockIfFound(sl);
				}
			}
			case 1 -> {
				e.lockTimer--;
				if (e.tickCounter % 4 == 0) {
					e.pulseLock(sl, true);
				}
				if (e.tickCounter % SCAN_INTERVAL == 0) {
					if (!e.lockStillGood(sl)) {
						e.abortLock(sl, false);
						break;
					}
					e.markAndSync(sl);
				}
				if (e.lockTimer <= 0) {
					e.state = 3;
					e.fireIndex = 0;
					e.salvoGap = 0;
					e.pulseLock(sl, true);
					e.markAndSync(sl);
				}
			}
			case 3 -> {
				if (e.tickCounter % 4 == 0) {
					e.pulseLock(sl, true);
				}
				if (e.targetShipId == 0L || e.fireIndex >= e.salvoSize) {
					e.finishSalvo(sl);
					break;
				}
				if (e.salvoGap > 0) {
					e.salvoGap--;
					break;
				}
				if (!e.lockStillGood(sl)) {
					e.finishSalvo(sl);
					break;
				}
				// Pending capture or failed world insertion cannot consume a salvo slot or start cooldown.
				if (!e.fireOne(sl)) break;
				e.fireIndex++;
				e.salvoGap = SALVO_GAP;
				if (e.fireIndex >= e.salvoSize) {
					e.finishSalvo(sl);
				} else {
					e.markAndSync(sl);
				}
			}
			case 4 -> {
				e.cooldownLeft--;
				if (e.cooldownLeft <= 0) {
					e.state = 0;
					e.targetShipId = 0L;
					e.fireIndex = 0;
					RadarRegistry.unregisterTracking(sl, e.worldPosition);
					e.markAndSync(sl);
				}
			}
			default -> e.state = 0;
		}
		e.setChanged();
	}

	private void beginLockIfFound(ServerLevel level) {
		long mine = myShipId();
		long id = AiMissileTargeting.pickNearest(level, worldPosition, mine, minRange, maxRange);
		if (id == 0L) return;
		this.targetShipId = id;
		this.isLockingStart(level);
	}

	private void isLockingStart(ServerLevel level) {
		this.state = 1;
		this.lockTimer = this.lockTimeTicks;
		pulseLock(level, true);
		markAndSync(level);
	}

	private void pulseLock(ServerLevel level, boolean active) {
		if (this.targetShipId == 0L && active) return;
		int left = active ? (this.state == 3 ? 1 : Math.max(1, this.lockTimer)) : 0;
		AiLockWarnServer.pulse(level, this.worldPosition, myShipId(), this.targetShipId,
				left, Math.max(1, this.lockTimeTicks), active);
	}

	private boolean lockStillGood(ServerLevel level) {
		return AiMissileTargeting.stillLegal(level, worldPosition, myShipId(), targetShipId, minRange, maxRange);
	}

	private void abortLock(ServerLevel level, boolean cooldown) {
		OpticalAiLaunches.consumed(level, worldPosition);
		pulseLock(level, false);
		this.state = cooldown ? 4 : 0;
		this.lockTimer = 0;
		this.targetShipId = 0L;
		this.fireIndex = 0;
		if (cooldown) this.cooldownLeft = this.cooldownTicks;
		markAndSync(level);
	}

	private void finishSalvo(ServerLevel level) {
		OpticalAiLaunches.consumed(level, worldPosition);
		pulseLock(level, false);
		this.state = 4;
		this.cooldownLeft = this.cooldownTicks;
		this.lockTimer = 0;
		this.targetShipId = 0L;
		this.fireIndex = 0;
		markAndSync(level);
	}

	private boolean fireOne(ServerLevel level) {
		AiMissileKind kind = kind();
		EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(kind.entityId());
		if (type == null) return false;

		Vec3 targetPos = targetWorldPos(level);
		Vec3 radarPos = VsShipCache.getRadarWorldPos(level, worldPosition);
		boolean useVls = this.vls;
		Vec3 spawnPos;
		Vec3 launchVel;
		RackLaunchSpawn launch = null;
		if (useVls) {
			launch = RackVsLaunch.resolveVls(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ());
			spawnPos = launch.pos();
			launchVel = launch.dir().scale(2.0);
		} else {
			Vec3 toTarget = targetPos.subtract(radarPos);
			double dist = toTarget.length();
			Vec3 dir = dist > 0.001 ? toTarget.normalize() : new Vec3(1, 0, 0);
			spawnPos = radarPos.add(dir.scale(5.0));
			launchVel = dir.scale(3.0).add(0, -0.15, 0);
		}
		WeaponLaunchContext optical = null;
		if (kind == AiMissileKind.AGM2) {
			Vec3 axis = useVls ? launch.dir() : opticalAxis(level);
			optical = OpticalAiLaunches.request(level, worldPosition, spawnPos, axis, targetShipId);
			if (optical == null) return false;
		}
		Entity missile = type.create(level);
		if (missile == null) return false;

		missile.setPos(spawnPos);
		missile.setDeltaMovement(launchVel);
		if (optical != null) BvrShotWindow.lookAlong(missile, launchVel);

		CompoundTag nbt = missile.getPersistentData();
		nbt.putBoolean("ai_controlled", true);
		nbt.putLong("ai_target_ship", this.targetShipId);
		nbt.putLong("target_ship", this.targetShipId);
		nbt.putInt("ai_missile_mode", kind.id());
		nbt.putString("radaraddon_guidance", kind.guidanceTag());
		kind.stampSeeker(missile);
		nbt.putFloat(TaovHeBlast.NBT_AI_HE, this.hePower);
		nbt.putDouble("target_x", targetPos.x);
		nbt.putDouble("target_y", targetPos.y);
		nbt.putDouble("target_z", targetPos.z);
		nbt.putDouble("x_target", targetPos.x);
		nbt.putDouble("y_target", targetPos.y);
		nbt.putDouble("z_target", targetPos.z);
		nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true);
		if (!useVls) {
			nbt.putBoolean("\u9501\u5B9A\u6A21\u5F0F", false);
		}
		if (seaSkimming) {
			com.yourname.radaraddon.guidance.AgmSeaSkim.stamp(missile, level);
		}

		RackVsLaunch.stampShipVelocityBeforeSpawn(missile, level, this.worldPosition);
		if (optical != null && !OpticalWeaponService.bindObservedAgm(missile, optical)) return false;
		long traceStart = com.yourname.radaraddon.debug.CombatPerfProbe.start();
		if (!level.addFreshEntity(missile)) return false;
		com.yourname.radaraddon.debug.CombatPerfProbe.admitted(false, traceStart, true);
		if (optical != null) OpticalAiLaunches.consumed(level, worldPosition);
		if (useVls) {
			VlsFlight.leaveTube(missile, launch);
		}
		return true;
	}

	private Vec3 opticalAxis(ServerLevel level) {
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
		Vec3 nose = ship == null ? null : VS2ReflectionHelper.getShipNose(ship);
		if (nose == null && ship != null) nose = VS2ReflectionHelper.getShipForward(ship);
		// This controller has no rotating turret or facing property. Use its fixed physical frame.
		return nose != null ? nose : RackVsLaunch.seekerBoresight(level,
				worldPosition.getX(), worldPosition.getY(), worldPosition.getZ());
	}

	private Vec3 targetWorldPos(ServerLevel level) {
		var opt = VsShipCache.get(level, this.targetShipId);
		if (opt.isPresent()) return opt.get().pos();
		return VsShipCache.getRadarWorldPos(level, worldPosition).add(0, 0, 80);
	}

	public void forceTestFire(ServerLevel level) {
		OpticalAiLaunches.consumed(level, worldPosition);
		this.cooldownLeft = 0;
		this.state = 0;
		this.lockTimer = 0;
		if (this.targetShipId != 0L) pulseLock(level, false);
		this.targetShipId = 0L;
		RadarRegistry.unregisterTracking(level, worldPosition);
		beginLockIfFound(level);
		if (this.targetShipId != 0L) {
			if (fireOne(level)) finishSalvo(level);
		} else {
			markAndSync(level);
		}
	}

	public void applyConfig(int kindId, float hePower, int lockTicks, double minRange, double maxRange,
							int cooldownTicks, int salvo, boolean vls, boolean seaSkimming) {
		this.kindId = AiMissileKind.byId(kindId).id();
		this.hePower = AiMissileKind.clampHe(hePower);
		this.lockTimeTicks = Mth.clamp(lockTicks, 5, 20 * 60);
		this.minRange = Mth.clamp(minRange, 10.0, 4000.0);
		this.maxRange = Mth.clamp(maxRange, this.minRange + 10.0, 8000.0);
		this.cooldownTicks = Mth.clamp(cooldownTicks, 20, 20 * 600);
		this.salvoSize = Mth.clamp(salvo, 1, 8);
		this.vls = vls;
		this.seaSkimming = seaSkimming;
		if (this.level instanceof ServerLevel sl && (this.state == 1 || this.state == 3)) {
			abortLock(sl, false);
		}
		setChanged();
		if (this.level instanceof ServerLevel sl) markAndSync(sl);
	}

	public void setMissileMode(int mode) {
		AiMissileKind k = AiMissileKind.byId(mode);
		applyConfig(k.id(), k.defaultHe(), lockTimeTicks, minRange, maxRange, k.defaultCooldownTicks(), salvoSize, k.defaultVls(), seaSkimming);
	}

	public void setDumbMode(boolean ignored) {
		// 重制后一律自主，旧服从包忽略。
	}

	public boolean isDumbMode() {
		return false;
	}

	public boolean isPowered() {
		return powered;
	}

	public long getTargetShipId() {
		return (state == 1 || state == 3) ? targetShipId : 0L;
	}

	public boolean locksShip(long shipId) {
		return powered && shipId != 0L && getTargetShipId() == shipId;
	}

	public AiMissileKind kind() {
		return AiMissileKind.byId(kindId);
	}

	public int getKindId() { return kindId; }
	public float getHePower() { return hePower; }
	public int getLockTimeTicks() { return lockTimeTicks; }
	public double getMinRange() { return minRange; }
	public double getMaxRange() { return maxRange; }
	public int getCooldownTicks() { return cooldownTicks; }
	public int getSalvoSize() { return salvoSize; }
	public boolean isVls() { return vls; }
	public boolean isSeaSkimming() { return seaSkimming; }
	public int getState() { return state; }
	public int getCooldownLeft() { return cooldownLeft; }
	public int getLockTimer() { return lockTimer; }

	public void forceSync() {
		if (this.level instanceof ServerLevel sl) markAndSync(sl);
	}

	public void syncToPlayer(ServerPlayer player) {
		RadarAddonNetwork.INSTANCE.send(PacketDistributor.PLAYER.with(() -> player), syncPacket());
	}

	private void markAndSync(ServerLevel level) {
		setChanged();
		RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition, syncPacket());
	}

	private AiMissileSyncPacket syncPacket() {
		return new AiMissileSyncPacket(worldPosition, kindId, hePower, lockTimeTicks, minRange, maxRange,
				cooldownTicks, salvoSize, vls, seaSkimming, statusCode(), cooldownLeft, lockTimer, getTargetShipId());
	}

	private int statusCode() {
		return switch (state) {
			case 1 -> 2;
			case 3 -> 3;
			case 4 -> 4;
			default -> 0;
		};
	}

	private long myShipId() {
		if (level == null || !VS2ReflectionHelper.isVS2Present()) return 0L;
		Object ship = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
		return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
	}

	@Override
	public Component getDisplayName() {
		return Component.literal("AI导弹发射器");
	}

	@Override
	public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
		return new AIMissileMenu(containerId, this.worldPosition);
	}

	@Override
	protected void saveAdditional(CompoundTag tag) {
		super.saveAdditional(tag);
		tag.putBoolean("powered", powered);
		tag.putInt("missile_mode", kindId);
		tag.putFloat("he_power", hePower);
		tag.putInt("lock_time", lockTimeTicks);
		tag.putDouble("min_range", minRange);
		tag.putDouble("max_range", maxRange);
		tag.putInt("cd_cfg", cooldownTicks);
		tag.putInt("salvo", salvoSize);
		tag.putBoolean("vls", vls);
		tag.putBoolean("skim", seaSkimming);
		tag.putInt("state", state);
		tag.putInt("cooldown", cooldownLeft);
		tag.putInt("lock_timer", lockTimer);
		tag.putLong("target_ship", targetShipId);
		tag.putInt("fire_index", fireIndex);
	}

	@Override
	public void load(CompoundTag tag) {
		super.load(tag);
		if (tag.contains("powered")) this.powered = tag.getBoolean("powered");
		if (tag.contains("missile_mode")) this.kindId = tag.getInt("missile_mode");
		AiMissileKind k = AiMissileKind.byId(this.kindId);
		if (tag.contains("he_power")) {
			this.hePower = AiMissileKind.clampHe(tag.getFloat("he_power"));
		} else {
			this.hePower = k.defaultHe();
		}
		if (tag.contains("lock_time")) {
			this.lockTimeTicks = Math.max(5, tag.getInt("lock_time"));
		} else if (tag.contains("lock_timer") && tag.getInt("lock_timer") > 0 && !tag.contains("he_power")) {
			this.lockTimeTicks = DEFAULT_LOCK;
		} else {
			this.lockTimeTicks = DEFAULT_LOCK;
		}
		this.minRange = tag.contains("min_range") ? tag.getDouble("min_range") : DEFAULT_MIN_RANGE;
		this.maxRange = tag.contains("max_range") ? tag.getDouble("max_range") : DEFAULT_MAX_RANGE;
		if (tag.contains("cd_cfg")) {
			this.cooldownTicks = Math.max(20, tag.getInt("cd_cfg"));
		} else {
			this.cooldownTicks = k.defaultCooldownTicks();
		}
		this.salvoSize = tag.contains("salvo") ? Math.max(1, tag.getInt("salvo")) : 1;
		if (tag.contains("vls")) {
			this.vls = tag.getBoolean("vls");
		} else {
			this.vls = k.defaultVls();
		}
		this.seaSkimming = tag.getBoolean("skim");
		this.state = tag.getInt("state");
		this.cooldownLeft = tag.contains("cooldown") ? tag.getInt("cooldown") : 0;
		this.lockTimer = tag.getInt("lock_timer");
		this.targetShipId = tag.getLong("target_ship");
		this.fireIndex = tag.getInt("fire_index");
	}

	@Override
	public void setRemoved() {
		if (this.level instanceof ServerLevel sl) {
			OpticalAiLaunches.consumed(sl, this.worldPosition);
			if (this.targetShipId != 0L) pulseLock(sl, false);
			RadarRegistry.unregisterTracking(sl, this.worldPosition);
		}
		super.setRemoved();
	}
}
