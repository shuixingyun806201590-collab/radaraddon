package com.yourname.radaraddon.eo;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Source identity, code and cooperation group are distinct from radar IFF. */
public record OpticalLaserSpot(UUID sourceId, int code, int group, Vec3 origin, Vec3 point,
                               OpticalTargetRef target, long tick, UUID operator) {}
