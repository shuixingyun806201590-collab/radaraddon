package com.yourname.radaraddon.client.director;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.director.DirectorAnchor;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** No network coordinate channel. Only the integrated host may move its own spectator. */
final class DirectorAnchorClient {
    private DirectorAnchorClient() {}
    private static DirectorAnchor lease;
    private static ClientLevel level;
    private static Vec3 fixed;
    private static int radius=DirectorAnchor.DEFAULT_RADIUS, idle;
    private static boolean disabled;
    private static long since;
    private static int settle;

    static String status() {
        return "，保活 "+DirectorAnchor.activeChunks()+" 张实体票，完整加载范围 "+
                (lease==null?0:lease.coverage())+"/121 区块"+(fixed==null?"":"（固定中心）");
    }

    static String set(int requested) {
        var mc=Minecraft.getInstance();
        if(mc.player==null || !mc.hasSingleplayerServer()) return "仅单机本地世界支持临时保活";
        var point=mc.player.position();
        if(VsPhysics.clientShipyard(mc.level,point)) return "请在世界坐标设置中心";
        int r=DirectorAnchor.clamp(requested);
        disabled=false;
        fixed=point; radius=r; idle=0;
        request(point,DirectorClient.ownsCamera());
        return (r==requested?"":"半径已收缩到安全范围 2–5，")+"战场中心 "+BlockPos.containing(point).toShortString()
                +"，半径 "+r+"，最多 "+((2*r+1)*(2*r+1))+" 区块。闲置 5 分钟自动清除";
    }

    static String clear() {
        release("clear");
        disabled=true;
        return "已请求释放保活并还原旁观者，本次任务不再自动开启";
    }

    static String failure() { return lease==null ? null : lease.failure(); }

    static void release() { release("client"); }

    static void release(String reason) {
        var old=lease;
        lease=null; level=null; fixed=null; disabled=false;
        radius=DirectorAnchor.DEFAULT_RADIUS; idle=settle=0; since=0;
        if(old!=null) old.close(reason);
    }

    static void begin() {
        disabled=false;
        idle=0;
        if(!Minecraft.getInstance().hasSingleplayerServer()) {
            disabled=true;
            DirectorClient.tell("多人服沿用现有权限，未开启本地保活或旁观跟随");
        }
    }

    private static boolean request(Vec3 point,boolean follow) {
        if(disabled) return true;
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.getSingleplayerServer()==null || lease!=null && mc.level!=level)
            throw new IllegalStateException("保活世界已变化");
        if(lease==null) {
            var next=new DirectorAnchor(mc.getSingleplayerServer(),mc.player.getUUID(),mc.level.dimension());
            next.focus(point,radius,follow);
            lease=next; level=mc.level;
            next.start();
            return false;
        }
        return lease.focus(point,radius,follow);
    }

    static void record(Vec3 worldPosition) {
        request(fixed==null ? worldPosition : fixed,false);
    }

    static void tick(boolean busy) {
        if(lease==null) return;
        var mc=Minecraft.getInstance();
        if(mc.level!=level || mc.player==null || mc.player.isRemoved()) { release(); return; }
        lease.heartbeat();
        if(!busy && (lease.failure()!=null || ++idle>=6000)) {
            DirectorClient.tell(lease.failure()==null?"闲置保活已到期":lease.failure());
            release();
        }
    }

    /** Do not advance the take while the real player's chunk subscription catches up. */
    static boolean ready(Vec3 focus) {
        if(disabled) return true;
        Vec3 target=fixed==null?focus:fixed;
        var mc=Minecraft.getInstance();
        if(!request(target,true) || !mc.player.isSpectator() ||
                mc.player.position().subtract(target).horizontalDistanceSqr()>49) return waitFor("旁观者定位");
        var center=BlockPos.containing(target);
        int cx=center.getX()>>4,cz=center.getZ()>>4;
        var chunks=level.getChunkSource();
        for(int x=cx-1;x<=cx+1;x++) for(int z=cz-1;z<=cz+1;z++)
            if(chunks.getChunkNow(x,z)==null) return waitFor("目标地形");
        return true;
    }

    static boolean terrain(Vec3 focus,Vec3 eye) {
        if(disabled) return true;
        var mc=Minecraft.getInstance();
        var center=BlockPos.containing(fixed==null?focus:fixed);
        var chunk=level.getChunkSource().getChunkNow(center.getX()>>4,center.getZ()>>4);
        if(chunk==null) return waitFor("地形同步");
        int ground=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,center.getX()&15,center.getZ()&15);
        // An aerial or indoor shot need not have a visible terrain section. Require compiled ground on low shots.
        var surface=new BlockPos(center.getX(),ground,center.getZ());
        if(ground>=level.getMinBuildHeight() && Math.abs(center.getY()-ground)<=12 &&
                eye.distanceToSqr(Vec3.atCenterOf(surface))<48*48 && !mc.levelRenderer.isChunkCompiled(surface))
            return waitFor("地形网格");
        if(since!=0) {
            RadarAddonMod.LOGGER.info("[DirectorAnchor] client ready focus={} eye={} ground={} tickets={} full={}",
                    center,eye,ground,DirectorAnchor.activeChunks(),lease.coverage());
            since=0;
        }
        if(settle>0) { settle--; return false; }
        return true;
    }

    private static boolean waitFor(String what) {
        if(since==0) { since=System.nanoTime(); settle=3; }
        if(System.nanoTime()-since>30_000_000_000L)
            throw new IllegalStateException("等待"+what+"超时，已停止写帧");
        return false;
    }
}
