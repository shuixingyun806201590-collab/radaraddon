package com.yourname.radaraddon.vs2;

import java.util.HashMap;
import java.util.List;
import org.valkyrienskies.physics_api.VoxelShapeReference;
import org.valkyrienskies.physics_api.voxel.LodBlockBoundingBox;
import org.valkyrienskies.physics_api.voxel.Lod1SolidBoxesCollisionShape;
import org.valkyrienskies.physics_api_krunch.KrunchByteBuffer;
import org.valkyrienskies.physics_api_krunch.voxel.KrunchVoxelChunk16;

/** Physics-thread only, ship-local voxel coordinates. Never reads a Minecraft world. */
public final class NativeVoxelRay {
    private static final ThreadLocal<KrunchByteBuffer> BUFFER=ThreadLocal.withInitial(()->new KrunchByteBuffer(1<<20));
    private NativeVoxelRay() {}
    public static NativeVoxelRayHit trace(VoxelShapeReference shape,double ax,double ay,double az,double bx,double by,double bz) throws Exception {
        double dx=bx-ax,dy=by-ay,dz=bz-az;
        for(double v:new double[]{ax,ay,az,bx,by,bz})if(!Double.isFinite(v)||Math.abs(v)>100_000_000)throw new IllegalArgumentException("ray bounds");
        int x=(int)Math.floor(ax),y=(int)Math.floor(ay),z=(int)Math.floor(az);
        int sx=Double.compare(dx,0),sy=Double.compare(dy,0),sz=Double.compare(dz,0);
        double tx=edge(ax,dx,x,sx),ty=edge(ay,dy,y,sy),tz=edge(az,dz,z,sz);
        double stepx=dx==0?Double.POSITIVE_INFINITY:Math.abs(1/dx),stepy=dy==0?Double.POSITIVE_INFINITY:Math.abs(1/dy),stepz=dz==0?Double.POSITIVE_INFINITY:Math.abs(1/dz);
        KrunchVoxelChunk16 copy=null;int cx=Integer.MIN_VALUE,cy=0,cz=0,copies=0;
        var shapes=new HashMap<Integer,double[][]>();
        try {
            for(int count=0;count<256;count++) {
                if((x>>4)!=cx||(y>>4)!=cy||(z>>4)!=cz) {
                    if(copy!=null){copy.close();copy=null;}
                    cx=x>>4;cy=y>>4;cz=z>>4;
                    if(++copies>8)return incomplete();
                    if(!shape.voxel16ChunkExists(cx,cy,cz)) {
                        if(!shape.isVoxelTerrainFullyLoaded())return incomplete();
                    } else {
                        var owned=shape.copyVoxel16Chunk(cx,cy,cz);
                        if(!(owned instanceof KrunchVoxelChunk16 supported)){if(owned!=null)owned.close();return incomplete();}
                        copy=supported;
                    }
                }
                if(copy!=null) {
                    int id=copy.getLod1SolidBlockStateId(x&15,y&15,z&15);
                    if(id!=0) {
                        double[][] boxes=shapes.get(id);
                        if(boxes==null) {
                            if(shapes.size()>=32)return incomplete();
                            var state=copy.getLod1BlockRegistry().getLod1SolidBlockState(id,BUFFER.get());
                            if(!(state.getCollisionShape() instanceof Lod1SolidBoxesCollisionShape geometry))return incomplete();
                            if(geometry.getSolidBoxes().size()>64||geometry.getNegativeBoxes().size()>64)return incomplete();
                            boxes=new double[][]{boxes(geometry.getSolidBoxes()),boxes(geometry.getNegativeBoxes())};shapes.put(id,boxes);
                        }
                        double t=VoxelShapeRay.first(ax-x,ay-y,az-z,bx-x,by-y,bz-z,boxes[0],boxes[1]);
                        if(Double.isFinite(t))return new NativeVoxelRayHit(t,x,y,z,true);
                    }
                }
                double next=Math.min(tx,Math.min(ty,tz));
                if(next>1)return new NativeVoxelRayHit(Double.POSITIVE_INFINITY,0,0,0,true);
                if(tx<=ty&&tx<=tz){x+=sx;tx+=stepx;}else if(ty<=tz){y+=sy;ty+=stepy;}else{z+=sz;tz+=stepz;}
            }
            return incomplete();
        } finally {if(copy!=null)copy.close();}
    }
    private static NativeVoxelRayHit incomplete(){return new NativeVoxelRayHit(Double.POSITIVE_INFINITY,0,0,0,false);}
    private static double edge(double a,double delta,int cell,int step){return delta==0?Double.POSITIVE_INFINITY:((step>0?cell+1d:cell)-a)/delta;}
    private static double[] boxes(List<LodBlockBoundingBox> list) {
        double[] out=new double[list.size()*6];int i=0;
        for(var b:list){out[i++]=b.getMinX()/16d;out[i++]=b.getMinY()/16d;out[i++]=b.getMinZ()/16d;out[i++]=(b.getMaxX()+1)/16d;out[i++]=(b.getMaxY()+1)/16d;out[i++]=(b.getMaxZ()+1)/16d;}
        return out;
    }
}
