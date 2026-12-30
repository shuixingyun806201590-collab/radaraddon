package com.yourname.radaraddon.eventplatform.air;

import com.yourname.radaraddon.IffShipDevices;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.radionet.RadioStationPublish;
import com.yourname.radaraddon.radionet.TacticalRadioBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Bind all loaded emitters. Unloaded devices inherit the ship code through the registry. */
final class AirIff {
    private AirIff() {}

    static void install(ServerLevel level, long shipId, int code) {
        Object hull = VsPhysics.loadedShipById(level, shipId);
        var box = VsPhysics.localBounds(hull);
        if (box == null || code == 0) return;
        ExistingBlockEntities.forEachBox(level, Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.floor(box.maxX), Mth.floor(box.maxY), Mth.floor(box.maxZ), device -> {
            if (device.isRemoved() || VsPhysics.shipId(VsPhysics.shipAt(level,device.getBlockPos())) != shipId) return;
            bind(device, level, shipId, code);
        });
    }

    private static void bind(BlockEntity device, ServerLevel level, long id, int code) {
        if (device instanceof AirborneFcrBlockEntity station) {
            station.setRadioIff(code);
            RadioStationPublish.fromFcr(level,station);
        } else if (device instanceof GroundEwBlockEntity ew) {
            ew.setIffCode(code);
        } else if (device instanceof com.yourname.radaraddon.wingman.DroneStationBlockEntity drone) {
            drone.setIffCode(code);
        } else if (device instanceof com.yourname.radaraddon.rcws.RcwsStationBlockEntity mount && mount.heavy()) {
            mount.setIff(code);
        } else if (IffShipDevices.codeOf(device) != Integer.MIN_VALUE) {
            if (device instanceof SearchRadarBlockEntity radar) radar.setIffCode(code,id);
            else if (device instanceof TrackingRadarBlockEntity radar) radar.setIffCode(code,id);
            else if (device instanceof AirborneRadarBlockEntity radar) radar.setIffCode(code,id);
            else if (device instanceof CiwsBlockEntity gun) gun.setIffCode(code,id);
            else if (device instanceof TacticalRadioBlockEntity radio) radio.setIffCode(code);
        }
    }
}
