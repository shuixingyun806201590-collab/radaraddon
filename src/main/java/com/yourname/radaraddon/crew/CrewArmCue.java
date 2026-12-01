package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Immutable native pending-round payload. Never sent to a client. UUID binds it to that factory result. */
public record CrewArmCue(String dimension,BlockPos source,long vehicle,UUID body,CrewArmContact contact,long seenAt,Vec3 axis) {
    public static final String KEY="CrewArmCue";
    public CompoundTag save() {
        var n=new CompoundTag();n.putInt("Version",1);n.putString("Dimension",dimension);n.putLong("Source",source.asLong());
        n.putLong("Vehicle",vehicle);n.putUUID("Body",body);n.putLong("Emitter",contact.emitter().asLong());n.putLong("Rf",contact.rf().asLong());
        n.putLong("Ship",contact.ship());n.putInt("Kind",contact.kind());n.putLong("Seen",seenAt);
        n.putDouble("X",contact.point().x);n.putDouble("Y",contact.point().y);n.putDouble("Z",contact.point().z);
        n.putDouble("Dx",axis.x);n.putDouble("Dy",axis.y);n.putDouble("Dz",axis.z);return n;
    }
    public static CrewArmCue read(CompoundTag n) {
        if(n.getInt("Version")!=1||!n.hasUUID("Body")||!n.contains("Dimension",8)||n.getString("Dimension").isBlank())return null;
        for(var k:new String[]{"Source","Vehicle","Emitter","Rf","Ship","Kind","Seen","X","Y","Z","Dx","Dy","Dz"})if(!n.contains(k,99))return null;
        var point=new Vec3(n.getDouble("X"),n.getDouble("Y"),n.getDouble("Z"));var axis=new Vec3(n.getDouble("Dx"),n.getDouble("Dy"),n.getDouble("Dz"));
        if(!CrewArmHead.finite(point)||!CrewArmHead.finite(axis)||axis.lengthSqr()<.5||n.getInt("Kind")<0||n.getInt("Kind")>3)return null;
        return new CrewArmCue(n.getString("Dimension"),BlockPos.of(n.getLong("Source")),n.getLong("Vehicle"),n.getUUID("Body"),
            new CrewArmContact(BlockPos.of(n.getLong("Emitter")),BlockPos.of(n.getLong("Rf")),n.getLong("Ship"),n.getInt("Kind"),point),n.getLong("Seen"),axis.normalize());
    }
    public boolean valid(String dimension,BlockPos source,UUID body,long now) {
        return this.dimension.equals(dimension)&&this.source.equals(source)&&this.body.equals(body)
            &&seenAt>=0&&now>=seenAt&&now-seenAt<=com.yourname.radaraddon.guidance.EmitterWatch.MEMORY_TICKS
            &&(contact.ship()==0||contact.ship()!=vehicle);
    }
}
