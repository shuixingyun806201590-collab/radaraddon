package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.CannonVisuals;
import com.yourname.radaraddon.magazine.MagazineReadyRack;
import com.yourname.radaraddon.turret.TurretPen;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class TankCannonPhase1Test {
    private static final int[] CALIBERS = {105,120,125};
    private static final Vec3 FORWARD = new Vec3(0,0,1);

    @Test public void mainGunProfilesIncreaseAndRetainNeedleLengths() {
        CannonVisuals max = CannonVisuals.of(AircraftCannonProfile.SINGLE_75);
        double[] previous = {max.muzzleFlashLen(),max.muzzleFlashLen(),max.shockRingMaxR(),
                max.tracerWidth(),0,0};
        // The airborne ribbon stretches independently of the existing tank needle.
        double[] needleLength = {11,14.5,15.5};
        int index = 0;
        for (int caliber : CALIBERS) {
            TankGunSpec gun = TankGunSpec.of(caliber);
            assertEquals(needleLength[index++],gun.tracerLength(),0);
            double[] fields = {gun.fireballDiameter(),gun.spearLength(),gun.dustWaveRadius(),
                    gun.tracerWidth(),gun.tracerLength(),gun.recoilImpulse()};
            for (int i = 0; i < fields.length; ++i) assertTrue(fields[i] > previous[i]);
            previous = fields;
            assertEquals(gun.recoilTravel(),gun.recoil(0),1e-7);
            assertEquals(0,gun.recoil(gun.returnTicks()),0);
            assertTrue(gun.recoil(gun.returnTicks()-1)>0);
        }
    }

    @Test public void actualControlSurfaceAndAmmoPermissions() throws ReflectiveOperationException {
        assertTrue(ITankMainGun.class.isAssignableFrom(TankCannonBlockEntity.class));
        assertEquals(boolean.class,ITankMainGun.class.getMethod("requestFire", UUID.class).getReturnType());
        assertEquals(Vec3.class,ITankMainGun.class.getMethod("getGuidanceBeamSource").getReturnType());
        assertEquals(void.class,ITankMainGun.class.getMethod("setAimCommand",Vec3.class,double.class,boolean.class).getReturnType());
        assertEquals(boolean.class,ITankMainGun.class.getMethod("selectAmmoType",TankAmmoKind.class).getReturnType());
        assertEquals(TankReloadSnapshot.class,ITankMainGun.class.getMethod("getReloadSnapshot").getReturnType());
        for (int caliber : CALIBERS) {
            TankBreech breech = new TankBreech(TankGunSpec.of(caliber));
            for (TankAmmoKind kind : TankAmmoKind.values()) {
                TankAmmoKind old = breech.selected;
                boolean allowed = kind != TankAmmoKind.ATGM || caliber == 125;
                assertEquals(allowed, breech.select(kind));
                assertEquals(allowed ? kind : old,breech.selected);
            }
        }
        assertFalse(TankAmmoKind.APFSDS.explosionFlash());
        assertFalse(TankAmmoKind.APFSDS.explosionSfx());
        assertTrue(TankAmmoKind.HEATFS.explosionFlash());
        assertTrue(TankAmmoKind.HEFRAG.explosionSfx());
        assertFalse(TankAmmoKind.ATGM.allowed(75));
    }

    @Test public void rackNeverConsumesGhostOrUnselectedPocket() {
        List<TankAmmoKind> rack = new ArrayList<>(Collections.nCopies(MagazineReadyRack.COUNT,null));
        rack.set(0,TankAmmoKind.APFSDS);
        rack.set(9,TankAmmoKind.HEATFS);
        var take = (java.util.function.Function<TankAmmoKind,TankAmmoKind>) wanted ->
                MagazineReadyRack.takeSelected(i -> rack.get(i) == wanted, () -> {
                    TankAmmoKind round = rack.remove(0);
                    rack.add(null);
                    return round;
                }, i -> rack.set(i,null), null);
        assertNull(take.apply(TankAmmoKind.ATGM));
        assertSame(TankAmmoKind.HEATFS,take.apply(TankAmmoKind.HEATFS));
        assertSame(TankAmmoKind.APFSDS,rack.get(0));
        assertNull(take.apply(TankAmmoKind.HEATFS));
        assertSame(TankAmmoKind.APFSDS,take.apply(TankAmmoKind.APFSDS));
        assertNull(take.apply(TankAmmoKind.APFSDS));
        assertTrue(rack.stream().allMatch(Objects::isNull));
    }

    @Test public void timedTransferReturnsToSightAndNeverFiresWhileLoading() {
        for (int caliber : CALIBERS) {
            int expected = caliber == 105 ? 90 : caliber == 120 ? 110 : 130;
            TankBreech breech = new TankBreech(TankGunSpec.of(caliber));
            breech.aim(new Vec3(0,Math.tan(Math.toRadians(12)),1));
            breech.load();
            assertEquals(12, breech.elevation(),1e-5);
            assertEquals(expected / 20f, breech.snapshot(TankAmmoKind.HEFRAG,8,false).reloadSeconds(), 1e-6);
            for (int t = 1; t <= expected; ++t) {
                assertEquals(t == expected, breech.step());
                if (t == 25) breech.select(TankAmmoKind.HEATFS);
                if (t == 65) assertEquals(caliber == 125 ? 3 : 12, breech.elevation(),1e-5);
                TankReloadSnapshot status = breech.snapshot(TankAmmoKind.HEFRAG,8,false);
                assertEquals(t / (double)expected,status.progress(),1e-10);
                assertEquals(t == expected ? TankAmmoKind.HEFRAG : null,status.chambered());
                assertEquals(8,status.remaining());
            }
            assertEquals(12,breech.elevation(),1e-5);
            assertEquals(TankAmmoKind.HEATFS,breech.selected);
            assertFalse(breech.step());
            assertNull(breech.snapshot(null,0,false).chambered());
        }
    }

    @Test public void elevationLimitsAndClearanceLock() {
        for (int caliber : CALIBERS) {
            TankBreech breech = new TankBreech(TankGunSpec.of(caliber));
            breech.aim(new Vec3(0,1,0));
            assertTrue(breech.limited);
            assertEquals(breech.spec.maxPitch(),breech.pitch,1e-6);
            breech.aim(new Vec3(0,-1,0));
            assertTrue(breech.limited);
            assertEquals(breech.spec.minPitch(),breech.pitch,1e-6);
            breech.aim(FORWARD);
            assertFalse(breech.limited);
            assertTrue(breech.snapshot(TankAmmoKind.APFSDS,0,true).limited());
        }
    }

    @Test public void dryFlightAcrossChunkGapsAndMeasuredAirburst() throws IOException {
        for (TankAmmoKind kind : TankAmmoKind.values()) {
            TankFlight path = new TankFlight(kind,Vec3.ZERO,FORWARD,368);
            int crossed = 0;
            for (int i = 0; i < 100 && path.distance < 368; i++) {
                int column = (int)Math.floor(path.position.z/16);
                path.step(null);
                crossed += (int)Math.floor(path.position.z/16) - column;
            }
            assertTrue(crossed >= 22);
            if (kind == TankAmmoKind.HEFRAG) assertEquals(368,path.distance,1e-8);
            if (kind != TankAmmoKind.ATGM) assertTrue(path.position.y < 0);
        }
        for (Class<?> type : List.of(TankFlight.class,TankShot.class,TankBallisticsManager.class,TankContact.class)) {
            try (var stream = type.getResourceAsStream(type.getSimpleName()+".class")) {
                assertNotNull(stream);
                String code = new String(stream.readAllBytes(),StandardCharsets.ISO_8859_1);
                for (String denied : List.of("addFreshEntity","forceChunk","setChunkForced","AbstractArrow","addRegionTicket"))
                    assertFalse(denied,code.contains(denied));
            }
        }
    }

    @Test public void continuousGravityAndDropSolutionAgree() {
        for (TankAmmoKind kind : TankAmmoKind.values()) {
            if (kind == TankAmmoKind.ATGM) continue;
            for (int meters : new int[]{50,384,800,1200}) {
                var line = TankFlight.compensate(kind, FORWARD, meters);
                TankFlight path = new TankFlight(kind,Vec3.ZERO,line,0);
                Vec3 prev;
                do {
                    prev = path.position;
                    path.step(null);
                } while (path.position.z < meters && path.age < 200);
                double fraction = (meters - prev.z)/(path.position.z - prev.z);
                assertEquals(0,prev.lerp(path.position,fraction).y,.05);
            }
        }
    }

    @Test public void missileIgnitionSteeringAndRange() {
        TankFlight missile = new TankFlight(TankAmmoKind.ATGM,Vec3.ZERO,FORWARD,0);
        Vec3 aim = new Vec3(90,0,300);
        for (int i=0; i<6; i++) missile.step(aim);
        assertEquals(17.4,missile.position.z,1e-5);
        assertEquals(0,missile.position.x,0);
        missile.step(aim);
        assertEquals(5.8,missile.velocity.length(),1e-5);
        assertTrue(missile.position.x>0);
        for(int i=0; i<230 && missile.distance<1200; ++i) missile.step(null);
        assertEquals(1200,missile.distance,1e-6);
    }

    @Test public void armorAndGlancingHitsUseTheTurretVerdict() {
        var result = TankShot.penetration(8,16.5,1,30,false,false,.1);
        assertEquals(TurretPen.PENETRATE,result.outcome);
        assertTrue(result.mass>0 && result.mass<8);
        assertEquals(TurretPen.BOUNCE,TankShot.penetration(8,16.5,.1,30,false,false,.1).outcome);
        assertEquals(TurretPen.STOP,TankShot.penetration(8,16.5,1,30,false,true,.1).outcome);
        assertEquals(TurretPen.STOP,TankShot.penetration(8,14,.05,30,true,false,.1).outcome);
    }
}
