package com.yourname.radaraddon.bread;

import com.yourname.radaraddon.munitions.heavy.HeavyBombEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;

/** Shared acoustic bands. Zero on the wire means the pose has no falling sound. */
public enum BombWhistleTier {
    LIGHT(1, 420, .64f),
    MEDIUM(2, 640, .76f),
    HEAVY(3, 820, .88f),
    SUPER_HEAVY(4, 1050, 1f);

    public final byte wire;
    public final int range;
    public final float gain;

    BombWhistleTier(int wire, int range, float gain) {
        this.wire = (byte) wire;
        this.range = range;
        this.gain = gain;
    }

    public boolean heavyLatch() {
        return this == HEAVY || this == SUPER_HEAVY;
    }

    public static BombWhistleTier fromWire(int code) {
        return switch (code) {
            case 0 -> null;
            case 1 -> LIGHT;
            case 2 -> MEDIUM;
            case 3 -> HEAVY;
            case 4 -> SUPER_HEAVY;
            default -> throw new IllegalArgumentException("Invalid whistle tier " + code);
        };
    }

    public static BombWhistleTier of(Entity entity) {
        if (entity == null) return null;
        var key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (key == null || !"radaraddon".equals(key.getNamespace())) return null;
        return byId(key.getPath(), entity instanceof HeavyBombEntity heavy ? heavy.kind().massKg : 0);
    }

    public static BombWhistleTier byId(String path) {
        return byId(path, 0);
    }

    /** One registered body can represent several masses. Prefer its synchronized payload. */
    public static BombWhistleTier byId(String path, int massKg) {
        if (path == null) return null;
        if (path.startsWith("radaraddon:")) path = path.substring("radaraddon:".length());
        return switch (path) {
            case "kg110_bomb", "kg110_bomb_compact", "kg240_bomb", "fire250_bomb", "cluster250_bomb",
                    "highresistancebombtanshe", "fire_bombtanshe", "bombtanshe" -> LIGHT;
            case "medium_bombtanshe", "kg540_bomb", "fire500_bomb", "cluster500_bomb", "jdam_1tanshe",
                    "glidebombtanshe", "clusterbombtanshe" -> MEDIUM;
            case "kg870_bomb", "fire1000_bomb", "cluster1000_bomb", "jdam_2_tanshe",
                    "earthpenetratorbombtanshe" -> HEAVY;
            case "heavy_bomb" -> massKg >= 3000 ? SUPER_HEAVY : HEAVY;
            case "nuclearbombtanshe" -> SUPER_HEAVY;
            default -> null;
        };
    }
}
