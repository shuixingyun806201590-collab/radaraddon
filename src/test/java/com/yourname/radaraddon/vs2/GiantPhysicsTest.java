package com.yourname.radaraddon.vs2;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.reflect.Proxy;
import java.util.*;
import net.minecraft.world.phys.AABB;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.junit.Test;
import org.valkyrienskies.core.apigame.world.chunks.BlockType;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import static org.junit.Assert.*;

public class GiantPhysicsTest {
    @Test public void marginsIncludeNegativeChunksAndNeverRejectYards() {
        ShipyardBand.configure(-7000,7001,3000,7001,8);
        var cells = new LongOpenHashSet();
        var hull = new AABB(0,0,0,15,10,15);
        assertTrue(GiantTerrain.cover(cells,hull,0,96));
        assertFalse(GiantTerrain.outside(cells,-6,6));
        assertTrue(GiantTerrain.outside(cells,-7,6));
        assertTrue(GiantTerrain.cover(cells,hull,16,96));
        assertFalse(GiantTerrain.outside(cells,8,8));
        assertTrue(GiantTerrain.outside(cells,9,8));
        assertTrue(GiantTerrain.cover(cells,hull,300,96));
        assertFalse(GiantTerrain.outside(cells,18,0));
        assertTrue(GiantTerrain.outside(cells,19,0));
        assertFalse(GiantTerrain.outside(cells,0,3000<<8));
        assertFalse(GiantTerrain.outside(null,200,0));
        assertFalse(GiantTerrain.cover(cells,null,0,96));
    }

    @Test public void onlyInteriorScratchCellsCanChange() {
        assertFalse(GiantVoxels.large(new AABB(0,0,0,79,20,50),80000));
        assertTrue(GiantVoxels.large(new AABB(0,0,0,80,20,50),80000));
        byte[] mask = new byte[4096];
        Arrays.fill(mask,GiantVoxels.FULL);
        int c = 0x777;
        assertEquals(GiantVoxels.FULL,GiantVoxels.replacement(mask,c));
        for (int offset : new int[]{1,-1,16,-16,256,-256}) {
            mask[c+offset]=0;
            assertEquals(0,GiantVoxels.replacement(mask,c));
            mask[c+offset]=GiantVoxels.FULL;
        }
        mask[c]=GiantVoxels.DECOR;
        assertEquals(GiantVoxels.DECOR,GiantVoxels.replacement(mask,c));
        for (int edge : new int[]{0x077,0xf77,0x707,0x7f7,0x770,0x77f}) {
            assertEquals(0,GiantVoxels.replacement(mask,edge));
            mask[edge]=GiantVoxels.DECOR;
            assertEquals(0,GiantVoxels.replacement(mask,edge));
        }
        BlockType air = () -> 0, solid = () -> 1, other = () -> 2;
        var output = new BlockType[4096];
        Arrays.fill(output,other);
        GiantVoxels.apply(mask,output,null,solid,air);
        assertSame(air,output[c]);
        assertSame(other,output[c-1]);
        assertSame(solid,output[0x444]);
        assertSame(other,output[0xf77]);
        assertEquals(64,VsDenseTerrainFast.VERIFY_SECTIONS);
    }

    @Test public void mixedControllersAndRecoilNeverCached() {
        var cfg = new VSPhysicsSoftTunerCfg();
        assertTrue(GiantBuoyancy.allowed("org.valkyrienskies.eureka.Buoyancy",cfg.giantBuoyancyKeywords));
        assertFalse(GiantBuoyancy.allowed("org.valkyrienskies.eureka.ship.EurekaShipControl",cfg.giantBuoyancyKeywords));
        for (String key : List.of("radaraddon","ControlCraft","Clockwork","TAOV","VMod","recoil","weapon","thrust"))
            assertFalse(GiantBuoyancy.allowed(key+".WaterDrag",new String[]{"water"}));
    }

    @Test public void everyThirdStepRecomputesAndImpulseInvalidatesImmediately() {
        int[] calls = {0};
        Vector3d force = new Vector3d(), torque = new Vector3d();
        var ship = (PhysShip)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{PhysShip.class},
                (p,m,args) -> {
                    if (m.getName().equals("applyInvariantForce")) force.add((Vector3dc)args[0]);
                    if (m.getName().equals("applyInvariantTorque")) torque.add((Vector3dc)args[0]);
                    if (m.getName().equals("applyInvariantForceToPos")) {
                        force.add((Vector3dc)args[0]);
                        torque.add(new Vector3d((Vector3dc)args[1]).cross((Vector3dc)args[0]));
                    }
                    return null;
                });
        ShipForcesInducer source = target -> {
            calls[0]++;
            target.applyInvariantForce(new Vector3d(1,2,3));
            target.applyInvariantForce(new Vector3d(1,1,1));
            target.applyInvariantTorque(new Vector3d(0,0,1));
            target.applyInvariantForceToPos(new Vector3d(0,3,0),new Vector3d(2,0,0));
        };
        var sample = new BuoyancySample(source,new GiantBuoyancy(null));
        for (int tick=1; tick<=6; tick++) {
            var selected = sample.select(ship,tick,3,new Vector3d(tick>=5?.51:0,0,0),
                    new Vector3d(0,tick==6?.16:0,0),new Quaterniond());
            if (selected != null) selected.applyForces(ship);
            assertEquals(new Vector3d(2,6,4).mul(tick),force);
            assertEquals(new Vector3d(0,0,7).mul(tick),torque);
            assertEquals(tick<4?1:tick-2,calls[0]);
        }
    }

    @Test public void mutationOrFailurePermanentlyBypassesThatSourceClass() {
        int[] writes = {0};
        var ship = (PhysShip)Proxy.newProxyInstance(getClass().getClassLoader(),new Class[]{PhysShip.class},
                (p,m,args) -> {
                    if (m.getName().equals("getId")) return 19L;
                    if (m.getName().equals("setDoFluidDrag")) writes[0]++;
                    return null;
                });
        ShipForcesInducer setter = target -> target.setDoFluidDrag(false);
        ShipForcesInducer bad = target -> { throw new IllegalStateException("test"); };
        var owner = new GiantBuoyancy(null);
        for (ShipForcesInducer source : List.of(setter,bad)) {
            var sample = new BuoyancySample(source,owner);
            sample.select(ship,1,3,new Vector3d(),new Vector3d(),new Quaterniond()).applyForces(ship);
            assertTrue(owner.direct(source.getClass()));
        }
        assertEquals(1,writes[0]);
    }

    @Test public void dockRequiresContinuousPressureAndAnyMemberWakesIsland() {
        assertTrue(DockAnchor.slow(.08*.08,.03*.03));
        assertFalse(DockAnchor.slow(.081*.081,0));
        assertTrue(DockAnchor.pressure(44,0,45,8));
        assertTrue(DockAnchor.pressure(60,8,45,8));
        assertFalse(DockAnchor.pressure(-1,0,45,8));
        var ids = Set.of(5L,8L);
        var a = new DockAnchor(ids);
        for (int i=1;i<=59;i++) assertFalse(a.ready(i,60,0));
        for (int i=61;i<120;i++) assertFalse(a.ready(i,60,0));
        assertTrue(a.ready(120,60,0));
        var islands = new IdleIslands();
        var frozen = new HashSet<Long>();
        try {
            DockAnchor.advance(120);
            assertTrue(a.commit(islands,frozen::add,frozen::remove,"contact"));
            assertEquals(ids,frozen);
            assertTrue(DockAnchor.anchored(5));
            DockAnchor.activity(8);
            assertTrue(islands.wake(8,frozen::remove));
            DockAnchor.released(8);
            assertTrue(frozen.isEmpty());
            assertFalse(DockAnchor.anchored(5));
            assertEquals(220,DockAnchor.cooldownUntil(5));
            assertFalse(a.ready(219,1,DockAnchor.cooldownUntil(8)));
            assertTrue(a.ready(220,1,DockAnchor.cooldownUntil(8)));
        } finally { DockAnchor.clear(); }
    }
}
