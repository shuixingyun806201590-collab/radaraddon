package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.cannon.CannonRadarAssembly;
import com.yourname.radaraddon.cannon.CannonRadarPage;
import com.yourname.radaraddon.cannon.CannonRadarSnapshot;
import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/** Client thread only. Keep up to 64 hulls and 64 radar keys. No client-side shipyard scans. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonRadarClient {
    private static final int LIMIT = 64, LIFETIME = 120;
    private static final CannonRadarAssembly PAGES = new CannonRadarAssembly();
    private static final Long2LongLinkedOpenHashMap RADARS = new Long2LongLinkedOpenHashMap();
    private static final Long2ObjectLinkedOpenHashMap<CannonRadarPicture> SHIPS = new Long2ObjectLinkedOpenHashMap<>();

    private CannonRadarClient() {}

    public static void apply(CannonRadarPage page) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var data = PAGES.accept(page);
        if (data == null) return;
        if (data.radarPos() != null) {
            long key = data.radarPos().asLong();
            if (data.shipId() <= 0) RADARS.remove(key);
            else RADARS.putAndMoveToLast(key, data.shipId());
            if (RADARS.size() > LIMIT) RADARS.removeFirstLong();
        }
        if (data.shipId() <= 0) return;
        // Replace even on an empty list so taking off the last gun clears the reticle immediately.
        SHIPS.putAndMoveToLast(data.shipId(), new CannonRadarPicture(level.getGameTime(), data, firstTurret(data)));
        if (SHIPS.size() > LIMIT) SHIPS.removeFirst();
    }

    @Nullable private static BlockPos firstTurret(CannonRadarSnapshot data) {
        for (var gun : data.cannons())
            if (gun.profile() == com.yourname.radaraddon.cannon.AircraftCannonProfile.BELLY_30) return gun.pos();
        return null;
    }

    @Nullable public static BlockPos turret(long shipId) {
        return forShip(shipId) == null ? null : SHIPS.get(shipId).turret();
    }

    @Nullable public static CannonRadarSnapshot get(BlockPos radarPos) {
        return radarPos == null ? null : forShip(RADARS.get(radarPos.asLong()));
    }

    @Nullable public static CannonRadarSnapshot forShip(long shipId) {
        var picture = SHIPS.get(shipId);
        if (picture == null) return null;
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        long age = level.getGameTime() - picture.tick();
        if (age >= 0 && age <= LIFETIME) return picture.data();
        SHIPS.remove(shipId);
        return null;
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            PAGES.clear();
            SHIPS.clear();
            RADARS.clear();
        }
    }
}

record CannonRadarPicture(long tick, CannonRadarSnapshot data, BlockPos turret) {}
