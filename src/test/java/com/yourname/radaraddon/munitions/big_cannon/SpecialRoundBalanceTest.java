package com.yourname.radaraddon.munitions.big_cannon;

import com.google.gson.JsonParser;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpecialRoundBalanceTest {
    @Test public void propertiesStayWithinTheCommonBlastTier() throws IOException {
        check("cannon_missile", 9, 16, true);
        check("guided_shell", 10, 18, true);
        check("rap_shell", 8, 20, true);
        check("cluster_munition", 6, 12, false);
        check("emp_shell", 1, 5, false);
    }

    private static void check(String id, int power, int damage, boolean armored) throws IOException {
        Path dir = Path.of("src/main/resources/data/radaraddon/munition_properties/projectiles");
        var prop = JsonParser.parseString(Files.readString(dir.resolve(id + ".json"))).getAsJsonObject();
        double actual = prop.get("explosive_power").getAsDouble();
        assertTrue(id, actual <= TaovHeBlast.AGM1_POWER);
        assertEquals(id, power, actual, 0);
        assertEquals(id, damage, prop.get("entity_damage").getAsDouble(), 0);
        if (armored) assertFalse(id, prop.get("ignores_entity_armor").getAsBoolean());
    }

    @Test public void poweredFlightIsBounded() {
        assertTrue(CannonMissileProjectile.MAX_SPEED <= 4);
        assertEquals(3.6, CannonMissileProjectile.MAX_SPEED, 0);
        assertEquals(.045, CannonMissileProjectile.THRUST_PER_TICK, 0);
        assertEquals(1.5, CannonMissileProjectile.MAX_TURN_RATE_PER_TICK, 0);
        assertEquals(100, CannonMissileProjectile.POWERED_FLIGHT_TICKS);
        assertEquals(200, CannonMissileProjectile.MAX_LIFETIME_TICKS);
        assertTrue(RAPProjectile.MAX_ROCKET_SPEED <= 8);
        assertEquals(6.5, RAPProjectile.MAX_ROCKET_SPEED, 0);
        assertEquals(.08, RAPProjectile.THRUST_PER_TICK, 0);
        assertEquals(45, RAPProjectile.ROCKET_BURN_TICKS);
    }

    @Test public void clusterUsesOnlySmallChildrenAndNoFreeTargetSearch() throws IOException {
        assertEquals(8, ClusterMunitionProjectile.SUB_COUNT);
        assertEquals(24, ClusterMunitionProjectile.SPREAD_DEG, 0);
        assertEquals(1.5, ClusterSubProjectile.POWER, 0);
        assertTrue(ClusterMunitionProjectile.SUB_COUNT * ClusterSubProjectile.POWER <= TaovHeBlast.AGM1_POWER);
        String code = bytecode("ClusterMunitionProjectile");
        assertTrue(code.contains("ClusterSubProjectile"));
        assertFalse(code.contains("CbcMsApSpawn"));
        assertFalse(code.contains("findNearestEnemyShip"));
        assertFalse(code.contains("split_aim_ship"));
    }

    @Test public void allThreeGuidancePathsCheckLockLoss() throws IOException {
        for (String name : new String[]{"CannonMissile", "GuidedShell", "ClusterMunition"}) {
            String code = bytecode(name + "Projectile");
            assertTrue(name, code.contains("CannonGuidanceJam") && code.contains("breaksLock") && code.contains("lost"));
        }
        assertEquals(.045, GuidedShellProjectile.LATERAL_THRUST_COEFF, 0);
        assertEquals(.08, GuidedShellProjectile.MAX_LATERAL_THRUST, 0);
        assertEquals(GuidedShellProjectile.LATERAL_THRUST_COEFF, ClusterMunitionProjectile.LATERAL_THRUST_COEFF, 0);
        assertEquals(GuidedShellProjectile.MAX_LATERAL_THRUST, ClusterMunitionProjectile.MAX_LATERAL_THRUST, 0);
    }

    // Read constant-pool references without loading the optional projectile superclass.
    private static String bytecode(String name) throws IOException {
        try (var in = SpecialRoundBalanceTest.class.getResourceAsStream(name + ".class")) {
            assertNotNull(name, in);
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    @Test public void pulseHasShortRangeAndGradualDamping() {
        assertEquals(24, EMPProjectile.EMP_RADIUS, 0);
        assertEquals(60, EMPProjectile.EMP_DURATION_TICKS);
        assertEquals(.85, EMPProjectile.EMP_DAMPENING, 0);
        assertEquals(6, EMPProjectile.DETONATION_RANGE, 0);
    }
}
