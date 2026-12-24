package com.yourname.radaraddon.contraption.weapon;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Reflected TAOV 0.7.21 members; the metadata never retains a world or entity. */
final class TaovCompanionFields {
    final Field controller,axis,left,multi,yaw,angle,prevAngle;
    final Method interpolated;
    TaovCompanionFields(Class<?> type) throws ReflectiveOperationException {
        controller=field(type,"controllerPos");axis=field(type,"angleDirection");
        left=field(type,"leftDirection");multi=field(type,"multiTurret");
        yaw=field(type,"yawOffset");angle=field(type,"angle");prevAngle=field(type,"prevAngle");
        interpolated=type.getMethod("getAngle",float.class);
    }
    private static Field field(Class<?> type,String name) throws NoSuchFieldException {
        Field result=type.getDeclaredField(name);result.setAccessible(true);return result;
    }
}

