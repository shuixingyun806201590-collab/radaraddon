package com.yourname.radaraddon.company;

import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class MissionLedgerTest {
    @Test public void unloadedIsNotDead() {
        var b = new MissionSpawnLedger(UUID.randomUUID(),UUID.randomUUID(),42,-71,22);
        b.add("CAP_FIGHTER",0,240,0);
        var r = b.records.get(0);
        assertEquals(MissionEntityState.PENDING,r.state);
        r.observe(MissionEntityState.SPAWNED,.43f);
        r.observe(MissionEntityState.UNLOADED_ALIVE,0);
        var copy = MissionSpawnLedger.load(b.save());
        var c = copy.records.get(0);
        assertEquals(r.recordId,c.recordId);
        assertEquals(MissionEntityState.UNLOADED_ALIVE,c.state);
        assertEquals(.43f,c.health,1e-6f);
        c.observe(MissionEntityState.SPAWNED,c.health);
        assertEquals(MissionEntityState.SPAWNED,c.state);
        assertFalse(c.dead());
        c.observe(MissionEntityState.DESTROYED,0);
        c.retry();
        c.observe(MissionEntityState.SPAWNED,1);
        assertEquals(1,copy.dead("CAP_"));
        assertTrue(b.conflicts(43,-70));
        assertFalse(b.conflicts(342,-71));
    }
}
