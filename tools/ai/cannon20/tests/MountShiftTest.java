package com.yourname.radaraddon.client;

import com.yourname.radaraddon.aam.MountShiftMath;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.aam.RackVisualShiftStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Run with the same compile classpath as the cannon20 probe. No world or client bootstrap. */
public final class MountShiftTest {
    private static int checks;
    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        checks++;
    }

    public static void main(String[] args) {
        for (int x = -8; x <= 8; x++) for (int y = -8; y <= 8; y++) for (int z = -8; z <= 8; z++) {
            int old = (x & 255) | ((y & 255) << 8) | ((z & 255) << 16);
            check(MountShiftMath.pack(2*x,2*y,2*z) == old, "legacy");
        }
        CompoundTag tag = new CompoundTag();
        for (int i = -88; i <= 88; i++) {
            int value = MountShiftMath.pack(i, i/2, -i);
            RackVisualShift.writeTag(tag, value);
            int packed = RackVisualShift.pack(tag.getByte("rvsx"),tag.getByte("rvsy"),tag.getByte("rvsz"))
                    | (tag.getByte("rvss") << 24);
            check(packed == value && RackVisualShift.unpackX(packed) == i*.5
                    && RackVisualShift.unpackY(packed) == (i/2)*.5 && RackVisualShift.unpackZ(packed) == -i*.5, "NBT " + i);
        }
        RackVisualShift.writeTag(tag, 0);
        check(tag.isEmpty(), "reset removes fractional flags");
        for (int axis = 0; axis < 3; axis++) for (int sign : new int[]{1,-1}) {
            int limit = axis == 2 ? 44 : 12;
            int atLimit = MountShiftMath.set(0,axis,sign*100,limit);
            check(MountShiftMath.half(atLimit,axis) == sign*limit*2, "clamp");
            check(MountShiftMath.drag(sign*.60/16, false) == sign*2, "pixel snap");
            check(MountShiftMath.drag(sign*.60/16, true) == sign, "fine snap");
        }
        check(Double.isNaN(MountShiftMath.projection(-1, 1, 1)), "parallel");
        for (int side : new int[]{1,-1}) {
            var view = new MountShiftView(new Matrix4f().lookAt(0,0,side*4,0,0,0,0,1,0),
                    new Matrix4f().perspective((float)Math.toRadians(70), 1.6f, .05f, 128f));
            AABB barrel = new AABB(-.125,-.125,-1.125,.125,.125,1.125);
            view.pick(barrel,null,0,0);
            check(view.face == (side == 1 ? Direction.SOUTH : Direction.NORTH), "visible face");
            check(MountShiftMath.arrow(2,false,view.right,view.up) == side, "screen right");
            check(MountShiftMath.arrow(2,true,view.right,view.up) == 2, "screen up");
            Vec3 axis = new Vec3(1,0,0), start = new Vec3(.125,0,0);
            double t0 = 0;
            for (int i=0; i<2; i++) {
                var p = view.clip.transform(new Vector4f(.35f+i*.0625f,0,0,1));
                view.pick(barrel,null,p.x/p.w,p.y/p.w);
                check(view.hover == 0, "axis pick");
                double t = view.projection(start, axis);
                if (i==0) t0 = t;
                else check(Math.abs(t-t0-.0625)<1e-4 && MountShiftMath.drag(t-t0,false)==2, "axis drag");
            }
        }
        var storage = new RackVisualShiftStorage();
        var pos = new BlockPos(-18,61,0);
        int packed = MountShiftMath.pack(-1,4,21);
        storage.put(pos, packed);
        storage.put(pos.east(32), 1);
        var restored = RackVisualShiftStorage.load(storage.save(new CompoundTag()));
        int[] visits = {0};
        restored.forChunk(new ChunkPos(pos), (key, value) -> {
            visits[0]++;
            check(key.equals(pos) && value == packed, "only watched chunk");
        });
        check(visits[0] == 1, "watch count");
        restored.put(pos,0);
        check(restored.get(pos) == 0 && restored.get(pos.east(32)) == 1, "chunk removal");
        System.out.println("MOUNT_SHIFT PASS checks=" + checks + " legacy=4913 sides=2 NBT=177 range=+/-44px");
    }
}
