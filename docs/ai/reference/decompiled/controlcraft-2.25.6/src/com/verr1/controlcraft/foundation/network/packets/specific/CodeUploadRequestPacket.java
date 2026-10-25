package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.items.CircuitCompilerItem;
import com.verr1.controlcraft.content.items.LuaCompilerItem;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MinecraftUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent.Context;

public class CodeUploadRequestPacket extends SimplePacketBase {
   private final String name;
   private final CodeUploadRequestPacket.Type type;

   public CodeUploadRequestPacket(String name, CodeUploadRequestPacket.Type type) {
      this.name = name;
      this.type = type;
   }

   public CodeUploadRequestPacket(FriendlyByteBuf buf) {
      this.name = buf.m_130277_();
      this.type = (CodeUploadRequestPacket.Type)buf.m_130066_(CodeUploadRequestPacket.Type.class);
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130070_(this.name);
      buffer.m_130068_(this.type);
   }

   @OnlyIn(Dist.CLIENT)
   public boolean handle(Context context) {
      context.enqueueWork(() -> {
         try {
            CompoundTag tag = this.type == CodeUploadRequestPacket.Type.CIRCUIT ? CircuitCompilerItem.loadTag(this.name) : LuaCompilerItem.loadTag(this.name);
            CodeUploadPacket cup = new CodeUploadPacket(this.type, tag, this.name);
            ControlCraftPackets.getChannel().sendToServer(cup);
         } catch (Exception var3) {
            MinecraftUtils.sendClientMessage(var3.getMessage());
         }
      });
      return true;
   }

   public static enum Type {
      CIRCUIT,
      LUACUIT;
   }
}
