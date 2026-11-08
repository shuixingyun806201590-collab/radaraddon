"""BL-4 (spark k4o903l3G9, 11-07): boarding ladder parts out of Forge's global part table, found through LadderPartIndex.

Forge 1.20.1-47.2.0 Level.getEntities (both overloads) walks getPartEntities() whole on every call: 14 ladders x 61 parts =
854 extra box tests per entity query anywhere in the dimension. The fix keeps ladder parts out of ServerLevel.dragonParts /
ClientLevel.partEntities and lets the queries look only at ladders whose overall box meets the query box.

The harness compiles the real LadderPartIndex / LadderPartStore / LadderPartLevel / BoardingLadderGeometry against stand-ins
for Entity, PartEntity, AABB, EntityTypeTest, Level, ServerLevel, ClientLevel and the ladder (same cells, ids and union box as
BoardingLadderEntity.placeParts). The stand-in Level/ServerLevel/ClientLevel reproduce Forge 47.2.0's code (userdev patches:
section query, then the part loop) and, where the mixins weave, call the index (getEntities RETURN/TAIL, isMultipartEntity in
the tracking callbacks, getEntityOrPart RETURN). Without LadderPartIndex.java (the old tree) the stand-ins are plain Forge, so
the same test shows the old cost.
1. Regression: 14 ladders, one query far from all of them: ladder parts tested old 854, new 0 (only 14 ladder boxes compared).
2. Equivalence: random query boxes (inside, outside, across ladders, touching edges), both overloads, except / predicate /
   EntityTypeTest / limit: same set as Forge with the parts in its table, parts at the end of the list.
3. Interaction: every part found by id on the server (getEntityOrPart) with the ladder as parent; gone after the ladder is.
4. Registry: no ladder part in Forge's tables; nothing left after the ladder goes, a client world change or a dimension
   unload; server and client stores independent.
5. Source contract: mixin targets / SRG names / injection points / config sections, unload events, entity union box.
Run: python tools/ai/test_ladder_part_index.py [--repo <tree>]   (--repo: run against another checkout, e.g. the old code;
     MCP_TSRG=<joined.tsrg> checks the SRG names when no Gradle cache has MCPConfig)
"""
import json, os, re, subprocess, sys, tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_contest_mlrs import java_tools  # noqa: E402

REPO = Path(__file__).resolve().parents[2]
if "--repo" in sys.argv:
    REPO = Path(sys.argv[sys.argv.index("--repo") + 1]).resolve()
SRC = REPO / "src/main/java/com/yourname/radaraddon"
PKG = SRC / "vehicle/ladder"
FAILS = []


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if not ok:
        FAILS.append(what)


STUBS = {
    "javax/annotation/Nullable.java": """package javax.annotation;
public @interface Nullable {}
""",
    "it/unimi/dsi/fastutil/ints/Int2ObjectOpenHashMap.java": """package it.unimi.dsi.fastutil.ints;
public class Int2ObjectOpenHashMap<V> extends java.util.HashMap<Integer, V> {
    public V get(int k) { return super.get((Integer) k); }
    public V put(int k, V v) { return super.put((Integer) k, v); }
    public V remove(int k) { return super.remove((Integer) k); }
}
""",
    "net/minecraft/world/phys/AABB.java": """package net.minecraft.world.phys;
public class AABB {
    public final double minX, minY, minZ, maxX, maxY, maxZ;
    public AABB(double a, double b, double c, double d, double e, double f) {
        minX = Math.min(a, d); minY = Math.min(b, e); minZ = Math.min(c, f); maxX = Math.max(a, d); maxY = Math.max(b, e); maxZ = Math.max(c, f);
    }
    public boolean intersects(AABB o) { return minX < o.maxX && maxX > o.minX && minY < o.maxY && maxY > o.minY && minZ < o.maxZ && maxZ > o.minZ; }
    public AABB minmax(AABB o) { return new AABB(Math.min(minX, o.minX), Math.min(minY, o.minY), Math.min(minZ, o.minZ), Math.max(maxX, o.maxX), Math.max(maxY, o.maxY), Math.max(maxZ, o.maxZ)); }
}
""",
    "net/minecraft/world/entity/Entity.java": """package net.minecraft.world.entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;
public class Entity {
    private int id;
    private AABB bb = new AABB(0, 0, 0, 0, 0, 0);
    private final Level level;
    public Entity(Level level) { this.level = level; }
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public AABB getBoundingBox() { return bb; }
    public void setBoundingBox(AABB b) { bb = b; }
    public Level level() { return level; }
    public boolean isMultipartEntity() { return false; }
    public PartEntity<?>[] getParts() { return null; }
}
""",
    "net/minecraft/world/entity/item/ItemEntity.java": """package net.minecraft.world.entity.item;
public class ItemEntity extends net.minecraft.world.entity.Entity {
    public ItemEntity(net.minecraft.world.level.Level l) { super(l); }
}
""",
    "net/minecraftforge/entity/PartEntity.java": """package net.minecraftforge.entity;
import net.minecraft.world.entity.Entity;
public abstract class PartEntity<T extends Entity> extends Entity {
    private final T parent;
    public PartEntity(T parent) { super(parent.level()); this.parent = parent; }
    public T getParent() { return parent; }
}
""",
    "net/minecraft/world/level/entity/EntityTypeTest.java": """package net.minecraft.world.level.entity;
public interface EntityTypeTest<B, T extends B> {
    T tryCast(B b);
    static <B, T extends B> EntityTypeTest<B, T> forClass(final Class<T> c) {
        return new EntityTypeTest<B, T>() { @SuppressWarnings("unchecked") public T tryCast(B b) { return c.isInstance(b) ? (T) b : null; } };
    }
}
""",
    # Forge 1.20.1-47.2.0 Level.getEntities (Level.java.patch): vanilla section query, then the part loop; //COLLECT is where
    # mixin.MixinLevelLadderParts injects (RETURN / TAIL).
    "net/minecraft/world/level/Level.java": """package net.minecraft.world.level;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;
public class Level /*IMPL*/ {
    public final boolean isClientSide, indexed;
    public final List<Entity> sections = new ArrayList<>();
    /*FIELD*/
    public Level(boolean client, boolean indexed) { this.isClientSide = client; this.indexed = indexed; }
    public Collection<PartEntity<?>> getPartEntities() { return Collections.emptyList(); }
    public List<Entity> getEntities(Entity except, AABB box, Predicate<? super Entity> pred) {
        List<Entity> list = new ArrayList<>();
        for (Entity e : sections) if (e.getBoundingBox().intersects(box) && e != except && pred.test(e)) list.add(e);
        for (PartEntity<?> p : this.getPartEntities()) {
            if (p != except && p.getBoundingBox().intersects(box) && pred.test(p)) list.add(p);
        }
        /*COLLECT*/
        return list;
    }
    public <T extends Entity> void getEntities(EntityTypeTest<Entity, T> test, AABB box, Predicate<? super T> pred, List<? super T> out, int limit) {
        for (Entity e : sections) {
            T t = test.tryCast(e);
            if (t != null && t.getBoundingBox().intersects(box) && pred.test(t)) { out.add(t); if (out.size() >= limit) break; }
        }
        for (PartEntity<?> p : this.getPartEntities()) {
            T t = test.tryCast(p);
            if (t != null && t.getBoundingBox().intersects(box) && pred.test(t)) {
                out.add(t);
                if (out.size() >= limit) break;
            }
        }
        /*COLLECT_TYPED*/
    }
}
""",
    # ServerLevel: dragonParts filled by EntityCallbacks.onTrackingStart/End on isMultipartEntity() (ServerLevel.java.patch);
    # getEntityOrPart = sections then dragonParts (vanilla). /*START*/ etc. = mixin.MixinServerLevel*LadderParts.
    "net/minecraft/server/level/ServerLevel.java": """package net.minecraft.server.level;
import java.util.*;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.entity.PartEntity;
public class ServerLevel extends net.minecraft.world.level.Level {
    public final Map<Integer, PartEntity<?>> dragonParts = new LinkedHashMap<>();
    public ServerLevel(boolean indexed) { super(false, indexed); }
    @Override public Collection<PartEntity<?>> getPartEntities() { return dragonParts.values(); }
    public void onTrackingStart(Entity e) {
        sections.add(e);
        if (/*START*/e.isMultipartEntity()) for (PartEntity<?> p : e.getParts()) dragonParts.put(p.getId(), p);
    }
    public void onTrackingEnd(Entity e) {
        sections.remove(e);
        if (/*END*/e.isMultipartEntity()) for (PartEntity<?> p : e.getParts()) dragonParts.remove(p.getId());
    }
    public Entity getEntityOrPart(int id) {
        Entity found = null;
        for (Entity e : sections) if (e.getId() == id) { found = e; break; }
        if (found == null) found = dragonParts.get(id);
        /*BYID*/
        return found;
    }
}
""",
    "net/minecraft/client/multiplayer/ClientLevel.java": """package net.minecraft.client.multiplayer;
import java.util.*;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.entity.PartEntity;
public class ClientLevel extends net.minecraft.world.level.Level {
    public final Map<Integer, PartEntity<?>> partEntities = new LinkedHashMap<>();
    public ClientLevel(boolean indexed) { super(true, indexed); }
    @Override public Collection<PartEntity<?>> getPartEntities() { return partEntities.values(); }
    public void onTrackingStart(Entity e) {
        sections.add(e);
        if (/*START*/e.isMultipartEntity()) for (PartEntity<?> p : e.getParts()) partEntities.put(p.getId(), p);
    }
    public void onTrackingEnd(Entity e) {
        sections.remove(e);
        if (/*END*/e.isMultipartEntity()) for (PartEntity<?> p : e.getParts()) partEntities.remove(p.getId());
    }
}
""",
    # The ladder as BoardingLadderEntity: 61 parts with ids after its own, cells from the real geometry, union box (placeParts).
    "com/yourname/radaraddon/vehicle/ladder/BoardingLadderEntity.java": """package com.yourname.radaraddon.vehicle.ladder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;
public class BoardingLadderEntity extends Entity {
    public static long boundsReads;
    final BoardingLadderPart[] parts;
    private AABB partBounds;
    public BoardingLadderEntity(Level level, int id, double x, double y, double z, float yaw, double h) {
        super(level);
        double[][] cells = BoardingLadderGeometry.cells(BoardingLadderGeometry.MIN_H);
        parts = new BoardingLadderPart[cells.length];
        for (int i = 0; i < cells.length; i++) parts[i] = new BoardingLadderPart(this, i);
        setId(id);
        setBoundingBox(new AABB(x - .75, y, z - .75, x + .75, y + .5, z + .75));
        cells = BoardingLadderGeometry.cells(h);
        AABB all = null;
        for (int i = 0; i < parts.length; i++) {
            double[] b = BoardingLadderGeometry.worldBox(cells[i], x, y, z, yaw);
            AABB box = new AABB(b[0], b[1], b[2], b[3], b[4], b[5]);
            parts[i].setBoundingBox(box);
            all = all == null ? box : all.minmax(box);
        }
        partBounds = all;
    }
    @Override public void setId(int id) { super.setId(id); if (parts != null) for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1); }
    AABB partBounds() { boundsReads++; return partBounds; }
    public AABB bounds() { return partBounds; }
    @Override public boolean isMultipartEntity() { return true; }
    @Override public PartEntity<?>[] getParts() { return parts; }
}
""",
    "com/yourname/radaraddon/vehicle/ladder/BoardingLadderPart.java": """package com.yourname.radaraddon.vehicle.ladder;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;
public class BoardingLadderPart extends PartEntity<BoardingLadderEntity> {
    public static long boxReads;
    final int index;
    public BoardingLadderPart(BoardingLadderEntity parent, int index) { super(parent); this.index = index; }
    @Override public AABB getBoundingBox() { boxReads++; return super.getBoundingBox(); }
}
""",
    "harness/OtherPart.java": """package harness;
public class OtherPart extends net.minecraftforge.entity.PartEntity<OtherMultipart> {
    public OtherPart(OtherMultipart p) { super(p); }
}
""",
    "harness/OtherMultipart.java": """package harness;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;
/** Another mod's multipart entity (the ender dragon's kind): its parts stay in Forge's table. */
public class OtherMultipart extends net.minecraft.world.entity.Entity {
    final OtherPart[] parts = new OtherPart[3];
    public OtherMultipart(net.minecraft.world.level.Level l, int id, double x, double y, double z) {
        super(l);
        setId(id);
        setBoundingBox(new AABB(x - 1, y, z - 1, x + 1, y + 2, z + 1));
        for (int i = 0; i < 3; i++) { parts[i] = new OtherPart(this); parts[i].setId(id + 1 + i); parts[i].setBoundingBox(new AABB(x + i * 2 - 1, y, z - 1, x + i * 2 + 1, y + 1.5, z + 1)); }
    }
    @Override public boolean isMultipartEntity() { return true; }
    @Override public PartEntity<?>[] getParts() { return parts; }
}
""",
}

HARNESS = r"""
package harness;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;
import com.yourname.radaraddon.vehicle.ladder.*;

public class Main {
    static final int LADDERS = 14;
    /** One world: 14 ladders (12 on a 9-block grid, 2 overlapping), 40 items, another mod's 3-part entity. */
    static List<Entity> build(Level level, boolean withOthers) {
        Random r = new Random(4);
        List<Entity> all = new ArrayList<>();
        for (int k = 0; k < LADDERS; k++) {
            double x = k < 12 ? (k % 4) * 9 : 100 + (k - 12) * 1.5, z = k < 12 ? (k / 4) * 9 : 100 + (k - 12) * 2;
            float yaw = (float) (r.nextDouble() * 360 - 180);
            double h = 1 + r.nextDouble() * 2;
            all.add(new BoardingLadderEntity(level, 1000 + k * 100, x, 64, z, yaw, h));
        }
        for (int i = 0; i < 40; i++) {
            ItemEntity it = new ItemEntity(level);
            double x = r.nextDouble() * 40 - 3, y = 64 + r.nextDouble() * 4, z = r.nextDouble() * 30 - 3;
            it.setId(5000 + i);
            it.setBoundingBox(new AABB(x - .125, y, z - .125, x + .125, y + .25, z + .125));
            if (withOthers) all.add(it);
        }
        if (withOthers) all.add(0, new OtherMultipart(level, 9000, 12, 66, 12));
        for (Entity e : all) track(level, e);
        return all;
    }
    static void track(Level l, Entity e) { if (l instanceof ServerLevel s) s.onTrackingStart(e); else ((ClientLevel) l).onTrackingStart(e); }
    static void untrack(Level l, Entity e) { if (l instanceof ServerLevel s) s.onTrackingEnd(e); else ((ClientLevel) l).onTrackingEnd(e); }
    static Collection<PartEntity<?>> table(Level l) { return l.getPartEntities(); }
    static int ladderPartsInTable(Level l) { int n = 0; for (PartEntity<?> p : table(l)) if (p instanceof BoardingLadderPart) n++; return n; }

    static String ids(List<?> l) { StringBuilder b = new StringBuilder("["); for (int i = 0; i < l.size(); i++) { if (i > 0) b.append(','); b.append(((Entity) l.get(i)).getId()); } return b.append(']').toString(); }

    public static void main(String[] a) {
        StringBuilder o = new StringBuilder("{");
        // ---- 1. a query far from every ladder ----
        long[] cost = new long[4];
        for (int mode = 0; mode < 2; mode++) {
            ServerLevel l = new ServerLevel(mode == 1);
            build(l, false);
            AABB far = new AABB(1000, 64, 1000, 1002, 66, 1002);
            BoardingLadderPart.boxReads = 0; BoardingLadderEntity.boundsReads = 0;
            l.getEntities(null, far, e -> true);
            cost[mode * 2] = BoardingLadderPart.boxReads; cost[mode * 2 + 1] = BoardingLadderEntity.boundsReads;
            BoardingLadderPart.boxReads = 0; BoardingLadderEntity.boundsReads = 0;
            List<Entity> out = new ArrayList<>();
            l.getEntities(EntityTypeTest.forClass(Entity.class), far, e -> true, out, Integer.MAX_VALUE);
            o.append(mode == 0 ? "\"oldTyped\":" : "\"newTyped\":").append(BoardingLadderPart.boxReads).append(',');
            // a query at one ladder (ladder 0, alone on the grid) looks at that ladder's parts only
            BoardingLadderPart.boxReads = 0;
            BoardingLadderEntity ladder0 = null;
            for (Entity e : l.sections) if (e.getId() == 1000) ladder0 = (BoardingLadderEntity) e;
            AABB b0 = ladder0.bounds();
            List<Entity> near = l.getEntities(null, new AABB(b0.minX, b0.minY, b0.minZ, b0.minX + .5, b0.maxY, b0.minZ + .5), e -> true);
            o.append(mode == 0 ? "\"oldNear\":" : "\"newNear\":").append(BoardingLadderPart.boxReads).append(',');
        }
        o.append("\"cost\":[").append(cost[0]).append(',').append(cost[1]).append(',').append(cost[2]).append(',').append(cost[3]).append("],");

        // ---- 2. old (parts in Forge's table) vs new (index), server and client ----
        int cases = 0, diff = 0, orderBad = 0, quirk = 0, typedCases = 0, nonEmpty = 0, partHits = 0, edgeCases = 0;
        List<String> bad = new ArrayList<>();
        for (int side = 0; side < 2; side++) {
            Level oldL = side == 0 ? new ServerLevel(false) : new ClientLevel(false);
            Level newL = side == 0 ? new ServerLevel(true) : new ClientLevel(true);
            List<Entity> oe = build(oldL, true), ne = build(newL, true);
            List<BoardingLadderEntity> nl = new ArrayList<>();
            for (Entity e : ne) if (e instanceof BoardingLadderEntity b) nl.add(b);
            List<PartEntity<?>> nparts = new ArrayList<>();
            for (BoardingLadderEntity b : nl) nparts.addAll(Arrays.asList(b.getParts()));
            Random r = new Random(11 + side);
            for (int q = 0; q < 3000; q++) {
                AABB box;
                int kind = q % 6;
                if (kind == 0) { double x = r.nextDouble() * 120 - 10, y = 60 + r.nextDouble() * 10, z = r.nextDouble() * 120 - 10, s = .05 + r.nextDouble() * 12; box = new AABB(x, y, z, x + s, y + r.nextDouble() * 4, z + s * r.nextDouble()); }
                else if (kind == 1) { box = nparts.get(r.nextInt(nparts.size())).getBoundingBox(); }
                else if (kind == 2) { AABB p = nparts.get(r.nextInt(nparts.size())).getBoundingBox(); double w = .3; int f = r.nextInt(6); edgeCases++;
                    box = f == 0 ? new AABB(p.maxX, p.minY, p.minZ, p.maxX + w, p.maxY, p.maxZ) : f == 1 ? new AABB(p.minX - w, p.minY, p.minZ, p.minX, p.maxY, p.maxZ)
                        : f == 2 ? new AABB(p.minX, p.maxY, p.minZ, p.maxX, p.maxY + w, p.maxZ) : f == 3 ? new AABB(p.minX, p.minY - w, p.minZ, p.maxX, p.minY, p.maxZ)
                        : f == 4 ? new AABB(p.minX, p.minY, p.maxZ, p.maxX, p.maxY, p.maxZ + w) : new AABB(p.minX, p.minY, p.minZ - w, p.maxX, p.maxY, p.minZ); }
                else if (kind == 3) { AABB u = nl.get(r.nextInt(nl.size())).bounds(), v = nl.get(r.nextInt(nl.size())).bounds(); box = u.minmax(v); }
                else if (kind == 4) { AABB u = nl.get(r.nextInt(nl.size())).bounds(); box = new AABB(u.maxX, u.minY, u.minZ, u.maxX + 1, u.maxY, u.maxZ); edgeCases++; }
                else { double x = 500 + r.nextDouble() * 100; box = new AABB(x, 64, x, x + 3, 67, x + 3); }
                int ex = r.nextInt(5), pk = r.nextInt(5), ladderK = r.nextInt(LADDERS);
                int exIdx = ex == 0 ? -1 : ex == 1 ? 1 + r.nextInt(LADDERS) : ex == 2 ? -2 : ex == 3 ? 15 + r.nextInt(40) : 0;
                int exPart = r.nextInt(nparts.size());
                Entity[] exc = new Entity[2];
                for (int w = 0; w < 2; w++) {
                    List<Entity> es = w == 0 ? oe : ne;
                    if (exIdx == -1) exc[w] = null;
                    else if (exIdx == -2) { BoardingLadderEntity b = (BoardingLadderEntity) es.get(1 + exPart / 61); exc[w] = b.getParts()[exPart % 61]; }
                    else exc[w] = es.get(exIdx);
                }
                final int lk = 1000 + ladderK * 100;
                Predicate<Entity> pred = pk == 0 ? e -> true : pk == 1 ? e -> false : pk == 2 ? e -> e.getId() % 2 == 0
                        : pk == 3 ? e -> !(e instanceof BoardingLadderPart p && p.getParent().getId() == lk) : e -> e instanceof PartEntity;
                for (int over = 0; over < 2; over++) {
                    List<Entity> ro, rn;
                    int limit = Integer.MAX_VALUE;
                    if (over == 0) { ro = oldL.getEntities(exc[0], box, pred); rn = newL.getEntities(exc[1], box, pred); }
                    else {
                        int tk = r.nextInt(4), lim = r.nextInt(5);
                        limit = lim == 0 ? Integer.MAX_VALUE : lim == 1 ? 1 : lim == 2 ? 3 : lim == 3 ? 10 : 1 + r.nextInt(30);
                        Class<? extends Entity> c = tk == 0 ? Entity.class : tk == 1 ? BoardingLadderPart.class : tk == 2 ? PartEntity.class : ItemEntity.class;
                        ro = new ArrayList<>(); rn = new ArrayList<>();
                        typed(oldL, c, box, pred, ro, limit); typed(newL, c, box, pred, rn, limit);
                        typedCases++;
                    }
                    cases++;
                    if (!ro.isEmpty()) nonEmpty++;
                    for (Entity e : rn) if (e instanceof BoardingLadderPart) { partHits++; break; }
                    Set<Integer> so = new TreeSet<>(), sn = new TreeSet<>();
                    for (Entity e : ro) so.add(e.getId());
                    for (Entity e : rn) sn.add(e.getId());
                    boolean same = so.equals(sn) && ro.size() == rn.size();
                    if (!same && over == 1 && ro.size() == limit + 1 && rn.size() == limit && ro.subList(0, limit).stream().map(Entity::getId).toList().equals(rn.stream().map(Entity::getId).toList())
                            && ro.get(limit) instanceof BoardingLadderPart) { quirk++; same = true; }
                    if (!same) { diff++; if (bad.size() < 3) bad.add("side" + side + " q" + q + " over" + over + " old" + ids(ro) + " new" + ids(rn)); }
                    boolean seenPart = false;
                    for (Entity e : rn) { if (e instanceof PartEntity) seenPart = true; else if (seenPart) { orderBad++; break; } }
                }
            }
        }
        o.append("\"cases\":").append(cases).append(",\"typedCases\":").append(typedCases).append(",\"nonEmpty\":").append(nonEmpty)
         .append(",\"partHits\":").append(partHits).append(",\"edgeCases\":").append(edgeCases).append(",\"diff\":").append(diff)
         .append(",\"orderBad\":").append(orderBad).append(",\"quirk\":").append(quirk).append(",\"bad\":\"").append(String.join(" | ", bad)).append("\",");

        // ---- 3 + 4. by id, removal, separate stores, unload ----
        ServerLevel s = new ServerLevel(true);
        ClientLevel c = new ClientLevel(true);
        List<Entity> se = build(s, true), ce = build(c, true);
        int found = 0, total = 0;
        for (Entity e : se) if (e instanceof BoardingLadderEntity b) for (PartEntity<?> p : b.getParts()) { total++; Entity g = s.getEntityOrPart(p.getId()); if (g == p && ((BoardingLadderPart) g).getParent() == b) found++; }
        o.append("\"byId\":[").append(found).append(',').append(total).append(',').append(s.getEntityOrPart(9001) == ((OtherMultipart) se.get(0)).getParts()[0]).append(',').append(s.getEntityOrPart(1000) == se.get(1)).append("],");
        o.append("\"tables\":[").append(ladderPartsInTable(s)).append(',').append(ladderPartsInTable(c)).append(',').append(table(s).size()).append(',').append(table(c).size()).append("],");
        ServerLevel os = new ServerLevel(false);
        build(os, true);
        o.append("\"oldTable\":[").append(ladderPartsInTable(os)).append(',').append(os.getEntityOrPart(1001) != null).append("],");
        o.append("\"counts0\":[").append(count(s)).append(',').append(count(c)).append("],");
        // the same ladder tracked twice (re-added) is not doubled
        BoardingLadderEntity l0 = (BoardingLadderEntity) se.get(1);
        track(s, l0);
        o.append("\"retrack\":").append(count(s)).append(',');
        s.sections.remove(l0);
        // the ladder goes on the server: its parts are gone by id and from queries; the client keeps its own
        AABB b0 = l0.bounds();
        untrack(s, l0);
        int gone = 0;
        for (PartEntity<?> p : l0.getParts()) if (s.getEntityOrPart(p.getId()) == null) gone++;
        int still = 0;
        for (Entity e : s.getEntities(null, b0, e -> true)) if (e instanceof BoardingLadderPart p && p.getParent() == l0) still++;
        List<Entity> typedOut = new ArrayList<>();
        s.getEntities(EntityTypeTest.forClass(BoardingLadderPart.class), b0, e -> true, typedOut, Integer.MAX_VALUE);
        for (Entity e : typedOut) if (((BoardingLadderPart) e).getParent() == l0) still++;
        o.append("\"removed\":[").append(gone).append(',').append(still).append(',').append(count(s)).append(',').append(count(c)).append("],");
        // the client changes world (LevelEvent.Unload on the old ClientLevel) and a dimension unloads on the server
        LadderPartIndex.clear(c);
        ClientLevel c2 = new ClientLevel(true);
        String afterClient = count(c) + "," + count(c2) + "," + count(s);
        LadderPartIndex.clear(s);
        int byIdAfter = 0;
        for (Entity e : se) if (e instanceof BoardingLadderEntity b) for (PartEntity<?> p : b.getParts()) if (s.getEntityOrPart(p.getId()) != null) byIdAfter++;
        int qAfter = 0;
        for (Entity e : s.getEntities(null, new AABB(-50, 0, -50, 200, 200, 200), e -> true)) if (e instanceof BoardingLadderPart) qAfter++;
        o.append("\"unload\":[").append(afterClient).append(',').append(count(s)).append(',').append(byIdAfter).append(',').append(qAfter).append("]");
        System.out.println(o.append('}'));
    }

    static String count(Level l) { return "\"" + LadderPartIndex.ladderCount(l) + "/" + LadderPartIndex.partCount(l) + "\""; }

    @SuppressWarnings("unchecked")
    static void typed(Level l, Class<? extends Entity> c, AABB box, Predicate<Entity> pred, List<Entity> out, int limit) {
        l.getEntities((EntityTypeTest<Entity, Entity>) (EntityTypeTest<?, ?>) EntityTypeTest.forClass(c), box, pred, out, limit);
    }
}
"""

NEW_HOOKS = {
    "/*IMPL*/": "implements com.yourname.radaraddon.vehicle.ladder.LadderPartLevel",
    "/*FIELD*/": "private final com.yourname.radaraddon.vehicle.ladder.LadderPartStore radaraddon$ladders = new com.yourname.radaraddon.vehicle.ladder.LadderPartStore();\n"
                 "    public com.yourname.radaraddon.vehicle.ladder.LadderPartStore radaraddon$ladderParts() { return radaraddon$ladders; }",
    "/*COLLECT*/": "if (indexed) com.yourname.radaraddon.vehicle.ladder.LadderPartIndex.collect(this, except, box, pred, list);",
    "/*COLLECT_TYPED*/": "if (indexed) com.yourname.radaraddon.vehicle.ladder.LadderPartIndex.collectTyped(this, test, box, pred, out, limit);",
    "/*START*/e.isMultipartEntity()": "(indexed ? com.yourname.radaraddon.vehicle.ladder.LadderPartIndex.trackStart(e) : e.isMultipartEntity())",
    "/*END*/e.isMultipartEntity()": "(indexed ? com.yourname.radaraddon.vehicle.ladder.LadderPartIndex.trackEnd(e) : e.isMultipartEntity())",
    "/*BYID*/": "if (found == null && indexed) found = com.yourname.radaraddon.vehicle.ladder.LadderPartIndex.part(this, id);",
}
# The old tree has no index: the stand-ins are plain Forge, and the harness's count() reads nothing.
OLD_COUNT = 'static String count(Level l) { return "\\"0/0\\""; }'


def run_harness(new_code):
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="ladder-idx-") as d:
        root = Path(d)
        files = []
        for rel, text in STUBS.items():
            for k, v in NEW_HOOKS.items():
                text = text.replace(k, v if new_code else ("e.isMultipartEntity()" if k.endswith("isMultipartEntity()") else ""))
            p = root / "src" / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text, encoding="utf-8")
            files.append(str(p))
        h = HARNESS
        if not new_code:
            h = h.replace("import com.yourname.radaraddon.vehicle.ladder.*;", "import com.yourname.radaraddon.vehicle.ladder.BoardingLadderEntity;\nimport com.yourname.radaraddon.vehicle.ladder.BoardingLadderPart;")
            h = re.sub(r"static String count\(Level l\) \{[^\n]*\}", lambda m: OLD_COUNT, h)
            h = h.replace("LadderPartIndex.clear(c);", "").replace("LadderPartIndex.clear(s);", "")
        hp = root / "src/harness/Main.java"
        hp.write_text(h, encoding="utf-8")
        files.append(str(hp))
        real = ["BoardingLadderGeometry.java"] + (["LadderPartIndex.java", "LadderPartStore.java", "LadderPartLevel.java"] if new_code else [])
        files += [str(PKG / f) for f in real]
        out = root / "out"
        subprocess.run([javac, "-encoding", "UTF-8", "-nowarn", "-d", str(out)] + files, check=True)
        res = subprocess.run([java, "-cp", str(out), "harness.Main"], check=True, capture_output=True, text=True)
        return json.loads(res.stdout)


def main():
    new_code = (PKG / "LadderPartIndex.java").is_file()
    print("tree:", REPO, "(LadderPartIndex present)" if new_code else "(no LadderPartIndex: old code)")
    out = run_harness(new_code)

    # ---- 1. regression: a far query ----
    c = out["cost"]
    print("far query: Forge table %d ladder-part box tests; with the index %d part tests + %d ladder boxes" % (c[0], c[2], c[3]))
    check(c[0] == 854, "old: a query far from all 14 ladders tests every ladder part (%d = 14 x 61)" % c[0])
    check(c[2] == 0 and c[3] <= 14, "new: the far query tests no ladder part (%d) and only the 14 ladder boxes (%d <= 14)" % (c[2], c[3]))
    check(out["newTyped"] == 0 and out["oldTyped"] == 854, "typed overload too: %d -> %d ladder parts tested far away" % (out["oldTyped"], out["newTyped"]))
    check(out["newNear"] <= 61 and out["oldNear"] == 854, "a query at one lone ladder tests its own 61 parts, not 854 (%d -> %d)" % (out["oldNear"], out["newNear"]))

    # ---- 2. equivalence ----
    check(out["cases"] == 12000 and out["typedCases"] == 6000 and out["nonEmpty"] > 3000 and out["partHits"] > 1500 and out["edgeCases"] > 1500,
          "query mix: %d queries (%d typed), %d non-empty, %d with ladder parts, %d touching an edge" % (out["cases"], out["typedCases"], out["nonEmpty"], out["partHits"], out["edgeCases"]))
    check(out["diff"] == 0, "both overloads, server and client: same set as Forge's table walk (except/predicate/EntityTypeTest/limit) " + out["bad"])
    check(out["orderBad"] == 0, "parts come after the section entities, at the end of the list as in Forge's loop")
    print("  (limit: %d typed queries where Forge's loop runs one ladder part past a limit the section query already filled; the index stops at the limit)" % out["quirk"])

    # ---- 3. interaction by id ----
    f, t, other, ladder = out["byId"]
    check(f == t == 854, "server: every ladder part by id (getEntityOrPart) is that part, parent = its ladder (%d/%d)" % (f, t))
    check(other is True and ladder is True, "other mods' parts and the ladder itself still resolve by id as before")
    gone, still, srv, cli = out["removed"]
    check(gone == 61 and still == 0, "ladder removed: its 61 part ids no longer resolve (%d) and no query returns them (%d)" % (gone, still))
    check(out["oldTable"] == [854, True], "old: all 854 ladder parts sat in dragonParts (%s)" % out["oldTable"])

    # ---- 4. registry ----
    ts, tc, ns, nc = out["tables"]
    check(ts == 0 and tc == 0 and ns == 3 and nc == 3, "no ladder part in dragonParts / partEntities; another mod's 3 parts still there (%s)" % out["tables"])
    check(out["counts0"] == ["14/854", "14/854"] and out["retrack"] == "14/854", "server and client each index 14 ladders / 854 parts; tracking again does not double (%s, %s)" % (out["counts0"], out["retrack"]))
    check(srv == "13/793" and cli == "14/854", "a ladder leaving the server leaves the client's store alone (%s / %s)" % (srv, cli))
    u = out["unload"]
    check(u[0] == "0/0" and u[1] == "0/0" and u[2] == "13/793", "client world change: the old ClientLevel's store is empty, the new one starts empty, the server untouched (%s)" % u[:3])
    check(u[3] == "0/0" and u[4] == 0 and u[5] == 0, "dimension unload on the server: store empty, no part by id, none in queries (%s)" % u[3:])

    # ---- 5. source contract ----
    if not new_code:
        check(False, "LadderPartIndex and its mixins exist")
        print("FAILED: %d" % len(FAILS))
        sys.exit(1)
    strip = lambda s: re.sub(r"/\*.*?\*/|//[^\n]*", "", s, flags=re.S)
    mx = SRC / "mixin"
    lvl = (mx / "MixinLevelLadderParts.java").read_text(encoding="utf-8")
    srv_by_id = (mx / "MixinServerLevelLadderParts.java").read_text(encoding="utf-8")
    scb = (mx / "MixinServerLevelCallbacksLadderParts.java").read_text(encoding="utf-8")
    ccb = (mx / "client/MixinClientLevelCallbacksLadderParts.java").read_text(encoding="utf-8")
    cfg = json.loads((REPO / "src/main/resources/mixins.radaraddon.json").read_text(encoding="utf-8"))
    check(all(n in cfg["mixins"] for n in ("MixinLevelLadderParts", "MixinServerLevelLadderParts", "MixinServerLevelCallbacksLadderParts"))
          and "client.MixinClientLevelCallbacksLadderParts" in cfg["client"] and "client.MixinClientLevelCallbacksLadderParts" not in cfg["mixins"],
          "mixin config: Level / ServerLevel / ServerLevel$EntityCallbacks common, ClientLevel$EntityCallbacks in the client section")
    E, A, P = "Lnet/minecraft/world/entity/Entity;", "Lnet/minecraft/world/phys/AABB;", "Ljava/util/function/Predicate;"
    d1 = "(%s%s%s)Ljava/util/List;" % (E, A, P)
    d2 = "(Lnet/minecraft/world/level/entity/EntityTypeTest;%s%sLjava/util/List;I)V" % (A, P)
    check("@Mixin(Level.class)" in lvl and "implements LadderPartLevel" in lvl and ('"getEntities%s"' % d1) in lvl and ('"m_6249_%s"' % d1) in lvl
          and ('"getEntities%s"' % d2) in lvl and ('"m_260826_%s"' % d2) in lvl and strip(lvl).count("require = 1") == 2
          and re.search(r'm_6249_[^)]*\)[^@]*?at = @At\("RETURN"\)', lvl, re.S) and re.search(r'm_260826_[^@]*?at = @At\("TAIL"\)', lvl, re.S)
          and "LadderPartIndex.collect((Level) (Object) this, except, box, predicate, cir.getReturnValue())" in lvl
          and "LadderPartIndex.collectTyped((Level) (Object) this, test, box, predicate, out, limit)" in lvl,
          "Level mixin: both getEntities overloads (official + SRG m_6249_ / m_260826_) call the index at their end, required")
    check("@Mixin(ServerLevel.class)" in srv_by_id and '"m_143317_(I)Lnet/minecraft/world/entity/Entity;"' in srv_by_id and '"getEntityOrPart(I)Lnet/minecraft/world/entity/Entity;"' in srv_by_id
          and "cancellable = true" in srv_by_id and "if (cir.getReturnValue() != null) return;" in srv_by_id and "LadderPartIndex.part(" in srv_by_id,
          "ServerLevel.getEntityOrPart (m_143317_): only when vanilla finds nothing, the index's part")
    for name, src, tgt in (("server", scb, "net.minecraft.server.level.ServerLevel$EntityCallbacks"), ("client", ccb, "net.minecraft.client.multiplayer.ClientLevel$EntityCallbacks")):
        check(('@Mixin(targets = "%s")' % tgt) in src and src.count('target = "Lnet/minecraft/world/entity/Entity;isMultipartEntity()Z"') == 2
              and '"onTrackingStart(Lnet/minecraft/world/entity/Entity;)V", "m_141985_(Lnet/minecraft/world/entity/Entity;)V"' in src
              and '"onTrackingEnd(Lnet/minecraft/world/entity/Entity;)V", "m_141981_(Lnet/minecraft/world/entity/Entity;)V"' in src
              and "return LadderPartIndex.trackStart(entity);" in src and "return LadderPartIndex.trackEnd(entity);" in src and "@Redirect" in src
              and "WrapWithCondition" not in src and "mixinextras" not in src.lower(),
              name + " tracking callbacks (m_141985_ / m_141981_): isMultipartEntity redirected to trackStart / trackEnd (@Redirect, no MixinExtras)")
    idx = strip((PKG / "LadderPartIndex.java").read_text(encoding="utf-8"))
    store = strip((PKG / "LadderPartStore.java").read_text(encoding="utf-8"))
    check(not re.search(r"static[^;(]*(Map|List|Set|Level)\b[^;(]*[=;]", idx + store) and "WeakHashMap" not in idx,
          "no static table of Levels or ladders: each store is a field of its Level")
    check("->" not in idx + store and not re.search(r"new [\w.<>]+\([^)]*\)\s*\{", idx + store), "LadderPartIndex / LadderPartStore: no lambdas or anonymous classes (query path)")
    check("catch" not in idx, "no swallowed exceptions in the index")
    ev = (PKG / "LadderPartIndexEvents.java").read_text(encoding="utf-8")
    check('@Mod.EventBusSubscriber(modid = "radaraddon")' in ev and "LevelEvent.Unload" in ev and "ServerStoppedEvent" in ev
          and ev.count("LadderPartIndex.clear(level)") == 2 and "getAllLevels()" in ev,
          "LevelEvent.Unload (dimension unload, client world change / disconnect) and server stop clear the stores")
    ent = (PKG / "BoardingLadderEntity.java").read_text(encoding="utf-8")
    pp = strip(ent[ent.index("void placeParts(boolean carry)"):ent.index("private void carry(")])
    check("all = all == null ? box : all.minmax(box);" in pp and "partBounds = all;" in pp and "AABB partBounds() { return partBounds; }" in ent,
          "the ladder keeps the union of its cells, refreshed every placeParts (both sides, every tick)")
    part = (PKG / "BoardingLadderPart.java").read_text(encoding="utf-8")
    check("getParent().interactPart(this, player, hand)" in part and "getParent().hurtPart(source)" in part,
          "a part found by id passes right-click and attack to its ladder")
    # SRG names against MCPConfig when a Gradle cache has it (as test_seat_touch_box)
    tc = Path(os.environ.get("MCP_TSRG") or "/root/.gradle/caches/forge_gradle/mcp_repo/de/oceanlabs/mcp/mcp_config/1.20.1-20230612.114412/joined/rename/config/joined.tsrg")
    if tc.exists():
        t = tc.read_text(encoding="utf-8")
        check(all(re.search(r"\t\S+ \S+ %s\b" % s, t) for s in ("m_6249_", "m_260826_", "m_143317_", "m_141985_", "m_141981_")), "mappings: SRG names present in MCPConfig")
    else:
        print("SKIP mappings check (no local Gradle cache; names taken from MCPConfig 1.20.1-20230612.114412 + Mojang mappings)")
    print("ALL PASS" if not FAILS else "FAILED: %d" % len(FAILS))
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()
