package com.yourname.radaraddon.mixin;

import java.net.URL;
import java.net.URLClassLoader;
import org.junit.Test;
import static org.junit.Assert.*;

public class WheelChunkGuardTest {
    @Test public void resourceGateAndExplicitOptOutDoNotRequireModList() throws Exception {
        String key = "radaraddon.disableGearworkChunkGuard";
        String old = System.getProperty(key);
        try {
            System.clearProperty(key);
            assertFalse(enabled(false));
            assertTrue(enabled(true));
            System.setProperty(key, "true");
            assertFalse(enabled(true));
        } finally {
            if (old == null) System.clearProperty(key);
            else System.setProperty(key, old);
        }
    }

    private boolean enabled(boolean installed) throws Exception {
        String plugin = RadarMixinPlugin.class.getName();
        String target = "com.verr1.gearwork.content.wheel.GearworkWheelBlockEntityBase";
        URL classes = RadarMixinPlugin.class.getProtectionDomain().getCodeSource().getLocation();
        try (var isolated = new URLClassLoader(new URL[]{classes}, getClass().getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.equals(plugin)) return findClass(name);
                return super.loadClass(name, resolve);
            }
            @Override public URL getResource(String name) {
                if (name.equals(target.replace('.', '/') + ".class")) return installed ? classes : null;
                return super.getResource(name);
            }
        }) {
            var type = isolated.loadClass(plugin);
            Object instance = type.getConstructor().newInstance();
            return (boolean) type.getMethod("shouldApplyMixin", String.class, String.class)
                    .invoke(instance, target, "vs.MixinGearworkWheelChunkGuard");
        }
    }
}
