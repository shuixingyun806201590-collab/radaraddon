package com.yourname.radaraddon.mixin;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Architectury Forge 9.2.14 only. Registration uses plain HashMaps, and its
 * login packet copies keySet via toArray before writing the channel count. */
@Pseudo
@Mixin(targets="dev.architectury.networking.forge.NetworkManagerImpl", remap=false)
abstract class MixinArchitecturyLogin {
    // Both receiver tables and both transformer tables. Keep the original map
    // objects because the event handlers already hold references to them.
    @Redirect(method={"registerC2SReceiver","registerS2CReceiver"}, require=4, allow=4,
            at=@At(value="INVOKE",target="Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private static Object radaraddon$registerChannel(Map<Object,Object> map, Object id, Object receiver) {
        synchronized (map) {
            return map.put(id,receiver);
        }
    }

    @Redirect(method="sendSyncPacket", require=1, allow=1,
            at=@At(value="INVOKE",target="Ljava/util/Map;keySet()Ljava/util/Set;"))
    private static Set<?> radaraddon$loginChannels(Map<?,?> map) {
        // A damaged size counter can pad HashMap.keySet().toArray() with nulls.
        // Count actual keys, never the advertised size. Preserve iteration order.
        Set<Object> ids=new LinkedHashSet<>();
        int expected;
        synchronized (map) {
            expected=map.size();
            for (Object id:map.keySet()) if (id!=null) ids.add(id);
        }
        if (ids.size()!=expected)
            org.slf4j.LoggerFactory.getLogger("radaraddon").warn(
                    "[architectury-login] Receiver table reports {} entries, sending {} valid channel IDs",
                    expected,ids.size());
        return ids;
    }
}
