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
    static final TaovCompanionFields INVALID=new TaovCompanionFields();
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
        interpolated=angleReader(type);
    }
    boolean valid(){return this!=INVALID;}

    // Exact lookups avoid resolving unrelated client method signatures on the server.
    private static MethodHandle angleReader(Class<?> type) {
        MethodType signature=MethodType.methodType(float.class,float.class);
        try {
            MethodHandle reader;
            try {reader=MethodHandles.publicLookup().findVirtual(type,"getAngle",signature);}
            catch(IllegalAccessException | NoSuchMethodException unavailable) {
                reader=MethodHandles.privateLookupIn(type,MethodHandles.lookup()).findVirtual(type,"getAngle",signature);
            }
            return reader.asType(signature.insertParameterTypes(0,Object.class));
        } catch(ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }
    float interpolatedAngle(Object entity,float partial) throws InvocationTargetException, IllegalAccessException {
        if(interpolated==null) {
            double prev=prevAngle.getDouble(entity);
            return (float)(prev+(angle.getDouble(entity)-prev)*partial);
        }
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

