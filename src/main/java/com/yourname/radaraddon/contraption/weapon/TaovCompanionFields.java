package com.yourname.radaraddon.contraption.weapon;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Reflected TAOV 0.7.21 members; the metadata never retains a world or entity. */
final class TaovCompanionFields {
    static final TaovCompanionFields UNSUPPORTED=new TaovCompanionFields();
    final Field controller,axis,left,multi,yaw,angle,prevAngle;
    private final MethodHandle interpolated;

    private TaovCompanionFields() {
        controller=axis=left=multi=yaw=angle=prevAngle=null;
        interpolated=null;
    }

    TaovCompanionFields(Class<?> type) throws ReflectiveOperationException {
        controller=field(type,"controllerPos",BlockPos.class);
        axis=field(type,"angleDirection",Direction.class);
        left=field(type,"leftDirection",Direction.class);
        multi=field(type,"multiTurret",boolean.class);
        yaw=field(type,"yawOffset",float.class);
        angle=field(type,"angle",double.class);
        prevAngle=field(type,"prevAngle",double.class);
        // Enumerating methods also resolves applyLocalTransforms(PoseStack, ...), absent on dedicated servers.
        interpolated=MethodHandles.publicLookup().findVirtual(type,"getAngle",MethodType.methodType(float.class,float.class))
                .asType(MethodType.methodType(float.class,Object.class,float.class));
    }
    float interpolatedAngle(Object entity,float partial) throws InvocationTargetException {
        try {return (float)interpolated.invokeExact(entity,partial);}
        catch(Throwable failure) {throw new InvocationTargetException(failure);}
    }
    private static Field field(Class<?> type,String name,Class<?> expected) throws NoSuchFieldException {
        Field result=type.getDeclaredField(name);
        if(result.getType()!=expected || Modifier.isStatic(result.getModifiers()))
            throw new NoSuchFieldException("Expected instance field "+expected.getName()+" "+name+", found "+result);
        result.setAccessible(true);
        return result;
    }
}

