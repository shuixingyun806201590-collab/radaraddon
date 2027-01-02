package com.yourname.radaraddon.heliircm;

import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class HeliIrcmAutoDispenseTest {
    @Test
    public void recedeUsesLinearDistanceMarginNotSquaredAddition() {
        // At 250m, a 2m outward jitter must NOT mark the missile as passed (old minDistSqr + 64 triggered at 0.13m).
        assertFalse(HeliIrcmAutoDispense.hasReceded(250.0, 252.0, new Vec3(252.0, 0, 0), new Vec3(1.0, 0, 0)));
        assertFalse(HeliIrcmAutoDispense.hasReceded(250.0, 257.9, new Vec3(257.9, 0, 0), new Vec3(1.0, 0, 0)));
        assertTrue(HeliIrcmAutoDispense.hasReceded(250.0, 258.1, new Vec3(258.1, 0, 0), new Vec3(1.0, 0, 0)));

        // At 20m, receding by >8m with outward relative velocity marks passed; inward velocity does not.
        assertFalse(HeliIrcmAutoDispense.hasReceded(20.0, 27.9, new Vec3(27.9, 0, 0), new Vec3(1.0, 0, 0)));
        assertTrue(HeliIrcmAutoDispense.hasReceded(20.0, 28.5, new Vec3(28.5, 0, 0), new Vec3(1.0, 0, 0)));
        assertFalse(HeliIrcmAutoDispense.hasReceded(20.0, 28.5, new Vec3(28.5, 0, 0), new Vec3(-1.0, 0, 0)));
    }
}
