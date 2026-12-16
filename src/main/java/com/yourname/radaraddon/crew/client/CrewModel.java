package com.yourname.radaraddon.crew.client;

import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.client.screen.SchematicGui3dRenderer;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import java.util.*;

/** Cached geometry, live render poses. No client scan of unapproved ships or server requests. */
final class CrewModel {
    private static final int READS=50000, CELLS=16000, PARTS=64;
    private final long root;
    private final List<CrewPreviewPart> parts=new ArrayList<>();
    private final Map<Long,Integer> index=new LinkedHashMap<>();
    private final Map<BlockState,Short> palette=new LinkedHashMap<>();
    private final short[] xs=new short[CELLS],ys=new short[CELLS],zs=new short[CELLS],ids=new short[CELLS];
    private int count;
    private AiSchematicMesh mesh;
    private int[] ends;
    private Matrix4f[] relative;
    private Matrix4f camera;
    private final Vector3f center=new Vector3f();
    private float span;
    private long lastFocus=Long.MIN_VALUE;
    private int lastVisible;
    boolean partial;
    int moving;

    CrewModel(CompoundTag data) {
        ClientLevel level=Minecraft.getInstance().level;
        root=data.getLong("ship");
        if (!VsPhysics.isLiveLevel(level) || root<=0) return;
        Set<Long> hulls=new LinkedHashSet<>();
        hulls.add(root);
        for (CompoundTag r:CrewPanel.rows(data)) if ("hull".equals(r.getString("kind"))) hulls.add(r.getLong("part"));
        int remaining=READS;
        for (long id:hulls) {
            if (parts.size()>=PARTS) { partial=true; break; }
            Object ship=VsPhysics.loadedShipById(level,id);
            AABB box=VsPhysics.localBounds(ship);
            if (box==null) { partial=true; continue; }
            int allowance=remaining/Math.max(1,Math.min(hulls.size(),PARTS)-parts.size());
            if (id==root) allowance=Math.max(allowance,READS/2);
            var part=new CrewPreviewPart(id,BlockPos.containing(box.getCenter()),null);
            index.put(id,parts.size());
            parts.add(part);
            int reserve=Math.min(4096,(Math.min(hulls.size(),PARTS)-parts.size())*1024);
            remaining-=scan(level,part,box,allowance,CELLS-reserve);
            part.end=count;
        }
        if (!index.containsKey(root)) return;
        for (var e:level.entitiesForRendering()) {
            if (!(e instanceof ControlledContraptionEntity entity)) continue;
            long id=CrewPreviewPart.parent(level,entity);
            if (id<=0 || !index.containsKey(id)) continue;
            if (parts.size()>=PARTS || count>=CELLS) { partial=true; break; }
            var blocks=entity.getContraption().getBlocks();
            if (blocks==null || blocks.isEmpty()) continue;
            var part=new CrewPreviewPart(id,BlockPos.ZERO,entity);
            int start=count;
            int limit=Math.min(4096,CELLS-count);
            for (var entry:blocks.entrySet()) {
                if (limit--<=0) { partial=true; break; }
                var info=entry.getValue();
                if (info!=null && !info.state().isAir()) add(part,entry.getKey(),info.state());
            }
            if (count>start) { part.end=count; parts.add(part); }
        }
        if (count==0) return;
        ends=parts.stream().mapToInt(p->p.end).toArray();
        relative=new Matrix4f[parts.size()];
        mesh=new AiSchematicMesh(palette.keySet().toArray(BlockState[]::new),null,
                Arrays.copyOf(xs,count),Arrays.copyOf(ys,count),Arrays.copyOf(zs,count),Arrays.copyOf(ids,count),
                null,1,1,1,0,0,0);
        palette.clear();
    }

    // A periodic geometry refresh must not re-center the preview on a moving trailer.
    void keepView(CrewModel previous) {
        if (previous==null || root!=previous.root || mesh==null || previous.mesh==null
                || count!=previous.count || parts.size()!=previous.parts.size()) return;
        for (int i=0;i<parts.size();i++) {
            var a=parts.get(i); var b=previous.parts.get(i);
            if (a.hull!=b.hull || !a.origin.equals(b.origin) || a.decoration!=b.decoration
                    || !a.min.equals(b.min) || !a.max.equals(b.max)) return;
        }
        center.set(previous.center);
        span=previous.span;
        lastFocus=previous.lastFocus;
        lastVisible=previous.lastVisible;
    }

    private int scan(ClientLevel level,CrewPreviewPart section,AABB box,int budget,int stop) {
        int x0=(int)Math.floor(box.minX),z0=(int)Math.floor(box.minZ);
        int y0=Math.max(level.getMinBuildHeight(),(int)Math.floor(box.minY));
        int nx=(int)Math.floor(box.maxX)-x0+1,nz=(int)Math.floor(box.maxZ)-z0+1;
        int ny=Math.min(level.getMaxBuildHeight()-1,(int)Math.floor(box.maxY))-y0+1;
        int step=CrewPreviewMath.stride(nx,ny,nz,budget);
        if (step!=1) partial=true;
        if (step==0) return 0;
        int reads=0;
        var p=new BlockPos.MutableBlockPos();
        for (int z=0;z<nz;z+=step) for (int x=0;x<nx;x+=step) {
            if (reads>=budget || count>=stop) { partial=true; return reads; }
            p.set(x0+x,y0,z0+z);
            // VS claims columns by chunk. Never read unloaded columns or trigger a chunk request.
            if (!level.hasChunkAt(p)) { partial=true; reads++; continue; }
            if (VsPhysics.shipId(VsPhysics.shipAt(level,p))!=section.hull) { reads++; continue; }
            for (int y=0;y<ny;y+=step) {
                if (reads>=budget || count>=stop) { partial=true; return reads; }
                p.setY(y0+y);
                reads++;
                BlockState state=level.getBlockState(p);
                if (!state.isAir()) add(section,p,state);
            }
        }
        return reads;
    }
    private void add(CrewPreviewPart part,BlockPos p,BlockState state) {
        int x=p.getX()-part.origin.getX(),y=p.getY()-part.origin.getY(),z=p.getZ()-part.origin.getZ();
        if (x!=(short)x || y!=(short)y || z!=(short)z || count>=CELLS) { partial=true; return; }
        part.include(x,y,z);
        xs[count]=(short)x; ys[count]=(short)y; zs[count]=(short)z;
        ids[count]=palette.computeIfAbsent(state,k->(short)palette.size());
        count++;
    }
    private void fit() {
        Vector3d min=new Vector3d(Double.POSITIVE_INFINITY),max=new Vector3d(Double.NEGATIVE_INFINITY);
        Vector3d corner=new Vector3d();
        for (int i=0;i<parts.size();i++) {
            var p=parts.get(i);
            if (relative[i]==null || !p.min.isFinite()) continue;
            for (int b=0;b<8;b++) {
                corner.set((b&1)==0?p.min.x:p.max.x,(b&2)==0?p.min.y:p.max.y,(b&4)==0?p.min.z:p.max.z);
                corner.mulPosition(relative[i]);
                min.min(corner); max.max(corner);
            }
        }
        if (!min.isFinite()) { center.zero(); span=8; return; }
        center.set(min.add(max,new Vector3d()).mul(.5));
        max.sub(min);
        span=(float)Math.max(max.x,Math.max(max.y,max.z));
    }

    boolean draw(GuiGraphics g,long focus,int x,int y,int w,int h,float angle,float tilt,float zoom,float partialTick) {
        ClientLevel level=Minecraft.getInstance().level;
        camera=null; moving=0;
        if (mesh==null || !VsPhysics.isLiveLevel(level)) return false;
        long base=focus==0?root:focus;
        Integer at=index.get(base);
        if (at==null) return false;
        Object ref=VsPhysics.loadedShipById(level,base);
        Matrix4d inv=parts.get(at).frame(level,ref,partialTick);
        if (inv==null) return false;
        inv.invert();
        int visible=0;
        for (int i=0;i<parts.size();i++) {
            var part=parts.get(i);
            relative[i]=null;
            if (focus!=0 && part.hull!=focus) continue;
            Object ship=base==part.hull?ref:VsPhysics.loadedShipById(level,part.hull);
            if (ship==null) continue;
            relative[i]=i==at?new Matrix4f():CrewPreviewMath.relative(inv,part.frame(level,ship,partialTick));
            if (relative[i]!=null && part.min.isFinite()) {
                visible++;
                if (part.decoration!=null) moving++;
            }
        }
        if (visible==0) return false;
        if (focus!=lastFocus || visible!=lastVisible) {
            fit(); lastFocus=focus; lastVisible=visible;
        }
        camera=CrewPreviewMath.camera(x,y,w,h,angle,tilt,zoom,center,span);
        SchematicGui3dRenderer.renderAssembly(g,mesh,ends,relative,camera);
        return true;
    }

    Vector3f marker(long hull,long pos) {
        Integer i=index.get(hull);
        if (i==null || camera==null || relative[i]==null) return null;
        BlockPos b=BlockPos.of(pos).subtract(parts.get(i).origin);
        return new Vector3f(b.getX()+.5f,b.getY()+.5f,b.getZ()+.5f).mulPosition(relative[i]).mulPosition(camera);
    }
}
