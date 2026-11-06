package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.siege.SiegeInfantrySource;
import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeTally;
import net.minecraft.server.level.ServerLevel;

/**
 * PL-016 S8: the soldiers' side of the siege seam (siege.SiegeInfantrySource; set as CampaignCitySiege.infantry at common setup
 * by SoldierContent). The siege passes its ServerLevel as Object; anything else is ignored (no soldiers, nothing counted).
 * Delegates to SiegeInfantry. Top-level (tick path); server thread.
 */
public final class SoldierSource implements SiegeInfantrySource {
    @Override
    public boolean available(Object level, int town) {
        return level instanceof ServerLevel l && SiegeInfantry.available(l, town);
    }

    @Override
    public int alive(Object level, int town) {
        return level instanceof ServerLevel ? SiegeInfantry.alive(town) : 0;
    }

    @Override
    public void count(Object level, int town, SiegeSectors sectors, SiegeTally tally) {
        if (level instanceof ServerLevel l && tally != null) SiegeInfantry.count(l, town, sectors, tally);
    }

    @Override
    public int contact(Object level, int town, double range) {
        return level instanceof ServerLevel l ? SiegeInfantry.contact(l, town, range) : 0;
    }

    @Override
    public void end(Object level, int town) {
        SiegeInfantry.clear(town);
    }
}
