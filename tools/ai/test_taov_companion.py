"""Compile the production companion hooks, then run them without client classes or game jars."""
import os
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
WEAPON = 'com.yourname.radaraddon.contraption.weapon'
CONTRAPTION = 'com.simibubi.create.content.contraptions'
TAOV = 'com.verr1.taov.blocks.cannon_companion'
POSE = 'com.mojang.blaze3d.vertex.PoseStack'
STUBS = {
    'com.mojang.logging.LogUtils': """
public class LogUtils {
    public static int warnings;
    public static Throwable cause;
    public static LogUtils getLogger(){return new LogUtils();}
    public void warn(String message, String type, Throwable failure){warnings++;cause=failure;}
}""",
    'net.minecraft.core.Direction': """
public enum Direction {
    UP;
    public enum Axis {X,Y,Z}
    public Axis getAxis(){return Axis.Y;}
    public Object getNormal(){return this;}
}""",
    'net.minecraft.core.BlockPos': """
public record BlockPos(int getX,int getY,int getZ) {
    public BlockPos relative(Direction d){return new BlockPos(getX+1,getY,getZ);}
    public BlockPos offset(BlockPos p){return p;}
    public static BlockPos containing(Object p){return new BlockPos(0,0,0);}
}""",
    'net.minecraft.world.phys.Vec3': """
public record Vec3(float degrees) {
    public static final Vec3 ZERO=new Vec3(0);
    public Vec3 add(double x,double y,double z){return this;}
    public static Vec3 atLowerCornerOf(Object normal){return new Vec3(1);}
}""",
    'com.simibubi.create.foundation.utility.VecHelper': """
import net.minecraft.world.phys.Vec3;
public class VecHelper {
    public static Vec3 rotate(Vec3 v,float degrees,net.minecraft.core.Direction.Axis axis){return new Vec3(degrees);}
}""",
    CONTRAPTION + '.StructureTransform': """
public record StructureTransform(net.minecraft.core.BlockPos position,int x,int y,int z) {}""",
    CONTRAPTION + '.AbstractContraptionEntity': """
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
public class AbstractContraptionEntity {
    public static class ContraptionRotationState {public float xRotation,yRotation,zRotation;}
    public boolean isClientSide;
    public Object turret,mount;
    public float yaw,prevYaw,pitch,prevPitch;
    public AbstractContraptionEntity level(){return this;}
    public boolean hasChunkAt(BlockPos p){return true;}
    public Object getBlockEntity(BlockPos p){return p.getX()==0?turret:mount;}
    public boolean isRemoved(){return false;}
    public float getYawOffset(){return 5;}
    public AbstractContraptionEntity getContraption(){return null;}
    public AbstractContraptionEntity bounds;
    public Object move(Vec3 v){return this;}
    public void setBoundingBox(Object bounds){}
    public Vec3 getAnchorVec(){return Vec3.ZERO;}
    public Vec3 position(){return Vec3.ZERO;}
}""",
    'com.verr1.taov.mixinduck.IPitchOrientedAccess': """
public interface IPitchOrientedAccess {void taov$setPivotOffset(int x,int z);}""",
    'com.verr1.taov.mixinduck.ICannonAccess': """
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
public interface ICannonAccess {
    AbstractContraptionEntity taov$getContraption();
    default float taov$getYaw(){return -25;}
}""",
    TAOV + '.CannonCompanionBlockEntity': """
import net.minecraft.core.*;
public class CannonCompanionBlockEntity {
    public double angle;
    public void setAngle(double angle){this.angle=angle;}
    public boolean isAttachedTo(com.simibubi.create.content.contraptions.AbstractContraptionEntity e){return true;}
    public Direction leftDirection(){return Direction.UP;}
    public java.util.List<BlockPos> getMountPos(){return java.util.List.of();}
    public void render(com.mojang.blaze3d.vertex.PoseStack stack){}
}""",
    TAOV + '.CannonCompanionContraptionEntity': """
import net.minecraft.core.*;
public class CannonCompanionContraptionEntity extends com.simibubi.create.content.contraptions.AbstractContraptionEntity {
    private BlockPos controllerPos=new BlockPos(0,0,0);
    private Direction angleDirection=Direction.UP,leftDirection=Direction.UP;
    private boolean multiTurret;
    private float yawOffset;
    private double angle,prevAngle=15;
    public float getAngle(float partial){return 1f+(float)(prevAngle+(angle-prevAngle)*partial);}
    public void applyLocalTransforms(com.mojang.blaze3d.vertex.PoseStack stack,float partial){}
}""",
    WEAPON + '.ContraptionWeapons': """
class ContraptionWeapons {
    static void warn(String key,Exception failure){throw new AssertionError(key,failure);}
}""",
    WEAPON + '.ServerLoader': """
public class ServerLoader extends java.net.URLClassLoader {
    private int clientLookups;
    private ServerLoader() {
        super(new java.net.URL[]{ServerLoader.class.getProtectionDomain().getCodeSource().getLocation()},
              ClassLoader.getPlatformClassLoader());
    }
    @Override protected Class<?> loadClass(String name,boolean resolve) throws ClassNotFoundException {
        if (name.equals("com.mojang.blaze3d.vertex.PoseStack")) clientLookups++;
        return super.loadClass(name,resolve);
    }
    public static void main(String[] args) throws Exception {
        try(var loader=new ServerLoader()) {
            var probe=loader.loadClass(CompanionCheck.class.getName());
            probe.getMethod("main",String[].class).invoke(null,(Object)args);
            int expected=args[0].equals("linkage")?1:0;
            assert loader.clientLookups==expected:loader.clientLookups;
            System.out.println("  client type lookups="+loader.clientLookups);
            probe.getMethod("legacy").invoke(null);
        }
    }
}""",
    WEAPON + '.CompanionCheck': """
import com.mojang.logging.LogUtils;
import com.verr1.taov.blocks.cannon_companion.*;
import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.world.phys.Vec3;
public class CompanionCheck {
    public static void main(String[] args) throws Exception {
        var entity=new CannonCompanionContraptionEntity();
        var controller=new CannonCompanionBlockEntity();
        entity.turret=controller;
        entity.mount=(ICannonAccess)()->entity;
        var type=entity.getClass();
        exercise(args,entity,controller,type);
    }
    // Run the failing original lookup last so it cannot seed class loading failures for the new path.
    public static void legacy() throws Exception {
        var type=CannonCompanionContraptionEntity.class;
        try {
            type.getMethod("getAngle",float.class);
            throw new AssertionError("legacy reflection unexpectedly succeeded");
        } catch(NoClassDefFoundError expected) {
            assert expected.getMessage().contains("PoseStack");
        }
    }
    private static void exercise(String[] args,CannonCompanionContraptionEntity entity,
                                 CannonCompanionBlockEntity controller,Class<?> type) throws Exception {
        var field=TaovCompanionPose.class.getDeclaredField("FIELDS");
        field.setAccessible(true);
        var cache=(TaovCompanionFieldCache)field.get(null);
        var metadata=cache.get(type);
        boolean method=args[0].equals("valid") || args[0].equals("private");
        boolean valid=method || args[0].equals("noAngle") || args[0].equals("wrongReturn");
        assert metadata.valid()==valid;
        assert (metadata==TaovCompanionFields.INVALID)==!valid;
        float expected=method?23.5f:22.5f;
        for(int i=0;i<1024;i++){
            assert cache.get(type)==metadata;
            entity.isClientSide=false;
            assert TaovCompanionPose.ready(entity)==valid;
            assert TaovCompanionPose.prepare(entity)==valid;
            assert controller.angle==(valid?25:0);
            assert TaovCompanionPose.offset(entity).degrees()==(valid?1:0);
            var forward=TaovCompanionPose.rotate(entity,Vec3.ZERO,.25f,false);
            var reverse=TaovCompanionPose.rotate(entity,Vec3.ZERO,.25f,true);
            assert valid?forward.degrees()==expected && reverse.degrees()==-expected:forward==null && reverse==null;
            var rotation=TaovCompanionPose.rotation(entity);
            assert valid?rotation.yRotation==30:rotation==null;
            assert (TaovCompanionPose.disassembly(entity)!=null)==valid;
            entity.isClientSide=true;
            assert TaovCompanionPose.ready(entity)==valid;
            assert TaovCompanionPose.prepare(entity)==valid;
            entity.prevYaw=-15;entity.yaw=-25;
            TaovCompanionPose.clientFrame(entity);
        }
        assert LogUtils.warnings==(valid?0:1);
        if(args[0].equals("linkage"))assert LogUtils.cause instanceof NoClassDefFoundError;
        if(args[0].equals("wrongField") || args[0].equals("missingField"))
            assert LogUtils.cause instanceof NoSuchFieldException;
        System.out.println("PASS "+args[0]+": no PoseStack, 1024 cycles, warnings="+LogUtils.warnings);
    }
}""",
}


def main():
    output = ROOT / 'build/companion30'
    output.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output) as directory:
        work = Path(directory)
        # PoseStack exists only on javac's classpath. The runtime has no client jars.
        client = work / 'client'
        pose = work / 'PoseStack.java'
        pose.write_text('package com.mojang.blaze3d.vertex; public class PoseStack {}', encoding='utf-8')
        javac = ['javac', '-J-Xmx128m', '-encoding', 'UTF-8', '-proc:none']
        subprocess.run([*javac, '-d', client, pose], check=True)
        sources = list((ROOT / 'src/main/java' / WEAPON.replace('.', '/')).glob('TaovCompanion*.java'))
        for name, body in STUBS.items():
            package, _, simple = name.rpartition('.')
            source = work / (simple + '.java')
            source.write_text(f'package {package};\n{body}', encoding='utf-8')
            sources.append(source)
        classes = work / 'classes'
        subprocess.run([*javac, '-cp', client, '-d', classes, *sources], check=True)
        target = work / 'CannonCompanionContraptionEntity.java'
        original = target.read_text(encoding='utf-8')
        for mode, code in [
            ('valid', original),
            ('private', original.replace('public float getAngle(', 'private float getAngle(')),
            ('noAngle', original.replace('float getAngle(', 'float otherAngle(')),
            ('missingField', original.replace('private float yawOffset;', 'private float otherOffset;')),
            ('wrongReturn', original.replace('float getAngle(', 'double getAngle(')),
            ('linkage', original.replace('private float yawOffset;', f'private {POSE} yawOffset;')),
            ('wrongField', original.replace('private float yawOffset;', 'private double yawOffset;')),
        ]:
            if mode != 'valid':
                target.write_text(code, encoding='utf-8')
                subprocess.run([*javac, '-cp', str(classes) + os.pathsep + str(client), '-d', classes, target], check=True)
            subprocess.run(['java', '-Xmx64m', '-ea', '-cp', classes, WEAPON + '.ServerLoader', mode], check=True)


if __name__ == '__main__':
    main()
