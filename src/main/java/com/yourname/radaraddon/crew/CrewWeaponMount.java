package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** One actual controllable weapon instance. The backend is bound to this mount, never to a nearest-weapon search. */
public record CrewWeaponMount(String id, Component name, BlockPos position, CrewGunBackend backend) {
    public CrewWeaponMount { position=position.immutable(); }
    public static String id(String family,BlockPos position) { return family+"/"+position.asLong(); }
}
