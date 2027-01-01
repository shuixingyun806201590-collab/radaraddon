package com.yourname.radaraddon.bread.procedures;

import com.yourname.radaraddon.bread.cannon.ManpadsLauncherOps;
import com.yourname.radaraddon.munitions.AirDefenseTier;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;

import static org.junit.Assert.*;

public class CloseBurstProfileTest {
    @Test public void standardRoundsKeepAircraftPowerAndUseTheShorterDamageCurve() {
        var tag = new CompoundTag();
        var standard = CloseBurstProfile.of(tag);
        assertSame(CloseBurstProfile.STANDARD, standard);
        tag.putBoolean(ManpadsLauncherOps.NBT_MANPADS, false);
        assertSame(standard, CloseBurstProfile.of(tag));
        assertEquals(16, standard.power, 0);
        assertEquals(12, standard.radius, 0);
        assertEquals(45, standard.damageAt(0), 0);
        assertEquals(45, standard.damageAt(1.5), 0);
        assertEquals(28.125, standard.damageAt(6.75), 0);
        assertEquals(11.25, standard.damageAt(12), 0);
        assertEquals(0, standard.damageAt(Math.nextUp(12.0)), 0);
        assertEquals(60, standard.shakeTicks);
    }

    @Test public void portableMarkerSurvivesCopyAndOnlySoftensTheOuterZone() {
        var tag = new CompoundTag();
        tag.putBoolean(ManpadsLauncherOps.NBT_MANPADS, true);
        var burst = CloseBurstProfile.of(tag.copy());
        assertSame(CloseBurstProfile.PORTABLE, burst);
        assertEquals(2.5, burst.power, 0);
        assertEquals(2.5, AirDefenseTier.MANPADS.blockPower(burst.power,true), 0);
        assertEquals(7.5, burst.radius, 0);
        assertEquals(18, burst.shakeTicks);
        assertEquals(32, burst.damageAt(0), 0);
        assertEquals(32, burst.damageAt(1.5), 0);
        assertEquals(16, burst.damageAt(4.5), 0);
        assertEquals(0, burst.damageAt(7.5), 0);
        assertEquals(0, burst.damageAt(9), 0);
    }
}
