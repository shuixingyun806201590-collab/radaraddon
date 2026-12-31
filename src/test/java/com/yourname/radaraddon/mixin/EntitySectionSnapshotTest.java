package com.yourname.radaraddon.mixin;

import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.Visibility;
import org.junit.Test;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;

public class EntitySectionSnapshotTest {
    private static Stream<EntityAccess> snapshot(Stream<EntityAccess> stream) throws Throwable {
        var mixin = MixinPersistentEntitySectionManagerSnapshot.class;
        var lookup = MethodHandles.privateLookupIn(mixin, MethodHandles.lookup());
        var method = lookup.findStatic(mixin, "radaraddon$snapshot", MethodType.methodType(Stream.class, Stream.class));
        return (Stream<EntityAccess>) method.invokeExact(stream);
    }

    private static EntityAccess member() {
        return (EntityAccess) Proxy.newProxyInstance(EntityAccess.class.getClassLoader(),
                new Class<?>[] { EntityAccess.class }, (self, method, args) -> switch (method.getName()) {
                    case "equals" -> self == args[0];
                    case "hashCode" -> System.identityHashCode(self);
                    case "toString" -> Integer.toHexString(System.identityHashCode(self));
                    default -> throw new AssertionError(method);
                });
    }

    @Test public void callbacksCanRemoveAndAddToTheSameSection() throws Throwable {
        var section = new EntitySection<>(EntityAccess.class, Visibility.TICKING);
        var a = member();
        var b = member();
        var c = member();
        var joined = member();
        section.add(a);
        section.add(b);
        section.add(c);
        section.updateChunkStatus(Visibility.HIDDEN);
        var seen = new ArrayList<EntityAccess>();
        snapshot(section.getEntities()).forEach(e -> {
            seen.add(e);
            if (e == a) {
                section.remove(b);
                section.add(joined);
            }
        });
        assertEquals(List.of(a, b, c), seen);
        assertEquals(List.of(a, c, joined),
                snapshot(section.getEntities()).toList());
    }

    @Test public void emptySectionDoesNotSeeLaterArrivals() throws Throwable {
        var section = new EntitySection<>(EntityAccess.class, Visibility.HIDDEN);
        var snapshot = snapshot(section.getEntities());
        section.add(member());
        assertEquals(0, snapshot.count());
    }
}
