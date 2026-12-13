package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.bread.hardkill.BreadApsBlockEntity;
import com.yourname.radaraddon.bread.hardkill.BreadApsLauncherBlock;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** AI-only power lease. Sealed guard launchers spend their real rounds; the native ticker owns every intercept. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class GroundTankAps {
    /** A restoration instruction only. This key never authorizes free power or ammunition. */
    private static final String BEFORE_POWER = "radaraddon_ai_aps_before_power";
    private static final Map<BreadApsBlockEntity, GroundTankApsLease> LIVE = new WeakHashMap<>();
    private GroundTankAps() {}

    public static boolean supported(BlockEntity be) {
        return be instanceof BreadApsBlockEntity && !be.isRemoved()
                && be.getBlockState().getBlock() instanceof BreadApsLauncherBlock;
    }

    /** Called every tick by a live AI tank's own device controller, after its ownership scan. Does not fire. */
    public static boolean service(ServerLevel level, long shipId, BlockEntity candidate, WeaponMount mount, long now) {
        if (!supported(candidate) || level == null || !VsPhysics.isLiveLevel(level)
                || !level.getServer().isSameThread() || now != level.getGameTime() || shipId <= 0) return false;
        BreadApsBlockEntity be = (BreadApsBlockEntity) candidate;
        if (!owned(level, shipId, be, mount)) { release(be); return false; }
        var address = mount == null ? null : mount.address();
        GroundTankApsLease old = LIVE.get(be);
        if (old != null && (old.ship != shipId || old.controller.get() != level
                || !Objects.equals(old.mounted, address) || !old.position.equals(be.getBlockPos())
                || old.block != be.getBlockState().getBlock())) {
            release(be);
            old = null;
        }
        if (old == null) {
            old = new GroundTankApsLease(level, shipId, address, be.getBlockPos(), be.getBlockState().getBlock(), now);
            LIVE.put(be, old);
            // A save made during a previous lease already remembers the state to restore.
            if (!be.getPersistentData().contains(BEFORE_POWER, Tag.TAG_BYTE)) {
                be.getPersistentData().putBoolean(BEFORE_POWER, be.getBlockState().getValue(BreadApsLauncherBlock.POWERED));
                be.setChanged();
            }
        }
        old.touched = now;
        if (be.sealedMagazine()) com.yourname.radaraddon.campaign.CampaignGuardAps.reconcile(level, shipId, be);
        power(be, true);
        be.syncRounds();
        return true;
    }

    /** Commit a sealed round immediately, so virtualization later this tick cannot restore it from an older budget. */
    public static void roundSpent(BreadApsBlockEntity be) {
        GroundTankApsLease lease = LIVE.get(be);
        if (lease == null) return;
        ServerLevel controller = lease.controller.get();
        if (controller == null || !active(be, controller.getGameTime())) return;
        com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat.apsRoundSpent(controller, lease.ship, be);
        com.yourname.radaraddon.campaign.CampaignGuardAps.reconcile(controller, lease.ship, be);
    }

    /** Native ticker first: expiry restores the old switch before the caller decides whether to engage. */
    public static boolean active(BreadApsBlockEntity be, long now) {
        if (!(be.getLevel() instanceof ServerLevel device) || !VsPhysics.isLiveLevel(device)
                || !device.getServer().isSameThread()) return false;
        GroundTankApsLease lease = LIVE.get(be);
        if (lease == null) { restore(be); return false; }
        ServerLevel controller = lease.controller.get();
        WeaponMount mount = ContraptionWeapons.byBE(be);
        if (now < lease.touched || now - lease.touched >= 2 || controller == null
                || lease.block != be.getBlockState().getBlock() || !lease.position.equals(be.getBlockPos())
                || !Objects.equals(lease.mounted, mount == null ? null : mount.address())
                || !owned(controller, lease.ship, be, mount)) {
            release(be);
            return false;
        }
        return true;
    }

    /** The displayed tubes are ready after the native intercept cooldown; the inventory is never copied or refilled. */
    public static int displayedRounds(BreadApsBlockEntity be, int stored) {
        if (!(be.getLevel() instanceof ServerLevel level) || !active(be, level.getGameTime())) return stored;
        if (be.sealedMagazine()) return stored;
        BreadApsLauncherBlock block = (BreadApsLauncherBlock) be.getBlockState().getBlock();
        return be.cooldown() > 0 ? 0 : block.capacity();
    }

    public static void release(BlockEntity candidate) {
        if (!(candidate instanceof BreadApsBlockEntity be) || !(be.getLevel() instanceof ServerLevel level)
                || !level.getServer().isSameThread()) return;
        LIVE.remove(be);
        restore(be);
    }

    /** World loads can restore a previous lease even if their old switch was off and no ticker is installed. */
    public static void loaded(BreadApsBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level)
                || !level.getServer().isSameThread()) return;
        if (!LIVE.containsKey(be)) restore(be);
    }

    private static boolean owned(ServerLevel controller, long shipId, BreadApsBlockEntity be, WeaponMount proposed) {
        if (!supported(be) || !VsPhysics.isLiveLevel(controller)
                || !(be.getLevel() instanceof ServerLevel device) || !VsPhysics.isLiveLevel(device)
                || device != controller || VsPhysics.loadedShipById(controller, shipId) == null) return false;
        WeaponMount actual = ContraptionWeapons.byBE(be);
        if (actual != null) {
            return proposed != null && actual.level() == device && actual.address().equals(proposed.address())
                    && actual.blockEntity() == be && proposed.blockEntity() == be && actual.motherShipId() == shipId;
        }
        if (proposed != null || ExistingBlockEntities.get(device, be.getBlockPos()) != be) return false;
        Object ship = VsPhysics.shipAt(device, be.getBlockPos());
        return ship != null && VsPhysics.shipId(ship) == shipId;
    }

    private static void restore(BreadApsBlockEntity be) {
        if (!(be.getLevel() instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level)
                || !be.getPersistentData().contains(BEFORE_POWER, Tag.TAG_BYTE)) return;
        WeaponMount mount = ContraptionWeapons.byBE(be);
        // A detached old instance has no write authority. Its saved marker restores the actual reloaded instance.
        if (mount == null && ExistingBlockEntities.get(level, be.getBlockPos()) != be) return;
        boolean wasOn = be.getPersistentData().getBoolean(BEFORE_POWER);
        be.getPersistentData().remove(BEFORE_POWER);
        power(be, wasOn);
        if (!wasOn) be.resetHead();
        be.setChanged();
        be.syncRounds();
    }

    private static void power(BreadApsBlockEntity be, boolean on) {
        WeaponMount mount = ContraptionWeapons.byBE(be);
        if (mount != null) ContraptionWeapons.run(mount, () -> powerAt(be, mount.original(), on));
        else powerAt(be, be.getBlockPos(), on);
    }

    private static void powerAt(BreadApsBlockEntity be, BlockPos pos, boolean on) {
        if (ContraptionWeapons.blockEntity(be.getLevel(), pos) != be) return;
        BlockState state = ContraptionWeapons.state(be.getLevel(), pos);
        if (state.getBlock() instanceof BreadApsLauncherBlock && state.getValue(BreadApsLauncherBlock.POWERED) != on)
            ContraptionWeapons.setState(be.getLevel(), pos, state.setValue(BreadApsLauncherBlock.POWERED, on), 3);
    }

    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { LIVE.clear(); }
    @SubscribeEvent public static void unloaded(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel)) return;
        LIVE.entrySet().removeIf(entry -> entry.getKey().getLevel() == event.getLevel()
                || entry.getValue().controller.get() == event.getLevel());
    }
}
