package com.verr1.taov.mixin.debug;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin({ClientboundCustomPayloadPacket.class})
public class MixinCustomPayloadPacket {
   @Redirect(
      method = {"<init>(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/network/FriendlyByteBuf;)V"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/network/FriendlyByteBuf;writerIndex()I"
      )
   )
   int printStackTrace(FriendlyByteBuf buffer) {
      int size = buffer.readableBytes();
      if (size > 1048576) {
         this.printOversizedPayloadStack(buffer);
      }

      return size;
   }

   @Redirect(
      method = {"<init>(Lnet/minecraft/network/FriendlyByteBuf;)V"},
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/network/FriendlyByteBuf;readableBytes()I"
      )
   )
   int printStackTrace2(FriendlyByteBuf buffer) {
      int size = buffer.readableBytes();
      if (size > 1048576) {
         this.printOversizedPayloadStack(buffer);
      }

      return size;
   }

   private void printOversizedPayloadStack(FriendlyByteBuf data) {
      StackTraceElement[] stackTrace = Thread.currentThread().getStackTrace();
      StringBuilder sb = new StringBuilder("\n[CustomPayload Debug] Oversized packet detected! Call stack:\n");

      for (int i = 4; i < stackTrace.length && i < 15; i++) {
         StackTraceElement element = stackTrace[i];
         if (!element.getClassName().startsWith("java.lang.Thread") && !element.getClassName().startsWith("your.mixins.packet")) {
            sb.append("\t").append(element).append("\n");
         }
      }

      System.err.println(sb);
      System.err.println("Payload size: " + data.readableBytes() + " bytes");
      if (data.readableBytes() > 0) {
         int bytesToDump = Math.min(data.readableBytes(), 128);
         byte[] partialData = new byte[bytesToDump];
         data.getBytes(data.readerIndex(), partialData);
         System.err.println("First 128 bytes (hex): " + bytesToHex(partialData));
      }
   }

   private static String bytesToHex(byte[] bytes) {
      StringBuilder sb = new StringBuilder();

      for (byte b : bytes) {
         sb.append(String.format("%02X ", b));
      }

      return sb.toString().trim();
   }
}
