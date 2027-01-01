package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.crew.CrewShipScan;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.registries.ForgeRegistries;

/** Existing loaded block entities and the public structure registry; never a cubic block or world-entity scan. */
public final class GroundSecondaryMounts {
    private GroundSecondaryMounts() {}

    public static boolean supported(BlockEntity be) {
        if (be == null || be.isRemoved()) return false;
        if (be instanceof com.yourname.radaraddon.bread.block.entity.SmokeLauncherBlockEntity
                || GroundTankAps.supported(be) || GroundUr77Guns.supported(be)) return true;
        var id = ForgeRegistries.BLOCKS.getKey(be.getBlockState().getBlock());
        if (id == null || !"radaraddon".equals(id.getNamespace())) return false;
        return be instanceof BreadHmgGun
                && ("heavymachinegunstandlow".equals(id.getPath()) || "heavymachinegun".equals(id.getPath()))
                || "weapon_station_type_1_green".equals(id.getPath()) && be instanceof RcwsStationBlockEntity station && !station.heavy();
    }

    public static List<GroundSecondaryRef> scan(ServerLevel level, long shipId) {
        List<GroundSecondaryRef> out = new ArrayList<>();
        Object ship = VsPhysics.loadedShipById(level, shipId);
        if (ship == null) return out;
        Set<BlockEntity> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yard == null) yard = level;
        CrewShipScan.forEach(yard, ship, be -> {
            if (supported(be) && seen.add(be)) out.add(new GroundSecondaryRef(be, null));
        });
        for (var mount : ContraptionWeapons.all(level)) {
            if (mount.motherShipId() != shipId) continue;
            BlockEntity be = mount.blockEntity();
            if (supported(be) && seen.add(be)) out.add(new GroundSecondaryRef(be, mount.address()));
        }
        return out;
    }

    /** Revalidate both ownership and the exact instance immediately before using a cached reference. */
    public static BlockEntity resolve(ServerLevel level, long shipId, GroundSecondaryRef ref) {
        if (ref.address != null) {
            var mount = ContraptionWeapons.resolve(level, ref.address);
            if (mount == null || mount.motherShipId() != shipId) return null;
            BlockEntity be = mount.blockEntity();
            return be == ref.block.get() && supported(be) ? be : null;
        }
        BlockEntity be = ref.block.get();
        if (!supported(be) || !(be.getLevel() instanceof ServerLevel yard)
                || ExistingBlockEntities.get(yard, be.getBlockPos()) != be) return null;
        Object ship = VsPhysics.shipAt(yard, be.getBlockPos());
        // Live custom turret cells can sit outside VS's current block bounds; CrewShipScan establishes their owner.
        if (ship != null) return VsPhysics.shipId(ship) == shipId ? be : null;
        Object hull = VsPhysics.loadedShipById(level, shipId);
        if (hull == null) return null;
        final boolean[] found = {false};
        CrewShipScan.forEach(yard, hull, candidate -> { if (candidate == be) found[0] = true; });
        return found[0] ? be : null;
    }
}
