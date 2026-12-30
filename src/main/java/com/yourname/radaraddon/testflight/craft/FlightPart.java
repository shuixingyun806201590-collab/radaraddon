package com.yourname.radaraddon.testflight.craft;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

final class FlightPart {
    final BlockEntity be;
    final Vec3 axis;
    final int kind; // jet, propeller, compact, bearing
    final FlightPort primary,h,v;
    final MethodHandle bearing;
    final double rest;
    final Vec3 horizontal,vertical;
    double pitch,roll,yaw;
    int role;
    boolean reverse;
    static Vec3 vec(Object o) {
        var q=(Vector3dc)o;
        return new Vec3(q.x(),q.y(),q.z()).normalize();
    }
    FlightPart(BlockEntity b,int kind,boolean legacy) throws ReflectiveOperationException {
        this.be=b;
        this.kind=kind;
        Vec3 direction;
        try { direction=vec(CraftController.call(b,"frontLocal")); }
        catch(NoSuchMethodException e) {
            Direction d=b.getBlockState().getValues().values().stream().filter(Direction.class::isInstance)
                .map(Direction.class::cast).findFirst().orElse(Direction.SOUTH);
            direction=Vec3.atLowerCornerOf(d.getNormal());
        }
        axis=direction;
        boolean vector=kind==0 && b.getClass().getField("canVectorize").getBoolean(b);
        horizontal=vector?vec(CraftController.call(b,"getHorizontalJOML")):Vec3.ZERO;
        vertical=vector?vec(CraftController.call(b,"getVerticalJOML")):Vec3.ZERO;
        primary=legacy || kind==3?null:new FlightPort(b,kind==0?"thrust":kind==1?"rotationalSpeed":"angle");
        h=legacy || !vector?null:new FlightPort(b,"horizontalAngle");
        v=legacy || !vector?null:new FlightPort(b,"verticalAngle");
        bearing=!legacy && kind==3 ? MethodHandles.publicLookup().unreflect(
                b.getClass().getMethod("setAngle",double.class)).bindTo(b)
                .asType(MethodType.methodType(void.class,double.class)) : null;
        rest=bearing==null?0:((Number)CraftController.call(b,"getAngle")).doubleValue();
    }
    private void angle(double degrees) throws ReflectiveOperationException {
        try { bearing.invokeExact(degrees); }
        catch (RuntimeException | Error ex) { throw ex; }
        catch (Throwable ex) { throw new ReflectiveOperationException(ex); }
    }
    boolean engine(){return kind<2;}
    boolean aligned(Vec3 forward){
        double dot=axis.dot(forward);
        return kind==0?dot>.6:kind==1 && Math.abs(dot)>.6;
    }
    String key(){return kind+"_"+be.getBlockPos().asLong();}
    void calibrate(Vec3 centre,Vec3 forward,net.minecraft.nbt.CompoundTag cfg) {
        reverse=cfg.getBoolean("r"+key());
        role=cfg.getInt("m"+key());
        Vec3 offset=Vec3.atCenterOf(be.getBlockPos()).subtract(centre);
        Vec3 side=new Vec3(forward.z,0,-forward.x);
        // Positive hinge rotation produces a force along axis x forward.
        Vec3 moment=offset.cross(axis.cross(forward));
        double scale=Math.max(1,Math.max(Math.abs(moment.y),Math.max(Math.abs(moment.dot(side)),Math.abs(moment.dot(forward)))));
        pitch=moment.dot(side)/scale;
        roll=moment.dot(forward)/scale;
        yaw=moment.y/scale;
        if(role>0) {
            pitch=role==1?1:0;
            roll=role==2?1:0;
            yaw=role==3?1:0;
        }
    }
    boolean available(){
        if(be.isRemoved())return false;
        if(kind==1)try{return Boolean.TRUE.equals(CraftController.call(be,"canDrive"));}
        catch(ReflectiveOperationException e){return false;}
        return true;
    }
    void push(CraftFrame f,Vec3 forward) throws ReflectiveOperationException {
        double sign=reverse?-1:1;
        if(engine()){
            double alignment=axis.dot(forward);
            if(!aligned(forward)) {clear();return;}
            double demand=kind==0?f.jetThrust():Math.signum(alignment)*256*f.throttle()*CraftMix.propellerFactor(f.density());
            primary.push(sign*demand,f.deadline());
            if(h!=null) {
                Vec3 lateral=new Vec3(forward.z,0,-forward.x).scale(f.yaw()).add(0,f.pitch(),0);
                h.push(.12*lateral.dot(horizontal),f.deadline());
                v.push(.12*lateral.dot(vertical),f.deadline());
            }
        }else{
            double value=sign*f.surface(12*pitch*f.pitch()+12*roll*f.roll()-15*yaw*f.yaw());
            if(bearing!=null)angle(value);
            else primary.push(value,f.deadline());
        }
    }
    // A cold seat still owns the ports. Clearing the lease here would restore external demand.
    void park(long deadline) throws ReflectiveOperationException {
        if(primary!=null)primary.push(0,deadline);
        if(h!=null){h.push(0,deadline);v.push(0,deadline);}
        if(bearing!=null)angle(0);
    }
    void clear() throws ReflectiveOperationException {
        if(primary!=null)primary.clear();
        if(h!=null){h.clear();v.clear();}
        if(bearing!=null && !be.isRemoved())angle(rest);
    }
}
