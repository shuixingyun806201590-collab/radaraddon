package com.yourname.radaraddon.vehicle.ladder;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Predicate;

/**
 * BL-4 (spark k4o903l3G9, 11-07: 14 ladders x 61 parts made every entity query on the server walk 854 parts, ~20% of the main
 * thread): boarding ladder parts stay out of Forge's per-Level part table (ServerLevel.dragonParts / ClientLevel.partEntities),
 * which Level.getEntities walks whole on every call. They are kept here instead, per Level (LadderPartStore on the Level), and
 * a query only looks at the parts of ladders whose overall box (BoardingLadderEntity.partBounds, the union of its cells) meets
 * the query box.
 * <ul>
 * <li>trackStart / trackEnd stand in for {@code isMultipartEntity()} in the Server/ClientLevel tracking callbacks
 * (mixin.MixinServerLevelCallbacksLadderParts, mixin.client.MixinClientLevelCallbacksLadderParts): a ladder registers here and
 * answers false, so Forge never puts its parts in its table. The ladder itself still goes into the vanilla entity sections.</li>
 * <li>collect / collectTyped run at the end of the two Level.getEntities overloads (mixin.MixinLevelLadderParts) with Forge's
 * own conditions: {@code p != except && box meets && predicate}, typed: {@code tryCast}, then box, predicate, limit.
 * The parts land at the end of the list, where Forge's loop put them.</li>
 * <li>part(level, id) backs ServerLevel.getEntityOrPart (mixin.MixinServerLevelLadderParts), which the interact / attack
 * packets resolve their target with.</li>
 * <li>Cleared when the ladder stops being tracked, and whole on LevelEvent.Unload / server stop (LadderPartIndexEvents).</li>
 * </ul>
 * Top-level, no lambdas (entity query path).
 */
public final class LadderPartIndex {
    private LadderPartIndex() {}

    @Nullable
    static LadderPartStore store(@Nullable Level level) {
        return level instanceof LadderPartLevel host ? host.radaraddon$ladderParts() : null;
    }

    /** In place of {@code e.isMultipartEntity()} when tracking starts: ladders register here and keep out of Forge's table. */
    public static boolean trackStart(Entity e) {
        if (e instanceof BoardingLadderEntity ladder) {
            if (!add(ladder.level(), ladder)) return true;   // a Level without a store (never woven): Forge's table as before
            return false;
        }
        return e.isMultipartEntity();
    }

    /** In place of {@code e.isMultipartEntity()} when tracking ends. */
    public static boolean trackEnd(Entity e) {
        if (e instanceof BoardingLadderEntity ladder) {
            if (!remove(ladder.level(), ladder)) return true;
            return false;
        }
        return e.isMultipartEntity();
    }

    /** Registers the ladder and its parts' current ids; false when the Level has no store. */
    public static boolean add(Level level, BoardingLadderEntity ladder) {
        LadderPartStore s = store(level);
        if (s == null) return false;
        synchronized (s) {
            BoardingLadderEntity[] old = s.ladders;
            int at = indexOf(old, ladder);
            if (at < 0) {
                BoardingLadderEntity[] next = new BoardingLadderEntity[old.length + 1];
                System.arraycopy(old, 0, next, 0, old.length);
                next[old.length] = ladder;
                s.ladders = next;
            }
            for (PartEntity<?> p : ladder.getParts()) s.byId.put(p.getId(), (BoardingLadderPart) p);
        }
        return true;
    }

    /** Drops the ladder and its parts; false when the Level has no store. */
    public static boolean remove(Level level, BoardingLadderEntity ladder) {
        LadderPartStore s = store(level);
        if (s == null) return false;
        synchronized (s) {
            BoardingLadderEntity[] old = s.ladders;
            int at = indexOf(old, ladder);
            if (at >= 0) {
                BoardingLadderEntity[] next = old.length == 1 ? LadderPartStore.NONE : new BoardingLadderEntity[old.length - 1];
                System.arraycopy(old, 0, next, 0, at);
                System.arraycopy(old, at + 1, next, at, old.length - at - 1);
                s.ladders = next;
            }
            for (PartEntity<?> p : ladder.getParts()) if (s.byId.get(p.getId()) == p) s.byId.remove(p.getId());
        }
        return true;
    }

    /** Forgets every ladder of this Level (unload, disconnect, server stop). */
    public static void clear(@Nullable Level level) {
        LadderPartStore s = store(level);
        if (s == null) return;
        synchronized (s) {
            s.ladders = LadderPartStore.NONE;
            s.byId.clear();
        }
    }

    /** End of Level.getEntities(Entity, AABB, Predicate): Forge's part loop, for the ladders near the box only. */
    public static void collect(Level level, @Nullable Entity except, AABB box, Predicate<? super Entity> predicate, List<Entity> out) {
        LadderPartStore s = store(level);
        if (s == null) return;
        BoardingLadderEntity[] ladders = s.ladders;
        for (BoardingLadderEntity ladder : ladders) {
            AABB all = ladder.partBounds();
            if (all != null && !all.intersects(box)) continue;
            for (PartEntity<?> p : ladder.getParts()) {
                if (p != except && p.getBoundingBox().intersects(box) && predicate.test(p)) out.add(p);
            }
        }
    }

    /** End of Level.getEntities(EntityTypeTest, AABB, Predicate, List, int): as collect, typed, stopping at the limit. */
    public static <T extends Entity> void collectTyped(Level level, EntityTypeTest<Entity, T> test, AABB box, Predicate<? super T> predicate,
                                                       List<? super T> out, int limit) {
        LadderPartStore s = store(level);
        if (s == null || out.size() >= limit) return;
        BoardingLadderEntity[] ladders = s.ladders;
        for (BoardingLadderEntity ladder : ladders) {
            AABB all = ladder.partBounds();
            if (all != null && !all.intersects(box)) continue;
            for (PartEntity<?> p : ladder.getParts()) {
                T t = test.tryCast(p);
                if (t != null && t.getBoundingBox().intersects(box) && predicate.test(t)) {
                    out.add(t);
                    if (out.size() >= limit) return;
                }
            }
        }
    }

    /** A registered ladder part by entity id (ServerLevel.getEntityOrPart's fallback), or null. */
    @Nullable
    public static Entity part(Level level, int id) {
        LadderPartStore s = store(level);
        if (s == null) return null;
        synchronized (s) {
            return s.byId.get(id);
        }
    }

    /** Ladders registered in this Level (tests, diagnostics). */
    public static int ladderCount(Level level) {
        LadderPartStore s = store(level);
        return s == null ? 0 : s.ladders.length;
    }

    /** Parts registered by id in this Level (tests, diagnostics). */
    public static int partCount(Level level) {
        LadderPartStore s = store(level);
        if (s == null) return 0;
        synchronized (s) {
            return s.byId.size();
        }
    }

    private static int indexOf(BoardingLadderEntity[] a, BoardingLadderEntity l) {
        for (int i = 0; i < a.length; i++) if (a[i] == l) return i;
        return -1;
    }
}
