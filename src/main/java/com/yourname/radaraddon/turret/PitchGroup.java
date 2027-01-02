package com.yourname.radaraddon.turret;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;

/** Cell coordinates and pivot are relative to the centre of the rotor anchor. */
public final class PitchGroup {
    public static final int LIMIT=12, CELLS=384;
    public final String name;
    public final boolean lower;
    public final Set<BlockPos> cells;
    public final Vec3 pivot;
    public final float min,max;
    public final Direction facing;
    public float angle, prevAngle;
    private float destination;
    private int frames;

    void receive(PitchGroup prior) {
        destination=angle;
        angle=prior.angle;
        prevAngle=prior.prevAngle;
        frames=3;
    }

    void advance() {
        prevAngle=angle;
        if(frames>0) angle+=(destination-angle)/frames--;
    }

    public float angle(float partial) {
        return prevAngle+(angle-prevAngle)*partial;
    }
    public float slewDps=40;

    public static float yawSpeed(float value){
        return Float.isFinite(value) && value>0 ? Math.min(120,Math.max(5,value)) : 0;
    }

    public static float pitchSpeed(float value){
        return Float.isFinite(value) && value>0 ? Math.min(90,Math.max(5,value)) : 40;
    }
    UUID partId;
    CranePartEntity part;
    public CranePartEntity child(){return part;}

    public PitchGroup(String name,boolean lower,Set<BlockPos> cells,Vec3 pivot,float min,float max,Direction facing) {
        if (name.isBlank() || name.length()>20 || cells.isEmpty() || cells.size()>CELLS ||
            !(min>=-45 && min<=0 && max>=0 && max<=85 && pivot.lengthSqr()<=64*64) || !facing.getAxis().isHorizontal())
            throw new IllegalArgumentException("Invalid pitch group");
        this.name=name;
        this.lower=lower;
        this.cells=Set.copyOf(cells);
        this.pivot=pivot;
        this.min=min;
        this.max=max;
        this.facing=facing;
    }

    public double[] rotation(){return rotation(1);}
    public double[] rotation(float partial){
        return CraneRigMath.axisAngle(-facing.getStepZ(),0,facing.getStepX(),angle(partial));
    }

    public Vec3 turn(Vec3 relative){return turn(relative,1);}
    public Vec3 turn(Vec3 relative,float partial){
        Vec3 d=relative.subtract(pivot);
        double[] r=CraneRigMath.rotate(rotation(partial),d.x,d.y,d.z);
        return pivot.add(r[0],r[1],r[2]);
    }

    public boolean slew(float target){
        float step=Math.min(max,Math.max(min,target))-angle;
        if(!Float.isFinite(step)||Math.abs(step)<.001f)return false;
        float limit=slewDps/20f;
        angle+=Math.max(-limit,Math.min(limit,step));
        return true;
    }

    public static ListTag save(List<PitchGroup> groups,boolean active){
        ListTag list=new ListTag();
        for(var g:groups){
            CompoundTag n=new CompoundTag();
            n.putString("Name",g.name);
            n.putBoolean("Lower",g.lower);
            n.putFloat("Min",g.min);
            n.putFloat("Max",g.max);
            n.putFloat("SlewDps",g.slewDps);
            n.putInt("Face",g.facing.get2DDataValue());
            n.putLongArray("Cells",g.cells.stream().sorted().mapToLong(BlockPos::asLong).toArray());
            n.putLong("Axis",BlockPos.containing(g.pivot.scale(2)).asLong());
            if(active){
                if(g.partId!=null)n.putUUID("Child",g.partId);
                n.putFloat("Angle",g.angle);
            }
            list.add(n);
        }
        return list;
    }

    public static List<PitchGroup> read(CompoundTag tag,Rotation rotation){
        return read(tag, rotation, null);
    }

    static List<PitchGroup> read(CompoundTag tag, TurretTransfer frame) {
        return read(tag, frame.rotation, frame);
    }

    private static List<PitchGroup> read(CompoundTag tag, Rotation rotation, TurretTransfer frame) {
        ListTag list=tag.getList("PitchGroups",10);
        List<PitchGroup> result=new ArrayList<>();
        Set<BlockPos> used=new HashSet<>();
        for(int i=0;i<Math.min(list.size(),LIMIT);i++){
            var n=list.getCompound(i);
            long[] raw=n.getLongArray("Cells");
            if(raw.length>CELLS || raw.length==0)continue;
            Set<BlockPos> cells=new HashSet<>();
            for(long p:raw)cells.add(frame == null ? BlockPos.of(p).rotate(rotation) : frame.cell(BlockPos.of(p)));
            if(!Collections.disjoint(used,cells))continue;
            BlockPos axis=BlockPos.of(n.getLong("Axis"));
            PitchGroup g=new PitchGroup(n.getString("Name"),n.getBoolean("Lower"),cells,
                frame == null ? Vec3.atLowerCornerOf(axis.rotate(rotation)).scale(.5) : frame.pivot(Vec3.atLowerCornerOf(axis).scale(.5)),
                n.getFloat("Min"),n.getFloat("Max"),rotation.rotate(Direction.from2DDataValue(n.getInt("Face"))));
            if(n.hasUUID("Child"))g.partId=n.getUUID("Child");
            g.angle=g.prevAngle=n.getFloat("Angle");
            g.slewDps=pitchSpeed(n.getFloat("SlewDps"));
            used.addAll(cells);
            result.add(g);
        }
        return List.copyOf(result);
    }
}
