package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.server.level.ServerLevel;

public final class BionicRadioTest {
    public static void report(ServerLevel l,SoldierMob sender,SoldierMob target) {
        SquadSmoke.signals(l).mark(l,sender,target.getUUID());
    }
}
