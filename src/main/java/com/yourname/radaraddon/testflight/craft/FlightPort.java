package com.yourname.radaraddon.testflight.craft;

import java.lang.reflect.Field;

/** Resolve optional ControlCraft members at discovery, never reflectively search per physics step. */
final class FlightPort {
    final Object field;
    final Field value,expiry;
    FlightPort(Object part,String name) throws ReflectiveOperationException {
        field=part.getClass().getField(name).get(part);
        value=field.getClass().getField("radar$pilotDemand");
        expiry=field.getClass().getField("radar$pilotExpiry");
    }
    void push(double v,long end) throws IllegalAccessException {
        if(!Double.isFinite(v))throw new IllegalArgumentException("nonfinite flight output");
        value.set(field,v);
        expiry.setLong(field,end);
    }
    void clear() throws IllegalAccessException {
        expiry.setLong(field,0);
        value.set(field,null);
    }
}
