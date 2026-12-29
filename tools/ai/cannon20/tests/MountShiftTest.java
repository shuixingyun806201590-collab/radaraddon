package com.yourname.radaraddon.client;

import com.yourname.radaraddon.aam.MountShiftMath;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.aam.RackVisualShiftStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.Arrays;
import java.util.Map;

/** Run with the same compile classpath as the cannon20 probe. No world or client bootstrap. */
public final class MountShiftTest {
    private static int checks;
    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        checks++;
    }

    private static void signature(String name, Class<?> result, Class<?>... parameters)
            throws ReflectiveOperationException {
        var method = RackVisualShift.class.getDeclaredMethod(name, parameters);
        int flags = method.getModifiers();
        check(Modifier.isPublic(flags) && Modifier.isStatic(flags) && method.getReturnType() == result,
                "incompatible RackVisualShift." + name + " descriptor");
    }

    private static void compatibility() throws ReflectiveOperationException {
        signature("applyNudge", boolean.class, Level.class, BlockPos.class, Direction.class, Player.class);
        signature("applyClient", void.class, BlockPos.class, int.class);
        signature("shiftHud", String.class, BlockState.class, int.class);
        for (String axis : new String[]{"X", "Y", "Z"}) {
            signature("unpack" + axis, int.class, int.class);
            signature("pixel" + axis, float.class, int.class);
        }
        // Legacy callers own the entire high byte. Even its low three bits must
        // never leak into the signed integer coordinate getters.
        for (int high = 0; high < 256; high++) {
            int x = (byte) high, y = (byte) (high + 127), z = (byte) ~high;
            int word = (high << 24) | ((z & 255) << 16) | ((y & 255) << 8) | (x & 255);
            check(RackVisualShift.unpackX(word) == x && RackVisualShift.unpackY(word) == y
                    && RackVisualShift.unpackZ(word) == z, "legacy angle byte " + high);
            check(RackVisualShift.pack(x, y, z) == (word & 0xFFFFFF), "signed legacy pack " + high);
        }
        for (int flags = 0; flags < 8; flags++) {
            int word = MountShiftMath.pack(-16 + (flags & 1), 4 + ((flags >> 1) & 1), -2 + (flags >> 2));
            check(word >>> 24 == flags && RackVisualShift.unpackX(word) == -8
                    && RackVisualShift.unpackY(word) == 2 && RackVisualShift.unpackZ(word) == -1,
                    "half flags keep integer bytes " + flags);
            check(RackVisualShift.pixelX(word) == -8 + (flags & 1)*.5f
                    && RackVisualShift.pixelY(word) == 2 + ((flags >> 1) & 1)*.5f
                    && RackVisualShift.pixelZ(word) == -1 + (flags >> 2)*.5f, "independent half bits " + flags);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Long, Integer> legacyMap(RackVisualShiftStorage storage) throws ReflectiveOperationException {
        var field = RackVisualShiftStorage.class.getDeclaredField("map");
        int flags = field.getModifiers();
        check(Modifier.isPrivate(flags) && Modifier.isFinal(flags) && !Modifier.isStatic(flags)
                && field.getType() == Map.class && field.getGenericType() instanceof ParameterizedType type
                && Arrays.equals(type.getActualTypeArguments(), new Class<?>[]{Long.class, Integer.class}),
                "legacy private final Map<Long, Integer> map");
        field.setAccessible(true);
        return (Map<Long, Integer>) field.get(storage);
    }

    private static void readOnly(Runnable change, String operation) {
        try {
            change.run();
            throw new AssertionError("legacy map allowed " + operation);
        } catch (UnsupportedOperationException expected) {
            checks++;
        }
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        compatibility();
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
            check(packed == value && RackVisualShift.pixelX(packed) == i*.5
                    && RackVisualShift.pixelY(packed) == (i/2)*.5 && RackVisualShift.pixelZ(packed) == -i*.5, "NBT " + i);
            var shifted = RackVisualShift.offset(packed);
            check(shifted.x == i/32d && shifted.y == (i/2)/32d && shifted.z == -i/32d, "render offset " + i);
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
        var same = pos.above(2);
        var other = pos.east(32);
        int angle = (0xE7 << 24) | RackVisualShift.pack(-13, 8, -1);
        var map = legacyMap(storage);
        var entries = map.entrySet();
        check(entries.isEmpty(), "empty storage view");
        storage.put(pos, 1);
        storage.put(same, 2);
        storage.put(other, angle);
        storage.put(pos, packed);
        check(entries.equals(Map.of(pos.asLong(), packed, same.asLong(), 2, other.asLong(), angle).entrySet())
                && map.get(pos.asLong()) == packed && map.size() == 3, "live cross-chunk insert and update");
        readOnly(() -> map.put(pos.asLong(), 9), "put");
        readOnly(() -> map.remove(pos.asLong()), "remove");
        readOnly(() -> entries.remove(Map.entry(same.asLong(), 2)), "entry removal");
        readOnly(() -> entries.iterator().next().setValue(42), "entry setValue");
        storage.put(same, 0);
        check(entries.equals(Map.of(pos.asLong(), packed, other.asLong(), angle).entrySet())
                && storage.get(same) == 0 && storage.get(pos) == packed, "remove one in a shared chunk");
        var restored = RackVisualShiftStorage.load(storage.save(new CompoundTag()));
        var loaded = legacyMap(restored);
        var loadedEntries = loaded.entrySet();
        check(loadedEntries.equals(entries) && loaded.get(other.asLong()) == angle
                && restored.get(other) == angle, "NBT preserves legacy angle and fractional word");
        int[] visits = {0};
        restored.forChunk(new ChunkPos(pos), (key, value) -> {
            visits[0]++;
            check(key.equals(pos) && value == packed, "only watched chunk");
        });
        check(visits[0] == 1, "watch count");
        restored.put(pos,0);
        check(restored.get(pos) == 0 && restored.get(other) == angle
                && loadedEntries.equals(Map.of(other.asLong(), angle).entrySet()), "chunk removal");
        check(entries.size() == 2 && map.get(pos.asLong()) == packed, "independent reloaded view");
        restored.put(other, 0);
        check(loadedEntries.isEmpty() && loaded.isEmpty(), "last chunk removed");
        restored.put(pos, packed);
        check(loadedEntries.equals(Map.of(pos.asLong(), packed).entrySet()), "recreated chunk visible");
        System.out.println("MOUNT_SHIFT PASS checks=" + checks + " legacy=4913 sides=2 NBT=177 range=+/-44px");
    }
}
