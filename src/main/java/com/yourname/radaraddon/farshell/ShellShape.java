package com.yourname.radaraddon.farshell;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Immutable, canonical x/y/z order. Only primitive arrays enter mesh workers. */
public final class ShellShape {
    public final int sx,sy,sz;
    public final BlockPos min;
    public final long[] xyz;
    public final int[] colors;
    public final long hash;
    final byte[] role;
    final float[] armor;
    public ShellShape(BlockPos min,int sx,int sy,int sz,long[] xyz,int[] colors,byte[] role,float[] armor){
        this.min=min;this.sx=sx;this.sy=sy;this.sz=sz;this.xyz=xyz;this.colors=colors;
        this.role=role;this.armor=armor;
        long h=ShellMesh.key(sx,sy,sz);
        for(int i=0;i<xyz.length;i++){
            h=Long.rotateLeft(h^xyz[i],23)*0x9E3779B97F4A7C15L;
            h=Long.rotateLeft(h^colors[i],29)*0xD6E8FEB86659FD93L;
        }
        h&=Long.MAX_VALUE;
        hash=h==0?1:h;
    }
    public Vec3 centre(){return new Vec3(min.getX()+sx*.5,min.getY()+sy*.5,min.getZ()+sz*.5);}
    public BlockPos position(int i){
        return min.offset(ShellMesh.axis(xyz[i],0),ShellMesh.axis(xyz[i],1),ShellMesh.axis(xyz[i],2));
    }
    public static ShellShape of(Map<BlockPos,BlockState> states,BlockPos core,BlockPos mount){
        if(states.isEmpty()||states.size()>ShellMesh.MAX_CELLS)return null;
        int x=Integer.MAX_VALUE,y=x,z=x,xx=Integer.MIN_VALUE,yy=xx,zz=xx;
        for(var p:states.keySet()){
            x=Math.min(x,p.getX());y=Math.min(y,p.getY());z=Math.min(z,p.getZ());
            xx=Math.max(xx,p.getX());yy=Math.max(yy,p.getY());zz=Math.max(zz,p.getZ());
        }
        if(xx-x>=32767||yy-y>=32767||zz-z>=32767)return null;
        int n=states.size(),i=0;
        long[] keys=new long[n];int[] colors=new int[n];byte[] role=new byte[n];float[] armor=new float[n];
        for(var p:states.keySet())keys[i++]=ShellMesh.key(p.getX()-x,p.getY()-y,p.getZ()-z);
        Arrays.sort(keys);
        var shape=new ShellShape(new BlockPos(x,y,z),xx-x+1,yy-y+1,zz-z+1,keys,colors,role,armor);
        for(i=0;i<n;i++){
            var p=shape.position(i);var state=states.get(p);String id=BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
            colors[i]=color(state);
            role[i]=p.equals(core)?4:p.equals(mount)?1:part(id);
            armor[i]=(float)(1+Math.sqrt(Math.max(0,state.getBlock().getExplosionResistance()))*.12);
            if(id.contains("reactive")||id.startsWith("era_")||id.endsWith("_era"))armor[i]*=2.5f;
        }
        return new ShellShape(shape.min,shape.sx,shape.sy,shape.sz,keys,colors,role,armor);
    }
    static int color(BlockState s){
        int rgb=s.getMapColor(EmptyBlockGetter.INSTANCE,BlockPos.ZERO).col;
        return ShellMesh.rgb(rgb==0?0x686e70:rgb);
    }
    static byte part(String k){
        if(k.contains("ammo_rack")||k.contains("ammunition")||k.contains("ai_core")||k.contains("magazine"))return 4;
        if(k.contains("engine")||k.contains("track_")||k.contains("wheel")||k.contains("tire")||k.contains("tyre"))return 2;
        if(k.contains("turret")||k.contains("mount")||k.contains("cannon")||k.contains("rcws")||k.contains("gun_"))return 1;
        return 0;
    }
    public int flags(BitSet lost){
        int result=0;
        for(int i=lost.nextSetBit(0);i>=0&&i<xyz.length;i=lost.nextSetBit(i+1))result|=role[i];
        return result;
    }
    public int damage(Vector3f p,float power,BitSet lost){
        if(!Float.isFinite(power)||power<=0)return 0;
        double x=p.x+sx*.5-.5,y=p.y+sy*.5-.5,z=p.z+sz*.5-.5;
        int bits=0;
        double radius=Math.min(24,Math.max(1.4,Math.sqrt(power)*1.35));
        for(int i=0;i<xyz.length;i++){
            if(lost.get(i))continue;
            double dx=ShellMesh.axis(xyz[i],0)-x,dy=ShellMesh.axis(xyz[i],1)-y,dz=ShellMesh.axis(xyz[i],2)-z;
            if((dx*dx+dy*dy+dz*dz)*armor[i]*armor[i]>radius*radius)continue;
            lost.set(i);bits|=role[i];
        }
        if((bits&4)!=0)lost.set(0,xyz.length);
        return bits;
    }
}
