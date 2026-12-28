package com.yourname.radaraddon.farshell;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import java.util.BitSet;
import java.util.List;

/** MESH describes real hulls. CELLS is the immutable shared template for destructible light units.
 * Only a SPAWN carries the initial loss set. DAMAGE carries newly lost cells. */
public final class ShellPacket {
    public static final int MESH=0,CELLS=1,SPAWN=2,DAMAGE=3,POSE=4,REMOVE=5;
    public final int op;
    public ResourceLocation dimension;
    public long hash,id;
    public String kind="";
    public int token,entity=-1,faction=-1,visual;
    public ShellMesh mesh;
    public ShellShape shape;
    public BitSet lost;
    public List<FarProxyPosePacket> poses;
    public ShellPacket(int op,ResourceLocation dimension){this.op=op;this.dimension=dimension;}
    public static void encode(ShellPacket p,FriendlyByteBuf b){
        b.writeResourceLocation(p.dimension);b.writeByte(p.op);
        switch(p.op){
            case MESH -> {
                var m=p.mesh;b.writeLong(p.hash);
                b.writeVarInt(m.sx());b.writeVarInt(m.sy());b.writeVarInt(m.sz());b.writeVarInt(m.count());
                int[] a=m.faces();
                for(int i=0;i<a.length;i+=4){
                    b.writeVarInt(a[i]);b.writeVarInt(a[i+1]>>>16);b.writeVarInt(a[i+1]&65535);
                    b.writeVarInt(a[i+2]>>>16);b.writeVarInt(a[i+2]&65535);
                    b.writeByte(a[i+3]>>>16);b.writeShort(a[i+3]);
                }
            }
            case CELLS -> {
                var s=p.shape;b.writeLong(s.hash);
                b.writeVarInt(s.sx);b.writeVarInt(s.sy);b.writeVarInt(s.sz);b.writeVarInt(s.xyz.length);
                for(int i=0;i<s.xyz.length;i++){
                    long k=s.xyz[i];b.writeVarInt(ShellMesh.axis(k,0));b.writeVarInt(ShellMesh.axis(k,1));b.writeVarInt(ShellMesh.axis(k,2));
                    b.writeShort(s.colors[i]);
                }
            }
            case SPAWN -> {
                b.writeInt(p.token);b.writeLong(p.hash);b.writeLong(p.id);b.writeInt(p.entity);
                b.writeInt(p.faction);b.writeUtf(p.kind,80);b.writeByte(p.visual);b.writeByteArray(p.lost.toByteArray());
            }
            case DAMAGE -> {
                b.writeInt(p.token);b.writeVarInt(p.lost.cardinality());
                int last=0;
                for(int i=p.lost.nextSetBit(0);i>=0;i=p.lost.nextSetBit(i+1)){
                    b.writeVarInt(i-last);last=i;
                }
            }
            case POSE -> {b.writeVarInt(p.poses.size());for(var pose:p.poses)FarProxyPosePacket.encode(pose,b);}
            case REMOVE -> b.writeInt(p.token);
            default -> throw new IllegalArgumentException("op");
        }
    }
    private static int range(FriendlyByteBuf b,int min,int max){
        int i=b.readVarInt();
        if(i<min||i>max)throw new IllegalArgumentException("out of range "+i);
        return i;
    }
    public static ShellPacket decode(FriendlyByteBuf b){
        ResourceLocation dim=b.readResourceLocation();
        ShellPacket p=new ShellPacket(b.readUnsignedByte(),dim);
        switch(p.op){
            case MESH,CELLS -> {
                p.hash=b.readLong();
                int x=range(b,1,32767),y=range(b,1,32767),z=range(b,1,32767);
                if(p.op==MESH){
                    int[] a=new int[range(b,0,ShellMesh.MAX_FACES)*4];
                    for(int i=0;i<a.length;i+=4){
                        a[i]=range(b,0,x-1);a[i+1]=range(b,0,y-1)<<16|range(b,0,z-1);
                        a[i+2]=range(b,1,32767)<<16|range(b,1,32767);
                        int dir=b.readUnsignedByte();if(dir>5)throw new IllegalArgumentException("normal");
                        a[i+3]=dir<<16|b.readUnsignedShort();
                    }
                    p.mesh=new ShellMesh(x,y,z,a);
                }else{
                    int n=range(b,1,ShellMesh.MAX_CELLS);
                    long[] xyz=new long[n];int[] c=new int[n];
                    for(int i=0;i<n;i++){
                        xyz[i]=ShellMesh.key(range(b,0,x-1),range(b,0,y-1),range(b,0,z-1));c[i]=b.readUnsignedShort();
                    }
                    p.shape=new ShellShape(net.minecraft.core.BlockPos.ZERO,x,y,z,xyz,c,null,null);
                    if(p.shape.hash!=p.hash)throw new IllegalArgumentException("shell identity");
                }
            }
            case SPAWN -> {
                p.token=b.readInt();p.hash=b.readLong();p.id=b.readLong();p.entity=b.readInt();
                p.faction=b.readInt();p.kind=b.readUtf(80);p.visual=b.readUnsignedByte();
                if(p.visual>GroundImage.TANK)throw new IllegalArgumentException("shell visual");
                p.lost=BitSet.valueOf(b.readByteArray(ShellMesh.MAX_CELLS/8));
            }
            case DAMAGE -> {
                p.token=b.readInt();int n=range(b,0,ShellMesh.MAX_CELLS);
                p.lost=new BitSet();int last=0;
                for(int i=0;i<n;i++){last+=range(b,0,ShellMesh.MAX_CELLS-1-last);p.lost.set(last);}
            }
            case POSE -> {
                int count=range(b,0,FarTargets.LIMIT);
                var poses=new java.util.ArrayList<FarProxyPosePacket>(count);
                for(int i=0;i<count;i++)poses.add(FarProxyPosePacket.decode(b));
                p.poses=poses;
            }
            case REMOVE -> p.token=b.readInt();
            default -> throw new IllegalArgumentException("op");
        }
        return p;
    }
}
