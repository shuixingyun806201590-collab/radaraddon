package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.nio.FloatBuffer;
import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import org.valkyrienskies.core.api.ships.ClientShip;
import static org.lwjgl.opengl.GL33C.*;

/** Client-thread, world-anchored ring. Only already received shipyard chunks are sampled. */
final class ShipRainRoof extends ShipRoofTrace {
    static final ShipRainRoof INSTANCE = new ShipRainRoof();
    private static final int N=64, HALF=N/2;
    private final float[] heights=new float[N*N], work=new float[N*N];
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private final CloudPixelUnpack unpack=new CloudPixelUnpack();
    private FloatBuffer upload;
    private ClientLevel level;
    private LevelChunk chunk;
    private int chunkX,chunkZ,cx,cz,texture;
    private boolean active,dirty;
    private int revision;
    int revision() { return revision; }
    private long tick=Long.MIN_VALUE,signature;

    private ShipRainRoof() {}
    private static int slot(int x,int z) { return (x&63)+((z&63)<<6); }
    private static boolean inside(int x,int z,int ox,int oz) {
        return x>=ox-HALF && x<ox+HALF && z>=oz-HALF && z<oz+HALF;
    }
    float height(int x,int z) {
        return active && inside(x,z,cx,cz) ? heights[slot(x,z)] : OPEN;
    }
    @Override int top(int x,int z) {
        if ((x>>4)!=chunkX || (z>>4)!=chunkZ) {
            chunkX=x>>4; chunkZ=z>>4;
            chunk=level.getChunkSource().getChunkNow(chunkX,chunkZ);
        }
        return chunk==null ? Integer.MIN_VALUE : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,x&15,z&15);
    }
    @Override boolean blocks(int x,int y,int z) {
        return Heightmap.Types.MOTION_BLOCKING.isOpaque().test(chunk.getBlockState(pos.set(x,y,z)));
    }

    private static boolean near(ClientShip ship,int x,int z) {
        var a=ship.getRenderAABB();
        return a!=null && a.maxX()>x-HALF && a.minX()<x+HALF && a.maxZ()>z-HALF && a.minZ()<z+HALF
                && ship.getShipAABB()!=null;
    }
    private static long hash(long h,double v) { return h*31+Math.round(v*2048); }
    private static long pose(ClientShip ship) {
        var t=ship.getRenderTransform();
        var p=t.getPositionInWorld();
        var m=t.getWorldToShip();
        var anchor=t.getPositionInShip();
        long h=ship.getId();
        // Translation 1/16 block, linear part 1/2048. Use local pivots rather
        // than large world-to-ship translation components to avoid jitter.
        h=hash(hash(hash(h,p.x()/128),p.y()/128),p.z()/128);
        h=hash(hash(hash(h,anchor.x()/128),anchor.y()/128),anchor.z()/128);
        h=hash(hash(hash(h,m.m00()),m.m01()),m.m02());
        h=hash(hash(hash(h,m.m10()),m.m11()),m.m12());
        return hash(hash(hash(h,m.m20()),m.m21()),m.m22());
    }

    boolean update(ClientLevel world,Vec3 eye) {
        if (!VsPhysics.isLiveLevel(world)) { clear(); return false; }
        int x=(int)Math.floor(eye.x),z=(int)Math.floor(eye.z);
        long now=world.getGameTime();
        if (level==world && tick==now && x==cx && z==cz) return active;
        boolean reset=world!=level || now<tick || now-tick>20;
        boolean refresh=now!=tick;
        tick=now; level=world;
        long poses=0;
        boolean found=false;
        var ships=VsPhysics.clientShips(world);
        for (var raw:ships) if (raw instanceof ClientShip ship && near(ship,x,z)) {
            found=true;
            poses=poses*31+pose(ship);
        }
        if (!found) {
            active=false; cx=x; cz=z;
            return false;
        }
        boolean all=reset || !active || poses!=signature;
        signature=poses;
        Arrays.fill(work,OPEN);
        chunkX=Integer.MIN_VALUE;
        // Refresh two stationary rows per tick for received/edited blocks and the
        // immediate doorway every tick. No world chunk tickets or per-cell objects.
        for (var raw:ships) if (raw instanceof ClientShip ship && near(ship,x,z)) {
            var a=ship.getRenderAABB();
            var local=ship.getShipAABB();
            var m=ship.getRenderTransform().getWorldToShip();
            int x0=Math.max(x-HALF,(int)Math.floor(a.minX())), x1=Math.min(x+HALF,(int)Math.ceil(a.maxX()));
            int z0=Math.max(z-HALF,(int)Math.floor(a.minZ())), z1=Math.min(z+HALF,(int)Math.ceil(a.maxZ()));
            for (int bz=z0;bz<z1;bz++) for (int bx=x0;bx<x1;bx++) {
                int i=slot(bx,bz);
                if (!all && inside(bx,bz,cx,cz) && !(refresh && ((bz&31)==(now&31)
                        || (Math.abs(bx-x)<=2 && Math.abs(bz-z)<=2)))) {
                    work[i]=heights[i];
                    continue;
                }
                if (work[i]<a.maxY()) work[i]=Math.max(work[i],
                        roof(m,local,bx+.5,bz+.5,a.maxY()+.5,a.minY()-.5));
            }
        }
        chunk=null;
        if (!active || !Arrays.equals(work,heights)) {
            System.arraycopy(work,0,heights,0,work.length);
            revision++;
            dirty=true;
        }
        active=true; cx=x; cz=z;
        return true;
    }

    // Unit 7 is already scoped for WetGround by both callers. Precipitation
    // follows the wet pass, and does not sample its receiver texture.
    boolean active() { return active; }
    void bind(CloudProgram p,Vec3 eye) {
        p.integer("HasShipRoof",active?1:0);
        if (!active) return;
        p.integer("ShipRoof",7);
        p.pair("RoofEye",(float)(eye.x-cx+(cx&63)),(float)(eye.z-cz+(cz&63)));
        glActiveTexture(GL_TEXTURE7);
        if (texture==0) {
            upload=BufferUtils.createFloatBuffer(N*N);
            texture=glGenTextures();
            glBindTexture(GL_TEXTURE_2D,texture);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAX_LEVEL,0);
            unpack.begin();
            try { glTexImage2D(GL_TEXTURE_2D,0,GL_R32F,N,N,0,GL_RED,GL_FLOAT,upload); }
            finally { unpack.restore(); }
            dirty=true;
        } else glBindTexture(GL_TEXTURE_2D,texture);
        if (dirty) {
            upload.clear().put(heights).flip();
            unpack.begin();
            try { glTexSubImage2D(GL_TEXTURE_2D,0,0,0,N,N,GL_RED,GL_FLOAT,upload); dirty=false; }
            finally { unpack.restore(); }
        }
    }
    void clear() { level=null; chunk=null; tick=Long.MIN_VALUE; active=false; }
    void release() {
        clear();
        if (texture!=0) glDeleteTextures(texture);
        texture=0; upload=null;
    }
}
