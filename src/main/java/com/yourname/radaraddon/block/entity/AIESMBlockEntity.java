package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.ScanExposureRegistry;
import com.yourname.radaraddon.ai.AiEsmInterceptorOps;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.combat.RwrScan;
import com.yourname.radaraddon.menu.AIESMMenu;
import com.yourname.radaraddon.network.AiEsmSyncPacket;
import com.yourname.radaraddon.network.ESMDataPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class AIESMBlockEntity extends BlockEntity implements MenuProvider {
    public static final int DEFAULT_INTERCEPT_CD = 80;
    public static final int DEFAULT_INTERCEPT_SALVO = 2;
    public static final int INTERCEPT_GAP = 6;
    public static final int INTERCEPT_SALVO_MAX = 8;

    private boolean powered = true;
    private int tickCounter = 0;
    private int threatDirection = -1;
    private boolean isLocked = false;
    private int threatLevel = 0;
    private int chaffCooldown = 0;
    private int chaffBurstCount = 0;
    private int chaffBurstInterval = 0;
    private int jammingCooldown = 0;
    private int jammingRemaining = 0;
    private int missileThreatDir = -1;
    private boolean missileThreatActive = false;
    private byte rwrKind;

    private int interceptCdCfg = DEFAULT_INTERCEPT_CD;
    private int interceptSalvo = DEFAULT_INTERCEPT_SALVO;
    private int interceptCdLeft = 0;
    private int interceptBurstLeft = 0;
    private int interceptGap = 0;

    private static final int JAMMING_DURATION = 600;
    private static final int JAMMING_COOLDOWN_TOTAL = 3600;
    private static final int CHAFF_CYCLE = 200;
    private static final int CHAFF_BURST_INTERVAL = 6;

    public AIESMBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AI_ESM_ENTITY.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AIESMBlockEntity entity) {
        if (level.isClientSide || !entity.powered) return;
        if (!(level instanceof ServerLevel sl)) return;

        entity.tickCounter++;

        if (entity.chaffCooldown > 0) entity.chaffCooldown--;
        if (entity.chaffBurstInterval > 0) entity.chaffBurstInterval--;
        if (entity.jammingRemaining > 0) {
            entity.jammingRemaining--;
            if (entity.jammingRemaining <= 0) {
                long myShipId = getMyShipId(level, pos);
                if (myShipId != 0) JammingRegistry.stopJamming(sl, myShipId);
            }
        }
        if (entity.jammingCooldown > 0) entity.jammingCooldown--;
        if (entity.interceptCdLeft > 0) entity.interceptCdLeft--;
        if (entity.interceptGap > 0) entity.interceptGap--;

        if (entity.chaffBurstCount > 0 && entity.chaffBurstInterval <= 0) {
            if (com.yourname.radaraddon.bread.cannon.ShipDecoyControl.fireOne(sl, pos)) {
                entity.chaffBurstCount--;
                entity.chaffBurstInterval = CHAFF_BURST_INTERVAL;
            } else if (com.yourname.radaraddon.bread.cannon.ShipDecoyControl.ammoOnShip(sl, pos) <= 0) {
                entity.chaffBurstCount = 0;
            } else {
                entity.chaffBurstInterval = 1;
            }
        }

        entity.tickIntercept(sl, pos);

        if (level.getGameTime() % 20 == 0) {
            entity.performAutoDefense(sl, pos);
            entity.setChanged();
            entity.syncToClients(sl);
        }
    }

    private void tickIntercept(ServerLevel level, BlockPos pos) {
        long myShipId = getMyShipId(level, pos);
        if (myShipId == 0) return;
        Vec3 myShipPos = VsShipCache.getBlockWorldPos(level, pos);
        if (this.interceptBurstLeft > 0) {
            if (this.interceptGap > 0) return;
            RwrScan.Contact inbound = RwrScan.nearestInbound(
                    level, myShipId, myShipPos, com.yourname.radaraddon.combat.CombatRangeConfig.ESM_MISSILE);
            if (inbound == null || inbound.entity() == null) {
                this.interceptBurstLeft = 0;
                this.interceptCdLeft = this.interceptCdCfg;
                return;
            }
            if (AiEsmInterceptorOps.fire(level, pos, inbound.entity())) {
                this.interceptBurstLeft--;
                this.interceptGap = INTERCEPT_GAP;
                this.setChanged();
            } else {
                this.interceptBurstLeft = 0;
            }
            if (this.interceptBurstLeft <= 0) {
                this.interceptCdLeft = this.interceptCdCfg;
            }
            return;
        }
        if (this.interceptCdLeft > 0) return;
        if (this.tickCounter % 4 != 0) return;
        RwrScan.Contact inbound = RwrScan.nearestInbound(
                level, myShipId, myShipPos, com.yourname.radaraddon.combat.CombatRangeConfig.ESM_MISSILE);
        if (inbound == null || inbound.entity() == null) return;
        this.interceptBurstLeft = this.interceptSalvo;
        this.interceptGap = 0;
    }

    private void performAutoDefense(ServerLevel level, BlockPos pos) {
        long myShipId = getMyShipId(level, pos);
        if (myShipId == 0) return;

        Vec3 myShipPos = VsShipCache.getBlockWorldPos(level, pos);

        int threatDir = -1;
        boolean locked = false;
        int tLevel = 0;

        for (BlockPos illuminator : RadarRegistry.getIlluminators(level, myShipId)) {
            var be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, illuminator);
            if (be instanceof SonarBlockEntity) continue;
            if (!IncomingMunitionFilter.isHostileRadarSource(level, myShipId, illuminator)) continue;
            Vec3 radarPos = VsShipCache.getBlockWorldPos(level, illuminator);
            double dx = radarPos.x - myShipPos.x;
            double dz = radarPos.z - myShipPos.z;
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > com.yourname.radaraddon.combat.CombatRangeConfig.ESM_FCR) continue;
            double angle = Math.toDegrees(Math.atan2(dz, dx));
            double maxFuzz = 6.0 + Math.min(28.0, dist / 80.0);
            long h = myShipId * 1315423911L ^ (level.getGameTime() / 40L) * 2654435761L;
            double u = ((h & 0xffff) / 65535.0) * 2.0 - 1.0;
            angle += u * maxFuzz;
            threatDir = angleTo8Sector(angle);
            locked = true;
            tLevel = 2;
            break;
        }

        if (!locked) {
            var exposure = ScanExposureRegistry.getExposure(level, myShipId);
            if (exposure != null
                    && IncomingMunitionFilter.isHostileRadarSource(level, myShipId, exposure.radarPos())) {
                Vec3 radarPos = VsShipCache.getBlockWorldPos(level, exposure.radarPos());
                double dx = radarPos.x - myShipPos.x;
                double dz = radarPos.z - myShipPos.z;
                double dist = Math.sqrt(dx * dx + dz * dz);
                if (dist <= com.yourname.radaraddon.combat.CombatRangeConfig.ESM_SEARCH_RADAR) {
                        double angle = Math.toDegrees(Math.atan2(dz, dx));
                        double maxFuzz = 10.0 + Math.min(35.0, dist / 60.0);
                        long h = myShipId * 2654435761L ^ (level.getGameTime() / 60L);
                        double u = ((h & 0xffff) / 65535.0) * 2.0 - 1.0;
                        angle += u * maxFuzz;
                        threatDir = angleTo8Sector(angle);
                        tLevel = 1;
                }
            }
        }

        this.threatDirection = threatDir;
        this.isLocked = locked;
        this.threatLevel = tLevel;

        int mDir = -1;
        boolean mActive = false;
        var inbound = com.yourname.radaraddon.combat.RwrScan.nearestInbound(
                level, myShipId, myShipPos, com.yourname.radaraddon.combat.CombatRangeConfig.ESM_MISSILE);
        if (inbound != null) {
            mDir = inbound.sector8();
            mActive = true;
        }
        this.missileThreatDir = mDir;
        this.missileThreatActive = mActive;

        var pulse = com.yourname.radaraddon.radar.SensorIlluminateIndex.highest(level, myShipId);
        this.rwrKind = com.yourname.radaraddon.radar.SensorIlluminateIndex.kindByte(pulse);
        if (pulse != null && pulse.rank() >= 2 && !locked) {
            boolean hostilePulse;
            if (pulse.sourceId == myShipId) {
                hostilePulse = false;
            } else if (pulse.sourceId == 0L) {
                hostilePulse = true;
            } else {
                hostilePulse = !com.yourname.radaraddon.IffRegistry.isFriend(level, myShipId, pulse.sourceId);
            }
            if (hostilePulse) {
                this.isLocked = true;
                this.threatLevel = Math.max(this.threatLevel, 2);
                locked = true;
            }
        }

        boolean needChaff = (locked || mActive) && this.chaffCooldown <= 0 && this.chaffBurstCount <= 0
                && com.yourname.radaraddon.bread.cannon.ShipDecoyControl.ammoOnShip(level, pos) > 0;
        if (needChaff) {
            this.chaffBurstCount = 6;
            this.chaffBurstInterval = 0;
            this.chaffCooldown = CHAFF_CYCLE;
        }

        // 干扰/欺骗改由电子战吊舱维持，AI ESM 不再自己开 jam。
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

    private void syncToClients(ServerLevel level) {
        ESMDataPacket pkt = new ESMDataPacket(
                worldPosition, threatDirection, isLocked, threatLevel,
                chaffCooldown, jammingCooldown, jammingRemaining, powered,
                false, 0, 0,
                missileThreatDir, missileThreatActive,
                0, false, rwrKind
        );
        RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition, pkt);
        RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition, interceptSyncPacket());
    }

    private AiEsmSyncPacket interceptSyncPacket() {
        return new AiEsmSyncPacket(worldPosition, interceptCdCfg, interceptSalvo, interceptCdLeft, interceptBurstLeft);
    }

    public void applyInterceptConfig(int cdTicks, int salvo) {
        this.interceptCdCfg = Mth.clamp(cdTicks, 20, 20 * 120);
        this.interceptSalvo = Mth.clamp(salvo, 1, INTERCEPT_SALVO_MAX);
        setChanged();
        if (this.level instanceof ServerLevel sl) syncToClients(sl);
    }

    public int getInterceptCdCfg() { return interceptCdCfg; }
    public int getInterceptSalvo() { return interceptSalvo; }
    public int getInterceptCdLeft() { return interceptCdLeft; }
    public int getInterceptBurstLeft() { return interceptBurstLeft; }

    public boolean isPowered() { return powered; }
    public void setPowered(boolean powered) {
        this.powered = powered;
        if (!powered) {
            this.jammingRemaining = 0;
            this.chaffBurstCount = 0;
            this.isLocked = false;
            this.threatDirection = -1;
            this.threatLevel = 0;
            this.missileThreatDir = -1;
            this.missileThreatActive = false;
            this.interceptBurstLeft = 0;
            if (this.level instanceof ServerLevel sl) {
                long myShipId = getMyShipId(this.level, this.worldPosition);
                if (myShipId != 0) JammingRegistry.stopJamming(sl, myShipId);
            }
        }
        setChanged();
    }

    @Override
    public Component getDisplayName() { return Component.literal("AI ESM"); }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new AIESMMenu(containerId, this.worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("powered", powered);
        tag.putInt("threat_dir", threatDirection);
        tag.putBoolean("locked", isLocked);
        tag.putInt("threat_level", threatLevel);
        tag.putInt("chaff_cd", chaffCooldown);
        tag.putInt("jam_cd", jammingCooldown);
        tag.putInt("jam_rem", jammingRemaining);
        tag.putInt("missile_dir", missileThreatDir);
        tag.putBoolean("missile_active", missileThreatActive);
        tag.putInt("icd", interceptCdCfg);
        tag.putInt("isal", interceptSalvo);
        tag.putInt("icdl", interceptCdLeft);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("powered")) this.powered = tag.getBoolean("powered");
        if (tag.contains("threat_dir")) this.threatDirection = tag.getInt("threat_dir");
        if (tag.contains("locked")) this.isLocked = tag.getBoolean("locked");
        if (tag.contains("threat_level")) this.threatLevel = tag.getInt("threat_level");
        if (tag.contains("chaff_cd")) this.chaffCooldown = tag.getInt("chaff_cd");
        if (tag.contains("jam_cd")) this.jammingCooldown = tag.getInt("jam_cd");
        if (tag.contains("jam_rem")) this.jammingRemaining = tag.getInt("jam_rem");
        if (tag.contains("missile_dir")) this.missileThreatDir = tag.getInt("missile_dir");
        if (tag.contains("missile_active")) this.missileThreatActive = tag.getBoolean("missile_active");
        if (tag.contains("icd")) this.interceptCdCfg = Mth.clamp(tag.getInt("icd"), 20, 20 * 120);
        if (tag.contains("isal")) this.interceptSalvo = Mth.clamp(tag.getInt("isal"), 1, INTERCEPT_SALVO_MAX);
        if (tag.contains("icdl")) this.interceptCdLeft = Math.max(0, tag.getInt("icdl"));
    }

    public void forceSync() {
        if (this.level != null && !this.level.isClientSide) {
            syncToClients((ServerLevel) this.level);
        }
    }
}