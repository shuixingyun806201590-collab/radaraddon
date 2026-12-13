package com.yourname.radaraddon.contraption.weapon;

import net.minecraft.client.Minecraft;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ContraptionHandlerClient;
import com.simibubi.create.content.contraptions.sync.ContraptionInteractionPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;

/** Loaded only by the client packet handler. */
public final class WeaponClient {
    private WeaponClient() {}
    public static void apply(WeaponSnapshot snapshot) {
        ContraptionWeapons.apply(Minecraft.getInstance().level,snapshot);
    }
    public static boolean replaceNative(Object message) throws ReflectiveOperationException {
        if(!(message instanceof ContraptionInteractionPacket))return false;
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null)return false;
        int id=(Integer)field(message,"target");
        if(!(mc.level.getEntity(id) instanceof AbstractContraptionEntity entity))return false;
        BlockPos local=(BlockPos)field(message,"localPos");
        WeaponMount mount=ContraptionWeapons.interactionAt(entity,local);
        if(mount==null)return false;
        InteractionHand hand=(InteractionHand)field(message,"interactionHand");
        if(hand==null)return true;
        var ray=ContraptionHandlerClient.getRayInputs(mc.player);
        // Reuse Create + installed VS ray transformation, retaining its nearest-block result.
        var hit=ContraptionHandlerClient.rayTraceContraption(ray.getFirst(),ray.getSecond(),entity);
        if(hit!=null && hit.getBlockPos().equals(local))
            WeaponNetwork.click(new WeaponClick(new WeaponAddress(entity.getId(),entity.getUUID(),local),hand,hit.getDirection(),hit.getLocation()));
        return true; // This cell never also emits Create's ID-only packet.
    }
    private static Object field(Object packet,String name) throws ReflectiveOperationException {
        var field=ContraptionInteractionPacket.class.getDeclaredField(name);field.setAccessible(true);return field.get(packet);
    }
}

