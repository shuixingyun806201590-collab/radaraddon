package com.yourname.radaraddon.client.vsr;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vsr.ShipRenderHealPlan;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * VSR-1 client side. Symptom: after an AI ship spawns one shipyard chunk stays invisible; F3+A does not help,
 * rejoining does. 1 s / 3 s / 10 s after a ship first appears the client re-marks the non-empty sections of the
 * ship's VS active chunks dirty (Embeddium: missing render sections are recreated through its own load path);
 * at 20 s / 40 s it only re-checks. Active chunks the client does not hold are counted (missingChunks=) and
 * covered by the server resend ({@code ShipChunkResendServer}); queued sections are counted (pending=) and moved
 * by the rebuild-order backport. Marks only, rebuilds run on the renderer's workers. No network change.
 * Top-level client class (tick handler); VS access goes through {@link VsPhysics}.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class ShipRenderHealClient {
    /** Ship-list poll period (ticks); the VS ship index is cached, this only diffs ids. */
    static final int POLL_TICKS = 10;
    /** Heal log lines per minute. */
    static final int LOG_PER_MINUTE = 40;
    public static final int PASS_MANUAL = 0;

    private static final java.util.ArrayDeque<Pass> QUEUE = new java.util.ArrayDeque<>();
    private static final ShipRenderHealPlan PLAN = new ShipRenderHealPlan();
    private static final long[] IDS = new long[ShipRenderHealPlan.MAX_TRACKED];
    private static final long[] DUE_IDS = new long[ShipRenderHealPlan.MAX_SHIPS_PER_TICK];
    private static final long[] SINGLE_ID = new long[1];
    private static final int[] DUE_STEPS = new int[ShipRenderHealPlan.MAX_SHIPS_PER_TICK];

    private static ClientLevel lastLevel;
    private static int verifyCursor;
    private static long tick;
    private static long logWindowStart;
    private static int logInWindow;
    private static boolean warned;

    private ShipRenderHealClient() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        try {
            tickInner();
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                RadarAddonLog.warn("[VSR] ship render heal tick failed (logged once)", t);
            }
        }
    }

    private static void tickInner() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            if (lastLevel != null) { QUEUE.clear(); PLAN.reset(); lastLevel = null; }
            return;
        }
        if (level != lastLevel) {
            QUEUE.clear(); PLAN.reset();
            lastLevel = level;
            tick = 0; verifyCursor=0;
        }
        tick++;
        if (!ShipRenderHealConfig.get(ShipRenderHealConfig.AUTO_HEAL, true) || !VsPhysics.isLiveLevel(level)) {
            QUEUE.clear();
            return;
        }
        if (tick % POLL_TICKS == 0) {
            List<Object> ships = VsPhysics.allShips(level);
            int n = 0;
            for (Object ship : ships) {
                if (n >= IDS.length) break;
                if (VsPhysics.knownElsewhere(level, ship)) continue;
                long id = VsPhysics.shipId(ship);
                if (id != 0L) IDS[n++] = id;
            }
            PLAN.observe(tick, IDS, n);
            if(tick%60==0 && QUEUE.isEmpty() && mc.player!=null && EmbeddiumSectionProbe.available()){
                Vec3 p=mc.player.position();
                for(int k=0;k<Math.min(16,ships.size());k++){
                    Object ship=ships.get(Math.floorMod(verifyCursor++,ships.size()));
                    if(VsPhysics.knownElsewhere(level,ship))continue;
                    AABB box=VsPhysics.worldBounds(ship);
                    if(box==null || Math.max(box.getXsize(),box.getZsize())<16 ||
                        !ShipRenderHealPlan.withinRadius(p.x,p.y,p.z,box.minX,box.minY,box.minZ,box.maxX,box.maxY,box.maxZ,128))continue;
                    long id=VsPhysics.shipId(ship);
                    if(id!=0L){QUEUE.addLast(new Pass(ship,id,5));break;}
                }
            }
        }
        // PLAN leaves work beyond the length of the supplied array due for the next tick.
        long[] ids = com.yourname.radaraddon.world.FlightFramePressure.local() > 0 ? SINGLE_ID : DUE_IDS;
        int due = QUEUE.size()+ids.length<=8 ? PLAN.due(tick, ids, DUE_STEPS) : 0;
        if (due==0 && QUEUE.isEmpty()) return;
        long start=System.nanoTime();
        List<Object> ships = VsPhysics.allShips(level);
        for (int i=0;i<due;i++) {
            Object ship=find(ships,ids[i]);
            if (ship==null) continue;
            // Finish the current snapshot before revisiting its first chunks.
            boolean queued=false;
            for (Pass other:QUEUE) {
                if (other.ship==ship &&
                        ShipRenderHealPlan.isVerify(other.step)==ShipRenderHealPlan.isVerify(DUE_STEPS[i])) {
                    if (other.chunks!=null) other.repeat=DUE_STEPS[i];
                    queued=true;
                    break;
                }
            }
            if (!queued) QUEUE.addLast(new Pass(ship,ids[i],DUE_STEPS[i]));
        }
        boolean hot=ids==SINGLE_ID;
        int left=hot?4:8, scans=hot?48:96;
        long budget=hot?350_000L:800_000L;
        // Give each pass a turn. A stale ID must never redraw its replacement's yard.
        for (int n=QUEUE.size();n>0 && left>0 && scans>0;n--) {
            Pass pass=QUEUE.removeFirst();
            if (find(ships,pass.id)!=pass.ship || VsPhysics.knownElsewhere(level,pass.ship)) continue;
            if (pass.chunks==null) pass.chunks=shipChunks(pass.ship);
            if (pass.chunks==null) continue;
            int before=pass.marked, checked=pass.visits;
            if (pass.advance(level,start,budget,left,scans)) {
                if (pass.repeat>=0) QUEUE.addLast(new Pass(pass.ship,pass.id,pass.repeat));
                ShipRenderHealResult h=pass.result();
                if (h.sections()>0 || h.recreatedChunks()>0 || h.pending()>0 || h.missingChunks()>0)
                    log(pass.id,h,pass.step+1);
            } else QUEUE.addLast(pass);
            left-=pass.marked-before;
            scans-=pass.visits-checked;
            if (System.nanoTime()-start>=budget) break;
        }
    }

    private static Object find(List<Object> ships, long id) {
        for (Object ship : ships) {
            if (VsPhysics.shipId(ship) == id) return ship;
        }
        return null;
    }

    /**
     * Marks the non-empty sections of the ship's client-loaded active chunks dirty (verifyOnly: only sections
     * Embeddium reports missing or meshed empty). Both passes also retire stale geometry over confirmed air.
     * Active chunks absent on the client are counted, not healable
     * here (the server resend in {@code ShipChunkResendServer} covers them). Returns null when the ship's chunks
     * are unknown.
     */
    static ShipRenderHealResult heal(ClientLevel level, Object ship, boolean verifyOnly) {
        Pass pass=new Pass(ship,VsPhysics.shipId(ship),verifyOnly?ShipRenderHealPlan.HEAL_STEPS:0);
        pass.chunks=shipChunks(ship);
        if (pass.chunks==null) return null;
        pass.scanLimit=ShipRenderHealPlan.MAX_SECTIONS_PER_SHIP;
        pass.advance(level,System.nanoTime(),Long.MAX_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE);
        return pass.result();
    }

    private static final class Pass {
        final Object ship;
        final long id;
        final int step;
        long[] chunks;
        // Automatic scans are bounded per tick. Large ships can reach the tail of the snapshot.
        int repeat=-1, scanLimit=Integer.MAX_VALUE;
        int index, offset, marked, recreated, pending, missingChunks, scanned, visits;
        boolean chunkRepaired;
        Pass(Object ship,long id,int step) { this.ship=ship; this.id=id; this.step=step; }
        ShipRenderHealResult result() {
            return new ShipRenderHealResult(marked,recreated,pending,missingChunks,scanned);
        }
        void nextChunk() { index++; offset=0; chunkRepaired=false; }

        boolean advance(ClientLevel level,long start,long budget,int marks,int checks) {
            LevelRenderer renderer=Minecraft.getInstance().levelRenderer;
            boolean probe=EmbeddiumSectionProbe.available();
            boolean repair=probe && ShipRenderHealConfig.get(ShipRenderHealConfig.REPAIR_MISSING,true);
            boolean verifyOnly=ShipRenderHealPlan.isVerify(step);
            int begin=visits;
            while (index<chunks.length && scanned<scanLimit) {
                if (visits!=begin && System.nanoTime()-start>=budget) return false;
                long key=chunks[index];
                int cx=ChunkPos.getX(key), cz=ChunkPos.getZ(key);
                LevelChunk chunk=level.getChunkSource().getChunk(cx,cz,false);
                if (chunk==null || chunk instanceof EmptyLevelChunk || chunk.getPos().toLong()!=key
                        || chunk.getSections().length!=level.getSectionsCount()) {
                    missingChunks++;
                    nextChunk();
                    visits++;
                    if (--checks==0) return false;
                    continue;
                }
                while (level.getMinSection()+offset<level.getMaxSection()) {
                    if (scanned>=scanLimit) return true;
                    if (marks<=0 || checks<=0 || (visits!=begin && System.nanoTime()-start>=budget)) return false;
                    int sy=level.getMinSection()+offset++;
                    scanned++;
                    visits++;
                    checks--;
                    LevelChunkSection section=chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    if (section==null) continue;
                    if (section.hasOnlyAir()) {
                        if (!probe || !EmbeddiumSectionProbe.staleGeometry(level,cx,sy,cz)
                                || !VsPhysics.inChunkClaim(ship,cx,cz)) continue;
                    } else {
                        int state=probe ? EmbeddiumSectionProbe.state(level,cx,sy,cz) : EmbeddiumSectionProbe.UNKNOWN;
                        if (state==EmbeddiumSectionProbe.PENDING) pending++;
                        if (!ShipRenderHealPlan.shouldMark(verifyOnly,state)) continue;
                        if (ShipRenderHealPlan.isMissing(state) && repair && !chunkRepaired) {
                            chunkRepaired=true;
                            if (EmbeddiumSectionProbe.ensureChunkSections(level,cx,cz)) recreated++;
                        }
                    }
                    renderer.setSectionDirty(cx,sy,cz);
                    marked++;
                    marks--;
                }
                nextChunk();
                if (checks<=0 || marks<=0) break;
            }
            return index>=chunks.length || scanned>=scanLimit;
        }
    }

    /**
     * The ship's VS active chunks; when VS does not expose them, the chunk box of its shipyard AABB (on the client
     * that AABB is frozen at creation, so this fallback can miss later growth). Null when neither is known.
     */
    static long[] shipChunks(Object ship) {
        long[] active = VsPhysics.activeChunks(ship);
        if (active.length > 64) return active;
        AABB yard = VsPhysics.localBounds(ship);
        if (yard == null) return active;
        int x0 = (int) Math.floor(yard.minX) >> 4, x1 = (int) Math.floor(yard.maxX) >> 4;
        int z0 = (int) Math.floor(yard.minZ) >> 4, z1 = (int) Math.floor(yard.maxZ) >> 4;
        long count = (long) (x1 - x0 + 1) * (z1 - z0 + 1);
        if(active.length>0){
            if(count<=0 || count>64)return active;
            java.util.Set<Long> all=new java.util.LinkedHashSet<>();
            for(long key:active)all.add(key);
            for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)
                if(VsPhysics.inChunkClaim(ship,x,z))all.add(ChunkPos.asLong(x,z));
            return all.stream().mapToLong(Long::longValue).toArray();
        }
        if (x1 < x0 || z1 < z0 || count > ShipRenderHealPlan.MAX_CHUNKS_PER_SHIP * 4L) return null;
        long[] out = new long[(int) count];
        int n = 0;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) out[n++] = ChunkPos.asLong(x, z);
        }
        return out;
    }

    /** Manual redraw: every ship whose world box is within {@code radius} blocks of the player. */
    public static int[] redrawNear(double radius) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || !VsPhysics.isLiveLevel(level)) return new int[]{0, 0};
        Vec3 p = mc.player.position();
        int shipCount = 0, sections = 0;
        for (Object ship : VsPhysics.allShips(level)) {
            if (VsPhysics.knownElsewhere(level, ship)) continue;
            AABB box = VsPhysics.worldBounds(ship);
            if (box == null) {
                Vec3 c = VsPhysics.worldPos(ship);
                if (c == null) continue;
                box = new AABB(c, c);
            }
            if (!ShipRenderHealPlan.withinRadius(p.x, p.y, p.z, box.minX, box.minY, box.minZ,
                    box.maxX, box.maxY, box.maxZ, radius)) continue;
            ShipRenderHealResult h = heal(level, ship, false);
            if (h == null) continue;
            shipCount++;
            sections += h.sections();
            log(VsPhysics.shipId(ship), h, PASS_MANUAL);
        }
        return new int[]{shipCount, sections};
    }

    private static void log(long id, ShipRenderHealResult h, int pass) {
        if (!ShipRenderHealConfig.get(ShipRenderHealConfig.LOG_HEALS, true)) return;
        if (tick - logWindowStart >= 1200 || tick < logWindowStart) { logWindowStart = tick; logInWindow = 0; }
        if (logInWindow >= LOG_PER_MINUTE) return;
        logInWindow++;
        RadarAddonLog.info("[VSR] heal ship " + id + " sections=" + h.sections() + " pass=" + pass
                + (h.recreatedChunks() > 0 ? " recreatedChunks=" + h.recreatedChunks() : "")
                + (h.pending() > 0 ? " pending=" + h.pending() : "")
                + (h.missingChunks() > 0 ? " missingChunks=" + h.missingChunks() : "")
                + " scanned=" + h.scanned());
    }
}
