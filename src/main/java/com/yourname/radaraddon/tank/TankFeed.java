package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.magazine.MagazineZone;
import com.yourname.radaraddon.magazine.MagazineZones;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Only actual ready positions on this ring are eligible. Without a ring a magazine must touch the breech. */
public final class TankFeed {
    private TankFeed() {}

    /** Live cells can swing clear of a hull's current bounds. The corresponding ring stays on its carrier. */
    static Object carrier(net.minecraft.world.level.Level level, BlockPos pos) {
        if (!VsPhysics.isLiveLevel(level)) return null;
        Object ship = VsPhysics.shipAt(level, pos);
        if (ship != null) return ship;
        TurretRingBlockEntity ring = TurretFrames.ringAt(level, pos);
        return ring == null ? null : VsPhysics.shipAt(level, ring.getBlockPos());
    }

    static List<MagazineZone> racks(ServerLevel level, BlockPos pos) {
        List<MagazineZone> found = new ArrayList<>();
        TurretRingBlockEntity ring = TurretFrames.ringAt(level, pos);
        if (ring != null) {
            for (BlockPos cell : ring.liveCells()) addRack(level, cell, found);
        } else {
            long own = VsPhysics.shipId(carrier(level, pos));
            for (Direction d : Direction.values()) {
                BlockPos cell = pos.relative(d);
                if (ExistingBlockEntities.get(level, cell) instanceof MagazineBlockEntity
                        && TurretFrames.ringAt(level, cell) == null
                        && VsPhysics.shipId(carrier(level, cell)) == own) addRack(level, cell, found);
            }
        }
        return found;
    }

    private static void addRack(ServerLevel level, BlockPos pos, List<MagazineZone> found) {
        if (!(ExistingBlockEntities.get(level, pos) instanceof MagazineBlockEntity mag)) return;
        MagazineZone zone = mag.zone();
        if (zone != null && !zone.detonated && !zone.burning && zone.fuseTicks <= 0 && !found.contains(zone)) found.add(zone);
    }

    static int count(List<MagazineZone> racks, int caliber) {
        int n = 0;
        for (MagazineZone zone : racks) {
            for (int i = 0; i < zone.rack.shells.getSlots(); ++i) {
                TankAmmoKind kind = TankAmmoKind.of(zone.rack.shells.getStackInSlot(i));
                if (kind != null && kind.allowed(caliber)) n++;
            }
        }
        return n;
    }

    static ItemStack take(List<MagazineZone> racks, TankAmmoKind kind) {
        for (MagazineZone zone : racks) {
            ItemStack round = zone.rack.takeMatching(kind.item(), zone.items);
            if (!round.isEmpty()) {
                zone.dirty = true;
                return round;
            }
        }
        return ItemStack.EMPTY;
    }

    /** With no free tray, the removed round must be secured before the new one can leave its rack. */
    static ItemStack exchange(List<MagazineZone> racks, TankAmmoKind kind, ItemStack old) {
        for (MagazineZone zone : racks) {
            var rack = zone.rack;
            for (int i = 0; i < rack.shells.getSlots(); i++) {
                ItemStack next = rack.shells.getStackInSlot(i);
                if (TankAmmoKind.of(next) != kind) continue;
                if (rack.locked) {
                    for (int j = 0; j < zone.activeSlots(); j++) {
                        if (!zone.items.insertItem(j, old, true).isEmpty()) continue;
                        ItemStack taken = rack.takeMatching(kind.item(), zone.items);
                        if (taken.isEmpty()) return ItemStack.EMPTY;
                        zone.items.insertItem(j, old, false);
                        return taken;
                    }
                    break;
                }
                rack.shells.setStackInSlot(i, old);
                return next;
            }
        }
        return ItemStack.EMPTY;
    }

    /** A long gun protects only its rear compartment, never the front rack or another turret. */
    public static boolean vent(ServerLevel level, BlockPos rack, MagazineZone zone) {
        if (zone == null || zone.detonated || !zone.hasExplosiveStock()) return false;
        TurretRingBlockEntity ring = TurretFrames.ringAt(level, rack);
        if (ring == null) return false;
        for (BlockPos cell : ring.liveCells()) {
            if (!(ExistingBlockEntities.get(level, cell) instanceof TankCannonBlockEntity gun) || gun.caliber() != 120) continue;
            Vec3 forward = Vec3.atLowerCornerOf(gun.facing().getNormal());
            if (Vec3.atLowerCornerOf(rack.subtract(cell)).dot(forward) >= 0) continue;
            for (BlockPos member : zone.members) {
                if (!ring.isLive(member) || Vec3.atLowerCornerOf(member.subtract(cell)).dot(forward) >= 0) return false;
            }
            zone.rack.clear();
            for (int i = 0; i < zone.items.getSlots(); ++i) zone.items.setStackInSlot(i, ItemStack.EMPTY);
            zone.fuseTicks = 0;
            zone.burning = false;
            zone.hp = 0;
            zone.dirty = true;
            MagazineZones.saveMembers(level, zone);
            Object ship = carrier(level, rack);
            Vec3 vent = TurretFrames.point(level, rack, Vec3.atCenterOf(rack).add(0, .5, 0), 1);
            Vec3 up = new Vec3(0, 1, 0);
            if (ship != null) {
                vent = VsPhysics.pointToWorld(ship, vent, false);
                up = VsPhysics.directionToWorld(ship, up, false);
            }
            if (vent != null && up != null)
                TankEffects.emit(level, "vent", 120, TankAmmoKind.HEFRAG, vent, up.normalize());
            return true;
        }
        return false;
    }
}
