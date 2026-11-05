package com.yourname.radaraddon.antimissile;

import com.yourname.radaraddon.aps.ApsInterceptorGuidance;
import com.yourname.radaraddon.bread.entity.PortableantimissilemissiletansheEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * RIM-7 Sea Sparrow (user 11-05: medium anti-missile, its own weapon, "套便携反导弹放大"). It is the bread portable
 * anti-missile interceptor: same tick, trail, ApsInterceptorGuidance, fuse and kill; the class name keeps "portableantimissile"
 * and the entity id "portableantimissilemissile": ApsInterceptorGuidance / IncomingMunitionFilter.isInterceptor, MissileBurnout,
 * AirDefenseTier and FcrStrikeTracker all recognise our own interceptor by those substrings. Only the look (RIM-7 mesh) and the range scale differ.
 */
public class SeaSparrowPortableantimissileEntity extends PortableantimissilemissiletansheEntity {
    /** RIM-7 against RAM, roughly 2x reach in public figures: twice the interceptor's 400 m seek and 12 s life. */
    public static final double RANGE_SCALE = 2.0;

    public SeaSparrowPortableantimissileEntity(EntityType<? extends PortableantimissilemissiletansheEntity> type, Level level) {
        super(type, level);
        getPersistentData().putDouble(ApsInterceptorGuidance.NBT_RANGE_SCALE, RANGE_SCALE);
    }
}
