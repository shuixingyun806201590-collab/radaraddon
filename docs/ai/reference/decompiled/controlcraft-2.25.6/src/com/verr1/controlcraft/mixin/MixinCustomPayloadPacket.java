package com.verr1.controlcraft.mixin;

import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin({ClientboundCustomPayloadPacket.class})
public class MixinCustomPayloadPacket {
}
