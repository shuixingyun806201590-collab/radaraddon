package com.yourname.radaraddon.dhground.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Local-player render-event observations during manual traces by default. No GL changes, chunk loads or entity modifications. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class DhGroundSeatedPlayerAudit {
    private static final boolean ENABLED=Boolean.parseBoolean(System.getProperty("radar.farmesh.trace.seatedPlayer", "true"));
    private static boolean active,seen,window,complete,ambiguous,loadedAtStart,cameraLoadedAtStart;
    private static LocalPlayer player;
    private static ClientLevel world;
    private static int side,pre,post,cancelled;
    // columns: complete windows, no Pre, Pre without Post, Post observed, canceled Pre observed, entity lookup mismatch
    private static final long[][] counts=new long[2][6];
    // Only observe already loaded chunks. Stable loaded / unloaded / transitioned, then noPre within each group.
    private static final long[][] chunkWindows=new long[2][6];
    private static final long[][] cameraWindows=new long[2][6];
    private static long incomplete,origin,windowAt;
    // Keep bounded timestamps for correlation with the frame CSV; no identity or position data.
    private static final int EXAMPLES=32;
    private static final long[][] missingAt=new long[2][EXAMPLES];
    private static final int[] missingN=new int[2];
    private DhGroundSeatedPlayerAudit() {}
    static void start(long traceOrigin) {
        if(!ENABLED) return;
        for(long[] c:counts) java.util.Arrays.fill(c,0);
        for(long[] c:chunkWindows) java.util.Arrays.fill(c,0);
        for(long[] c:cameraWindows) java.util.Arrays.fill(c,0);
        incomplete=0;
        origin=traceOrigin;
        java.util.Arrays.fill(missingN,0);
        reset();
        active=true;
    }
    static void stop() { active=false; reset(); }
    private static void reset() {
        seen=window=complete=ambiguous=false;
        player=null;
        world=null;
        pre=post=cancelled=0;
    }
    @SubscribeEvent
    public static void renderTick(TickEvent.RenderTickEvent e) {
        if(!active) return;
        if(e.phase==TickEvent.Phase.START) { reset(); return; }
        if(e.phase!=TickEvent.Phase.END || !seen) return;
        Minecraft mc=Minecraft.getInstance();
        if(ambiguous || !complete || mc.player!=player || mc.level==null || mc.level!=world || !player.isPassenger()
                || mc.getCameraEntity()!=player || mc.options.getCameraType().isFirstPerson() || mc.isPaused()
                || (mc.options.getCameraType()==CameraType.THIRD_PERSON_FRONT?1:0)!=side) {
            incomplete++;
            reset();
            return;
        }
        long[] c=counts[side];
        c[0]++;
        boolean loadedAtEnd=world.hasChunk(player.getBlockX() >> 4,player.getBlockZ() >> 4);
        recordChunk(chunkWindows[side],loadedAtStart,loadedAtEnd,pre==0);
        recordChunk(cameraWindows[side],cameraLoadedAtStart,cameraLoaded(mc,world),pre==0);
        if(pre==0) {
            c[1]++;
            if(missingN[side]<EXAMPLES) missingAt[side][missingN[side]++]=windowAt-origin;
        }
        if(pre>0 && post==0) c[2]++;
        if(post>0) c[3]++;
        if(cancelled>0) c[4]++;
        if(mc.level.getEntity(player.getId())!=player) c[5]++;
        reset();
    }
    private static boolean cameraLoaded(Minecraft mc,ClientLevel world) {
        var pos=mc.gameRenderer.getMainCamera().getPosition();
        return world.hasChunk((int)Math.floor(pos.x/16.0),(int)Math.floor(pos.z/16.0));
    }
    private static void recordChunk(long[] c,boolean start,boolean end,boolean noPre) {
        int group=start==end?(end?0:1):2;
        c[group]++;
        if(noPre) c[group+3]++;
    }
    @SubscribeEvent
    public static void stage(RenderLevelStageEvent e) {
        if(!active) return;
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_SKY && e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if(DhGroundMeshAfterPack.shadowPass()) return;
        if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_SKY) {
            if(seen) { ambiguous=true; window=false; return; }
            Minecraft mc=Minecraft.getInstance();
            if(mc.level==null || mc.player==null || !mc.player.isPassenger() || mc.isPaused()
                    || mc.getCameraEntity()!=mc.player || mc.options.getCameraType().isFirstPerson()) return;
            player=mc.player;
            world=mc.level;
            loadedAtStart=world.hasChunk(player.getBlockX() >> 4,player.getBlockZ() >> 4);
            cameraLoadedAtStart=cameraLoaded(mc,world);
            side=mc.options.getCameraType()==CameraType.THIRD_PERSON_FRONT?1:0;
            windowAt=System.nanoTime();
            seen=window=true;
        } else if(e.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL && window) {
            window=false;
            complete=true;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void pre(RenderPlayerEvent.Pre e) {
        if(active && window && e.getEntity()==player && !DhGroundMeshAfterPack.shadowPass()) {
            pre++;
            if(e.isCanceled()) cancelled++;
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void post(RenderPlayerEvent.Post e) {
        if(active && window && e.getEntity()==player && !DhGroundMeshAfterPack.shadowPass()) post++;
    }
    static String report() {
        if(!ENABLED) return "";
        StringBuilder b=new StringBuilder("\n== Local seated third-person render observations ==\n");
        for(int i=0;i<2;i++) {
            long[] c=counts[i];
            b.append(i==0?"back":"front").append(": complete=").append(c[0])
                .append(" noPre=").append(c[1]).append(" preNoPost=").append(c[2])
                .append(" postObserved=").append(c[3]).append(" canceledPreObserved=").append(c[4])
                .append(" entityLookupMismatch=").append(c[5]).append('\n');
            long[] w=chunkWindows[i];
            b.append("  stored player chunk endpoints loaded/unloaded/changed: ").append(w[0]).append('/').append(w[1]).append('/').append(w[2])
                .append("; noPre: ").append(w[3]).append('/').append(w[4]).append('/').append(w[5]).append('\n');
            w=cameraWindows[i];
            b.append("  camera chunk endpoints loaded/unloaded/changed: ").append(w[0]).append('/').append(w[1]).append('/').append(w[2])
                .append("; noPre: ").append(w[3]).append('/').append(w[4]).append('/').append(w[5]).append('\n');
            b.append("  first ").append(missingN[i]).append(" noPre window times (seconds from trace start):");
            for(int j=0;j<missingN[i];j++) b.append(' ').append(String.format(java.util.Locale.ROOT,"%.3f",missingAt[i][j]/1e9));
            b.append('\n');
        }
        return b.append("Incomplete/ambiguous windows: ").append(incomplete)
            .append("; counts are event observations, not proof of pixels or final cancellation. Chunk observations are endpoint lookups only, not continuous tracking. Stored player coordinates may be shipyard coordinates; camera position is not necessarily the seat position.\n").toString();
    }
}
