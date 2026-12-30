package com.yourname.radaraddon.weaponecho;

import java.util.UUID;

/** Common wire fields of a pooled server sample and an immutable decoded client row. */
public interface WeaponEchoPose {
    UUID id();
    int typeId();
    double x();
    double y();
    double z();
    float vx();
    float vy();
    float vz();
    float yRot();
    float xRot();
    byte flags();
    byte whistleTier();

    default boolean valid() {
        return id() != null && typeId() >= 0 && WeaponEchoPolicy.validPosition(x(), y(), z())
                && Float.isFinite(vx()) && Float.isFinite(vy()) && Float.isFinite(vz())
                && Float.isFinite(yRot()) && Float.isFinite(xRot()) && (flags() & ~1) == 0
                && whistleTier() >= 0 && whistleTier() <= 4;
    }

    default WeaponEchoRow snapshot() {
        return new WeaponEchoRow(id(), typeId(), x(), y(), z(), vx(), vy(), vz(), yRot(), xRot(), flags(), whistleTier());
    }
}
