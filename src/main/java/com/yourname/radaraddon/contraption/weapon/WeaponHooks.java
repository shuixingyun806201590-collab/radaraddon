package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Reflection entry point: foreign transformed classes have no static link to our implementation classes. */
public final class WeaponHooks {
    private WeaponHooks() {}
    public static Object invoke(String operation,Object self,Object a,Object b,Object c,Object d)
            throws ReflectiveOperationException {
        return switch(operation) {
            case "tick" -> {ContraptionWeapons.tick((AbstractContraptionEntity)self);yield null;}
            case "admit" -> {ContraptionWeapons.admit((AbstractContraptionEntity)self);yield null;}
            case "flush" -> {ContraptionWeapons.flush((AbstractContraptionEntity)self,false);yield null;}
            case "forget" -> {ContraptionWeapons.forget((AbstractContraptionEntity)self);yield null;}
            case "invalidate" -> {ContraptionWeapons.invalidate((AbstractContraptionEntity)self);yield null;}
            case "interact" -> ContraptionWeapons.interact((AbstractContraptionEntity)self,(Player)a,(BlockPos)b,(InteractionHand)c,(Direction)d);
            case "dirty" -> ContraptionWeapons.changed((BlockEntity)self);
            case "sendClick" -> WeaponClient.replaceNative(self);
            case "storage" -> self instanceof BlockEntity be && ContraptionWeapons.supported(be.getBlockState());
            case "prepare" -> TaovCompanionPose.prepare((AbstractContraptionEntity)self);
            case "offset" -> TaovCompanionPose.offset((AbstractContraptionEntity)self);
            case "rotate" -> TaovCompanionPose.rotate((AbstractContraptionEntity)self,(Vec3)a,(Float)b,false);
            case "reverse" -> TaovCompanionPose.rotate((AbstractContraptionEntity)self,(Vec3)a,(Float)b,true);
            case "rotation" -> TaovCompanionPose.rotation((AbstractContraptionEntity)self);
            case "disassembly" -> TaovCompanionPose.disassembly((AbstractContraptionEntity)self);
            default -> throw new IllegalArgumentException("Unknown contraption weapon hook "+operation);
        };
    }
}

