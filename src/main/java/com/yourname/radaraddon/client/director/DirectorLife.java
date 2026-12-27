package com.yourname.radaraddon.client.director;

import com.google.gson.JsonObject;
import com.yourname.radaraddon.director.NativeBreak;
import net.minecraft.world.phys.Vec3;
import java.util.*;

import static com.yourname.radaraddon.client.director.DirectorJson.*;

/** The take clock controls visibility. The server clock is retained only for auditing. */
record DirectorLife(int tick, String type, long ship, String entity, String detail, Vec3 point) {
    static final int LIMIT = 8192;
    static boolean known(String name) {
        return switch (name) {
            case "PART_BREAK", "PART_DETACH", "TURRET_EJECT", "COOKOFF", "NATIVE_FX_CUE" -> true;
            default -> false;
        };
    }

    static CaptureEvent event(int tick, NativeBreak source) {
        return new CaptureEvent(tick, source.kind(), out -> {
            out.name("shipId").value(source.ship()).name("serverTick").value(source.tick());
            if (source.entity() != null && !source.entity().isEmpty()) out.name("entity").value(source.entity());
            if (source.detail() != null && !source.detail().isEmpty()) out.name("detail").value(source.detail());
            CaptureEvent.vector(out, "pos", source.x(), source.y(), source.z());
        });
    }

    static DirectorLife read(JsonObject o) {
        String type = text(o,"type");
        String uuid = o.has("entity") ? UUID.fromString(text(o,"entity")).toString() : "";
        return new DirectorLife(integer(o,"t",0,5999), type, o.get("shipId").getAsLong(), uuid,
                o.has("detail") ? o.get("detail").getAsString() : "", vector(o,"pos",30_000_000));
    }
}
