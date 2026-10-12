package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.DeceptionRegistry;
import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.ScanExposureRegistry;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.block.entity.EwPodBlockEntity;
import com.yourname.radaraddon.ew.EwMode;
import com.yourname.radaraddon.ew.EwPodIndex;
import com.yourname.radaraddon.ew.EwPodSnap;
import com.yourname.radaraddon.ew.EwShipState;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.menu.ESMMenu;
import com.yourname.radaraddon.network.ESMDataPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public class ESMBlockEntity extends BlockEntity implements MenuProvider {
    private boolean powered = true;
    private int threatDirection = -1;
    private boolean isLocked = false;
    private int threatLevel = 0;
    /** 本舰热诱弹发射器余弹合计；自动模式有威胁时打发射器 */
    private int chaffCount = 0;
    private boolean chaffDispensing = false;
    private int chaffFireInterval = 0;
    private int jammingCooldown = 0;
    private int jammingRemaining = 0;

    private int deceptionCooldown = 0;
    private int deceptionRemaining = 0;
    private static final int DECEPTION_DURATION = 550;
    private static final int DECEPTION_COOLDOWN_TOTAL = 3600;

    private BlockPos threatRadarPos = null;
    private long threatRadarShipId = 0L;
    private Vec3 threatRadarWorldPos = null;

    private static final int JAMMING_DURATION = 600;
    private static final int JAMMING_COOLDOWN_TOTAL = 3600;
    public static final int CHAFF_MAX = 36;
    private static final int CHAFF_FIRE_INTERVAL = 6;

    private int missileThreatDir = -1;
    private boolean missileThreatActive = false;
    private byte rwrKind;
    private int rwrPacked;

    public ESMBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.ESM_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, ESMBlockEntity entity) {
        if (level.isClientSide) return;
        if (!(level instanceof ServerLevel sl)) return;

        if (!entity.powered) {
            if (entity.chaffDispensing) {
                entity.chaffDispensing = false;
            }
            entity.chaffFireInterval = 0;
            return;
        }

        if (level.getGameTime() % 5 == 0) {
            refreshThreat(sl, pos, entity);
        }

        boolean defending = entity.jammingRemaining > 0 || entity.deceptionRemaining > 0
                || entity.isLocked || entity.missileThreatActive || entity.chaffDispensing;
        if (SensorIdlePower.tickIdle(sl, pos, entity, defending || SensorIdlePower.isGuiOrWatch(sl, pos))) return;

        if (entity.jammingRemaining > 0) {
            entity.jammingRemaining--;
            if (entity.jammingRemaining <= 0) {
                long myShipId = getMyShipId(level, pos);
                if (myShipId != 0) JammingRegistry.stopJamming(sl, myShipId);
            }
        }
        if (entity.jammingCooldown > 0) entity.jammingCooldown--;

        if (entity.deceptionRemaining > 0) {
            entity.deceptionRemaining--;
            if (entity.deceptionRemaining <= 0) {
                long myShipId = getMyShipId(level, pos);
                if (myShipId != 0) DeceptionRegistry.unregister(sl, myShipId);
            }
        }
        if (entity.deceptionCooldown > 0) entity.deceptionCooldown--;

		if (entity.chaffDispensing) {
			entity.chaffCount = com.yourname.radaraddon.bread.cannon.ShipDecoyControl.ammoOnShip(sl, pos);
			if (entity.chaffCount <= 0) {
				entity.chaffFireInterval = 0;
			} else if (entity.missileThreatActive || entity.isLocked) {
				if (entity.chaffFireInterval > 0) {
					entity.chaffFireInterval--;
				} else if (com.yourname.radaraddon.bread.cannon.ShipDecoyControl.fireOne(sl, pos)) {
					entity.chaffFireInterval = CHAFF_FIRE_INTERVAL;
					entity.chaffCount = com.yourname.radaraddon.bread.cannon.ShipDecoyControl.ammoOnShip(sl, pos);
					entity.setChanged();
					if (level.getGameTime() % 10 == 0 || entity.chaffCount <= 0) {
						entity.syncToClients(sl);
					}
				}
			} else {
				entity.chaffFireInterval = 0;
			}
			if (level.getGameTime() % 20 == 0) {
				entity.syncToClients(sl);
			}
		} else {
			entity.chaffFireInterval = 0;
			if (level.getGameTime() % 20 == 0) {
				entity.chaffCount = com.yourname.radaraddon.bread.cannon.ShipDecoyControl.ammoOnShip(sl, pos);
				entity.syncToClients(sl);
			}
		}
    }

    /**
     * 照射/来袭刷新：不等人在 96 格内。声纳照射源仅在已加载区块才跳过，不 getBlockEntity 强迫加载。
     */
    private static void refreshThreat(ServerLevel sl, BlockPos pos, ESMBlockEntity entity) {
        long myShipId = getMyShipId(sl, pos);
        Vec3 myShipPos = VsShipCache.getBlockWorldPos(sl, pos);
        var out = new com.yourname.radaraddon.ew.EwRwrOut();
        com.yourname.radaraddon.ew.EwRwrSampler.sample(sl, myShipId, myShipPos, out);

        entity.threatDirection = out.threatDir;
        entity.isLocked = out.locked;
        entity.threatLevel = out.threatLevel;
        entity.threatRadarPos = out.radarPos;
        entity.threatRadarShipId = out.radarShipId;
        entity.threatRadarWorldPos = out.radarWorld;
        entity.rwrKind = out.rwrKind;
        entity.rwrPacked = out.packed;

        int mDir = -1;
        boolean mActive = false;
        Vec3 esmPos = VsShipCache.getRadarWorldPos(sl, pos);
        var inbound = com.yourname.radaraddon.combat.RwrScan.nearestInbound(
                sl, myShipId, esmPos, com.yourname.radaraddon.combat.CombatRangeConfig.ESM_MISSILE);
        if (inbound != null) {
            mDir = inbound.sector8();
            mActive = true;
        }
        entity.missileThreatDir = mDir;
        entity.missileThreatActive = mActive;
        entity.syncToClients(sl);
    }

    public void markRadarSource(ServerPlayer player) {
        if (!(this.level instanceof ServerLevel sl)) return;
        if (!isLocked || threatRadarPos == null) {
            player.sendSystemMessage(Component.literal("§c当前未被锁定，无法引导反辐射导弹"));
            return;
        }

        int count = 0;
        Vec3 esmWorld = VsShipCache.getRadarWorldPos(sl, this.worldPosition);
        for (TrackingRadarBlockEntity radar : TrackingRadarBlockEntity.getActiveRadars(sl)) {
            if (radar.isRemoved() || !radar.isPowered()) continue;
            BlockPos checkPos = radar.getBlockPos();
            if (!sl.isLoaded(checkPos)) continue;
            if (esmWorld.distanceToSqr(VsShipCache.getRadarWorldPos(sl, checkPos)) > 60.0 * 60.0) continue;
            long targetId;
            if (threatRadarShipId != 0) {
                targetId = threatRadarShipId;
            } else {
                targetId = VirtualTargetRegistry.createVirtualTarget(sl, threatRadarPos, threatRadarWorldPos);
            }
            radar.addToQueue(targetId, true);
            radar.bindRadarSourceEmitter(targetId, threatRadarPos);
            if (radar.isLocked() && radar.getLockedShipId() != targetId) {
                radar.unlock();
            }
            if (!radar.isLocked()) {
                radar.lock(targetId);
            }
            count++;
        }
        player.sendSystemMessage(Component.literal(
                count > 0 ? "§c雷达源已标记，发送至 " + count + " 个火控雷达并已自动锁定"
                        : "§c附近未找到可用火控雷达（搜索范围约60格）"
        ));
    }

    public void startDeception() {
        if (!(this.level instanceof ServerLevel sl)) return;
        applyPod(sl, missileThreatActive ? EwMode.GST : EwMode.EP, true);
    }

    public void stopDeceptionManual() {
        if (this.level instanceof ServerLevel sl) {
            EwShipState st = EwPodIndex.get(sl, getMyShipId(sl, this.worldPosition));
            if (st != null && (st.mode == EwMode.EP || st.mode == EwMode.GST)) {
                applyPod(sl, EwMode.OFF, false);
            }
            long myShipId = getMyShipId(this.level, this.worldPosition);
            if (myShipId != 0) DeceptionRegistry.unregister(sl, myShipId);
        }
        this.deceptionRemaining = 0;
        if (this.level instanceof ServerLevel sl) {
            syncToClients(sl);
        }
    }

    private static long getMyShipId(Level level, BlockPos pos) {
        if (!VS2ReflectionHelper.isVS2Present()) return 0;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        return ship == null ? 0 : VS2ReflectionHelper.getShipId(ship);
    }

    private static int angleTo8Sector(double angle) {
        double a = (angle + 360.0) % 360.0;
        return (int) ((a + 22.5) / 45.0) % 8;
    }

    public void startChaff() {
        if (!(this.level instanceof ServerLevel sl)) return;
        if (!this.powered) return;
        this.chaffDispensing = true;
        this.chaffFireInterval = 0;
        this.chaffCount = com.yourname.radaraddon.bread.cannon.ShipDecoyControl.ammoOnShip(sl, this.worldPosition);
        setChanged();
        syncToClients(sl);
    }

    public void stopChaff() {
        if (!this.chaffDispensing) return;
        this.chaffDispensing = false;
        this.chaffFireInterval = 0;
        setChanged();
        if (this.level instanceof ServerLevel sl) {
            syncToClients(sl);
        }
    }

    public void startJamming() {
        if (!(this.level instanceof ServerLevel sl)) return;
        applyPod(sl, EwMode.EA, true);
    }

    public void stopJammingManual() {
        if (this.level instanceof ServerLevel sl) {
            EwShipState st = EwPodIndex.get(sl, getMyShipId(sl, this.worldPosition));
            if (st != null && st.mode == EwMode.EA) {
                applyPod(sl, EwMode.OFF, false);
            }
            long myShipId = getMyShipId(this.level, this.worldPosition);
            if (myShipId != 0) {
                JammingRegistry.stopJamming(sl, myShipId);
                JammingRegistry.stopVictimJam(sl, myShipId);
            }
        }
        this.jammingRemaining = 0;
        if (this.level instanceof ServerLevel sl) {
            syncToClients(sl);
        }
    }

    private void applyPod(ServerLevel sl, EwMode mode, boolean designateThreat) {
        EwPodBlockEntity pod = findPod(sl);
        if (pod == null) return;
        if (designateThreat) {
            Vec3 des = threatRadarWorldPos;
            long sid = threatRadarShipId;
            if (des == null) {
                Vec3 own = VsShipCache.getRadarWorldPos(sl, this.worldPosition);
                int dir = missileThreatActive ? missileThreatDir : threatDirection;
                if (own != null && dir >= 0) {
                    double a = Math.toRadians(dir * 45.0 + 22.5);
                    des = own.add(Math.cos(a) * 220.0, 0, Math.sin(a) * 220.0);
                }
            }
            if (des != null) pod.setDesignate(des, sid);
        }
        pod.setMode(mode);
        setChanged();
        syncToClients(sl);
    }

    private EwPodBlockEntity findPod(ServerLevel sl) {
        long ship = getMyShipId(sl, this.worldPosition);
        EwShipState st = EwPodIndex.get(sl, ship);
        if (st != null && st.podPos != null && !st.podPos.equals(BlockPos.ZERO)) {
            BlockEntity be = ExistingBlockEntities.get(sl, st.podPos);
            if (be instanceof EwPodBlockEntity pod) return pod;
        }
        final EwPodBlockEntity[] found = {null};
        ExistingBlockEntities.forEach(sl, this.worldPosition, 48, 24, 48, be -> {
            if (found[0] == null && be instanceof EwPodBlockEntity pod) found[0] = pod;
        });
        return found[0];
    }

    public Vec3 threatWorld() {
        return threatRadarWorldPos;
    }

    public long threatShip() {
        return threatRadarShipId;
    }

    public int threatDir() {
        return threatDirection;
    }

    private void syncToClients(ServerLevel level) {
        EwPodSnap snap = EwPodIndex.snapAt(level, worldPosition);
        boolean decoyOn = deceptionRemaining > 0
                || snap.mode == EwMode.EP || snap.mode == EwMode.GST;
        ESMDataPacket pkt = new ESMDataPacket(
                worldPosition, threatDirection, isLocked, threatLevel,
                0, jammingCooldown, jammingRemaining, powered,
                decoyOn, deceptionCooldown, deceptionRemaining,
                missileThreatDir, missileThreatActive,
                chaffCount, chaffDispensing, rwrKind, snap, rwrPacked);
        RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition, pkt);
    }

    public boolean isPowered() { return powered; }
    public void setPowered(boolean powered) {
        this.powered = powered;
        if (!powered) {
            this.jammingRemaining = 0;
            this.chaffDispensing = false;
            this.chaffFireInterval = 0;
            this.isLocked = false;
            this.threatDirection = -1;
            this.threatLevel = 0;
            this.threatRadarPos = null;
            this.threatRadarShipId = 0L;
            this.threatRadarWorldPos = null;
            this.deceptionRemaining = 0;
            this.missileThreatDir = -1;
            this.missileThreatActive = false;
            if (this.level instanceof ServerLevel sl) {
                long myShipId = getMyShipId(this.level, this.worldPosition);
                if (myShipId != 0) {
                    JammingRegistry.stopJamming(sl, myShipId);
                    DeceptionRegistry.unregister(sl, myShipId);
                }
            }
        }
        setChanged();
    }

    public int getThreatDirection() { return threatDirection; }
    public boolean isLocked() { return isLocked; }
    public int getThreatLevel() { return threatLevel; }
    public int getChaffCount() { return chaffCount; }
    public boolean isChaffDispensing() { return chaffDispensing; }
    public int getJammingCooldown() { return jammingCooldown; }
    public int getJammingRemaining() { return jammingRemaining; }
    public boolean isDeceptionActive() { return deceptionRemaining > 0; }
    public int getDeceptionCooldown() { return deceptionCooldown; }
    public int getDeceptionRemaining() { return deceptionRemaining; }
    public int getMissileThreatDir() { return missileThreatDir; }
    public boolean isMissileThreatActive() { return missileThreatActive; }

    @Override
    public Component getDisplayName() { return Component.literal("ESM告警接收机"); }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new ESMMenu(containerId, this.worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("powered", powered);
        tag.putInt("threat_dir", threatDirection);
        tag.putBoolean("locked", isLocked);
        tag.putInt("threat_level", threatLevel);
        tag.putInt("chaff_count", chaffCount);
        tag.putBoolean("chaff_dispense", chaffDispensing);
        tag.putInt("jam_cd", jammingCooldown);
        tag.putInt("jam_rem", jammingRemaining);
        tag.putInt("deception_cd", deceptionCooldown);
        tag.putInt("deception_rem", deceptionRemaining);
        tag.putInt("missile_dir", missileThreatDir);
        tag.putBoolean("missile_active", missileThreatActive);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("powered")) this.powered = tag.getBoolean("powered");
        if (tag.contains("threat_dir")) this.threatDirection = tag.getInt("threat_dir");
        if (tag.contains("locked")) this.isLocked = tag.getBoolean("locked");
        if (tag.contains("threat_level")) this.threatLevel = tag.getInt("threat_level");
        if (tag.contains("chaff_count")) this.chaffCount = Math.max(0, tag.getInt("chaff_count"));
        else if (tag.contains("chaff_cd")) this.chaffCount = 0;
        if (tag.contains("chaff_dispense")) this.chaffDispensing = tag.getBoolean("chaff_dispense");
        if (tag.contains("jam_cd")) this.jammingCooldown = tag.getInt("jam_cd");
        if (tag.contains("jam_rem")) this.jammingRemaining = tag.getInt("jam_rem");
        if (tag.contains("deception_cd")) this.deceptionCooldown = tag.getInt("deception_cd");
        if (tag.contains("deception_rem")) this.deceptionRemaining = tag.getInt("deception_rem");
        if (tag.contains("missile_dir")) this.missileThreatDir = tag.getInt("missile_dir");
        if (tag.contains("missile_active")) this.missileThreatActive = tag.getBoolean("missile_active");
    }

    public void forceSync() {
        if (this.level != null && !this.level.isClientSide) {
            syncToClients((ServerLevel) this.level);
        }
    }
}