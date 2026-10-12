package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.menu.CounterBatteryRadarMenu;
import com.yourname.radaraddon.navalfc.CounterBatteryOps;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import com.yourname.radaraddon.network.CbrSyncPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.network.CbrSyncTrack;
import com.yourname.radaraddon.network.CbrSyncBattery;

public class CounterBatteryRadarBlockEntity extends BlockEntity implements MenuProvider {

    private boolean powered = true;

    public CounterBatteryRadarBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.COUNTER_BATTERY_RADAR_BE.get(), pos, state);
    }

    public boolean isPowered() {
        return powered;
    }

    public void setPowered(boolean on) {
        this.powered = on;
        setChanged();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CounterBatteryRadarBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || level.isClientSide) return;
        long sid = NavalFcSlewBridge.shipIdAt(sl, pos);
        if (!be.powered) {
            if (sl.getGameTime() % 20 == 0) be.sync(sl, sid, false);
            return;
        }
        if (sid == 0L) return;
        if ((sl.getGameTime() % 10L) != 0L) return;
        CounterBatteryOps.tick(sl, sid, pos);
        be.sync(sl, sid, CounterBatteryOps.shipHasDish(sl, sid));
    }

    private void sync(ServerLevel sl, long sid, boolean antOk) {
        Vec3 own = sid == 0L ? Vec3.ZERO
                : VsShipCache.get(sl, sid).map(VsShipCache.CachedShip::pos).orElse(Vec3.ZERO);
        List<CbrSyncTrack> tracks = new ArrayList<>();
        if (powered && sid != 0L) {
            for (var t : CounterBatteryOps.tracks(sid)) {
                tracks.add(new CbrSyncTrack(t.id(),
                        (float) t.pos().x, (float) t.pos().y, (float) t.pos().z,
                        (float) t.origin().x, (float) t.origin().y, (float) t.origin().z,
                        t.shipId()));
            }
        }
        List<CbrSyncBattery> batteries = new ArrayList<>();
        if (powered && sid != 0L) {
            for (var b : CounterBatteryOps.batteries(sid)) {
                batteries.add(new CbrSyncBattery(b.shipId(),
                        (float) b.pos().x, (float) b.pos().y, (float) b.pos().z,
                        b.rpm(), b.conf(), b.inflight()));
            }
        }
        String footer = !powered ? "OFF"
                : (sid == 0L ? "NOT ON SHIP"
                : (!antOk ? "NO ANT  需同船雷达天线"
                : ("TRACK " + tracks.size() + "  BTY " + batteries.size())));
        CbrSyncPacket pkt = new CbrSyncPacket(worldPosition, powered, antOk, footer, own, tracks, batteries);
        RadarAddonNetwork.sendToNearbyPlayers(sl, worldPosition, pkt);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.radaraddon.counter_battery_radar");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer) {
            long sid = NavalFcSlewBridge.shipIdAt(sl, worldPosition);
            sync(sl, sid, sid != 0L && CounterBatteryOps.shipHasDish(sl, sid));
        }
        return new CounterBatteryRadarMenu(id, inv, worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("on", powered);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("on")) powered = tag.getBoolean("on");
    }
}
