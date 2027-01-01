package com.yourname.radaraddon.cannon.giant;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ROT-2b: the formed gun at work (master casing ticker). Server: rotor rpm = shaft rpm / 4 from the power inputs (all
 * turning ones must agree, else it jams), capped at 45 and reached over ~1.5 s; with a redstone signal on the loader, a
 * column passing the feeder takes the next shell from the magazine, and a loaded column passing the opposite side fires it
 * out of its barrel (CBCMS flies and resolves the round). Clients run the same rotor on their side (synced every 2 s or on
 * a change) and draw the effects ({@link com.yourname.radaraddon.cannon.giant.client.GiantClientFx}). Top-level class.
 */
public final class GiantMaster {
    /** Rotor column circle (blocks) and the bolt / shell numbers the art uses. */
    public static final double RB = 1.12;
    /** rpm per second the rotor gains or loses (inertia of the cage). */
    static final float SPIN = 30f;
    static final float SPREAD = 0.8f;
    static final int MAX_MAGAZINE = 128;

    private GiantMaster() {}

    public static void tick(Level level, BlockPos pos, BlockState st, GiantCasingBlockEntity be) {
        if (!be.isMaster() || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if (level.isClientSide) {
            be.prevAngle = be.angle;
            be.angle = wrap(be.angle + be.rpm * 0.3f);
            com.yourname.radaraddon.cannon.giant.client.GiantClientHooks.tick(level, be.layout.frame(pos), be, null);
            return;
        }
        if (level instanceof ServerLevel sl) server(sl, pos, be);
    }

    static float wrap(float a) {
        a %= 360f;
        return a < 0 ? a + 360f : a;
    }

    static void server(ServerLevel level, BlockPos pos, GiantCasingBlockEntity be) {
        if (be.pendingBreak != null) {
            BlockPos broken = be.pendingBreak;
            be.pendingBreak = null;
            GiantForming.unform(level, pos, broken);
            return;
        }
        GiantLayout lay = be.layout;
        GiantFrame f = lay.frame(pos);
        float shaft = 0;
        boolean mismatch = false, any = false;
        for (int i = 0; i < GiantRules.CORNERS.length; i++) {
            if (!lay.hasDrive(i)) continue;
            BlockPos p = f.pos(GiantRules.CORNERS[i][0], GiantRules.CORNERS[i][1], GiantRules.RL - 1);
            if (!(ExistingBlockEntities.get(level, p) instanceof GiantDriveBlockEntity d)) continue;
            float s = d.getSpeed();
            if (s == 0) continue;
            if (!any) shaft = s;
            else if (Math.abs(s - shaft) > 0.01f) mismatch = true;
            any = true;
        }
        float target = mismatch ? 0 : Mth.clamp(shaft / GiantRules.GEAR_RATIO, -GiantRules.ROTOR_MAX_RPM, GiantRules.ROTOR_MAX_RPM);
        be.mismatch = mismatch;
        be.jam = mismatch;
        if (be.redstone < 0 || level.getGameTime() % 10 == 0) be.redstone = signal(level, f) ? 1 : 0;
        if (--be.magazineAge <= 0) {
            be.magazine = magazine(level, f, lay);
            be.magazineAge = 20;
        }
        step(be, f, target, be.redstone > 0, new GiantWorldHost(level, be));
        int mask = be.loadedMask();
        if (Math.abs(be.rpm - be.sentRpm) > 1f || (be.sentRpm != 0 && be.rpm == 0) || mask != be.sentMask || be.trigger != be.sentTrigger
                || ++be.syncAge >= 40 || Float.isNaN(be.sentRpm)) {
            be.sentRpm = be.rpm;
            be.sentMask = mask;
            be.sentTrigger = be.trigger;
            be.syncAge = 0;
            be.setChanged();
            BlockState s = level.getBlockState(pos);
            level.sendBlockUpdated(pos, s, s, Block.UPDATE_CLIENTS);
        }
    }

    /**
     * One tick of the rotor, wherever the gun is (placed blocks or a mount's contraption): rpm toward target (SPIN rpm/s);
     * with the trigger on, a loaded column passing the firing point fires, an empty one passing the feeder takes a shell.
     * Returns true when something was fed or fired (the caller syncs).
     */
    public static boolean step(GiantCasingBlockEntity be, GiantFrame f, float target, boolean trigger, GiantHost host) {
        GiantLayout lay = be.layout;
        float stepRpm = SPIN / 20f;
        be.rpm += Mth.clamp(target - be.rpm, -stepRpm, stepRpm);
        float prev = be.angle;
        be.angle = wrap(be.angle + be.rpm * 0.3f);
        be.trigger = trigger;
        if (!trigger || be.rpm == 0) return false;
        boolean changed = false;
        float unwrapped = prev + be.rpm * 0.3f;
        int feed = lay.feedDeg(), fire = feed + 180;
        for (GiantColumn c : lay.columns) {
            float a0 = GiantRules.SLOT_DEG[c.slot()] + prev, a1 = GiantRules.SLOT_DEG[c.slot()] + unwrapped;
            if (crossed(a0, a1, fire) && !be.loaded[c.slot()].isEmpty()
                    && host.fire(muzzle(f, c, fire), f.forwardVec(), be.loaded[c.slot()])) {
                be.loaded[c.slot()] = ItemStack.EMPTY;
                be.shots++;
                host.shot(c.slot());
                changed = true;
            }
            if (crossed(a0, a1, feed) && be.loaded[c.slot()].isEmpty()) {
                be.loaded[c.slot()] = host.takeShell();
                changed |= !be.loaded[c.slot()].isEmpty();
            }
        }
        return changed;
    }

    /** True when an angle phi (deg) lies in (min(a0,a1), max(a0,a1)]: the column swept past it this tick. */
    static boolean crossed(float a0, float a1, float phi) {
        double lo = Math.min(a0, a1), hi = Math.max(a0, a1);
        double k = Math.floor((hi - phi) / 360.0);
        return phi + 360.0 * k > lo;
    }

    /** The muzzle of column c standing at angle deg, in the loader's frame. */
    public static Vec3 muzzle(GiantFrame f, GiantColumn c, double deg) {
        double a = Math.toRadians(deg);
        return f.point(RB * Math.cos(a), RB * Math.sin(a), -c.length() - 0.6);
    }

    static boolean signal(Level level, GiantFrame f) {
        return f.powered((source, side) -> LoadedBlocks.signal(level, source, side) > 0);
    }

    static void redstoneDirty(Level level, BlockPos master) {
        if (ExistingBlockEntities.get(level, master) instanceof GiantCasingBlockEntity be) be.redstone = -1;
    }

    /** Ammo boxes connected to the feeder (nearest first). */
    static List<BlockPos> magazine(Level level, GiantFrame f, GiantLayout lay) {
        List<BlockPos> out = new ArrayList<>();
        BlockPos feeder = f.pos(GiantRules.FEED_CELLS[lay.feeder]);
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        for (Direction d : Direction.values()) todo.add(feeder.relative(d));
        Set<BlockPos> seen = new HashSet<>();
        while (!todo.isEmpty() && out.size() < MAX_MAGAZINE) {
            BlockPos p = todo.pop();
            if (!seen.add(p) || !(ExistingBlockEntities.get(level, p) instanceof GiantAmmoBoxBlockEntity)) continue;
            out.add(p);
            for (Direction d : Direction.values()) todo.add(p.relative(d));
        }
        return out;
    }

    static int magazineShells(Level level, List<BlockPos> mags) {
        int n = 0;
        for (BlockPos p : mags) if (ExistingBlockEntities.get(level, p) instanceof GiantAmmoBoxBlockEntity box) n += box.count();
        return n;
    }

    /** One line for a right-click on the formed gun. */
    static String status(Level level, GiantCasingBlockEntity be) {
        GiantLayout lay = be.layout;
        GiantFrame f = lay.frame(be.getBlockPos());
        List<BlockPos> mags = magazine(level, f, lay);
        int inside = Integer.bitCount(be.loadedMask());
        StringBuilder sb = new StringBuilder("巨型转管机炮 · ").append(lay.columns.size()).append(" 管 · 转子 ")
                .append(String.format("%.0f", Math.abs(be.rpm))).append(" rpm（每秒 ")
                .append(String.format("%.1f", Math.abs(be.rpm) * lay.columns.size() / 60f)).append(" 发）· 装弹机里 ")
                .append(inside).append(" 发 · 弹药库 ").append(magazineShells(level, mags)).append(" 发（").append(mags.size())
                .append(" 块）· 扳机").append(signal(level, f) ? "开" : "关（给装弹机红石信号开火）");
        if (be.mismatch) sb.append(" · 几个动力输入转速不一致，转子卡住了");
        if (lay.mounted) sb.append(" · 在 CBC 火炮底座上：底座开火第二期接上");
        if (!GiantShells.cbcms()) sb.append(" · 没装 CBCMS，打不了标准炮弹");
        return sb.toString();
    }
}
