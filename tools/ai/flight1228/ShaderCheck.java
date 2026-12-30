package com.yourname.radaraddon.client;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import net.minecraftforge.event.TickEvent;

import static com.yourname.radaraddon.client.ShaderPipelineCompat.*;

/** Run in a fresh JVM with the named Forge classpath. No game, GL context or Oculus needed. */
public final class ShaderCheck {
    private static ShaderCheck api = new ShaderCheck();
    private static int queries, names;
    private boolean active, shadow, fail;
    private String name = "BSL.zip";

    public static ShaderCheck getInstance() { return api; }
    public boolean isShaderPackInUse() {
        queries++;
        if (fail) throw new IllegalStateException("reload");
        return active;
    }
    public boolean isRenderingShadowPass() { return shadow; }
    public static String getCurrentPackName() { names++; return api.name; }

    private static void set(String key, Object value) throws ReflectiveOperationException {
        Field f = ShaderPipelineCompat.class.getDeclaredField(key);
        f.setAccessible(true);
        f.set(null, value);
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void main(String[] args) throws Throwable {
        set("irisKnown", true);
        check(!packInUse() && !confirmedPackInUse() && !shadowPass(), "absent");
        set("irisLoaded", true);
        set("apiKnown", true);
        check(packInUse() && !confirmedPackInUse() && !shadowPass(), "incompatible");

        var lookup = MethodHandles.lookup();
        MethodHandles.privateLookupIn(ShaderPipelineCompat.class, lookup)
                .findStatic(ShaderPipelineCompat.class, "bindApi", MethodType.methodType(void.class, Class.class))
                .invokeExact(ShaderCheck.class);
        set("packName", lookup.findStatic(ShaderCheck.class, "getCurrentPackName", MethodType.methodType(String.class)));
        set("packNameKnown", true);
        check(!packInUse(), "before first frame");
        api.active = true;
        check(confirmedPackInUse(), "switch without frame events");

        var start = new TickEvent.RenderTickEvent(TickEvent.Phase.START, 0);
        var end = new TickEvent.RenderTickEvent(TickEvent.Phase.END, 0);
        queries = 0;
        renderTick(start);
        check(queries == 0, "lazy");
        for (int i = 0; i < 10_000; i++)
            check(packInUse() && confirmedPackInUse() && emissivePack(), "active BSL");
        check(queries == 1 && names == 1, "one sample");
        check(!shadowPass(), "world");
        api.shadow = true;
        check(shadowPass(), "same frame shadow");
        renderTick(end);
        api.active = false;
        api.name = "other.zip";
        check(confirmedPackInUse() && emissivePack() && queries == 1 && names == 1, "client tick shares both samples");

        api = new ShaderCheck();
        api.active = true;
        api.name = "other.zip";
        renderTick(start);
        check(confirmedPackInUse() && !emissivePack() && !shadowPass(), "changed pack");
        api.active = false;
        var other = new java.util.concurrent.FutureTask<>(() -> {
            boolean sawOff = !packInUse();
            api.active = true;
            api.name = "BSL.zip";
            return sawOff && emissivePack();
        });
        new Thread(other).start();
        check(other.get() && packInUse() && !emissivePack(), "off-thread query does not read or replace the frame");
        renderTick(end);
        api.active = false;
        check(packInUse(), "client tick retains render thread sample");
        renderTick(start);
        check(!packInUse(), "switch on next render start");
        renderTick(end);

        api.fail = true;
        renderTick(start);
        check(packInUse() && !confirmedPackInUse(), "transient failure");
        renderTick(end);
        api.fail = false;
        set("isShadowPass", null);
        renderTick(start);
        check(!packInUse() && !shadowPass(), "recovered, optional shadow API absent");
        renderTick(end);
        System.out.println("PASS shader frame cache, fallback, reload, shadow and frame-independent queries");
    }
}
