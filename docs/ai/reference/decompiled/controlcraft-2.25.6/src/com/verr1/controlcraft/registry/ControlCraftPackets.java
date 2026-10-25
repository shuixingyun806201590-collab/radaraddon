package com.verr1.controlcraft.registry;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import com.verr1.controlcraft.foundation.network.packets.GenericClientPacket;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.CimulinkCompilePacket;
import com.verr1.controlcraft.foundation.network.packets.specific.CimulinkLinkPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.CircuitSettingsPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ClientboundFieldSyncPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.CodeUploadPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.CodeUploadRequestPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerAuthorityReleasePacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerAuthorityRequestPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerAuthoritySyncPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerClientNetworkPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerSyncPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ControlChairInputPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.LazyRequestBlockEntitySyncPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.ReceiveLatestWorldPosPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.RemotePacket;
import com.verr1.controlcraft.foundation.network.packets.specific.RequestClientboundFieldSyncPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.SyncBlockEntityClientPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.SyncBlockEntityServerPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.TerminalSettingsPacket;
import com.verr1.controlcraft.foundation.network.packets.specific.tweak.TweakControllerFullAxisPacket;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.NetworkEvent.Context;
import net.minecraftforge.network.NetworkRegistry.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor.TargetPoint;
import net.minecraftforge.network.simple.SimpleChannel;

public enum ControlCraftPackets {
   BLOCK_BOUND_CLIENT(BlockBoundClientPacket.class, BlockBoundClientPacket::new, NetworkDirection.PLAY_TO_CLIENT),
   GENERIC_CLIENT(GenericClientPacket.class, GenericClientPacket::new, NetworkDirection.PLAY_TO_CLIENT),
   SYNC_BLOCKENTITY_CLIENT(SyncBlockEntityClientPacket.class, SyncBlockEntityClientPacket::new, NetworkDirection.PLAY_TO_CLIENT),
   RECEIVE_LATEST_WORLD_POS(ReceiveLatestWorldPosPacket.class, ReceiveLatestWorldPosPacket::new, NetworkDirection.PLAY_TO_CLIENT),
   CODE_UPLOAD_REQUEST(CodeUploadRequestPacket.class, CodeUploadRequestPacket::new, NetworkDirection.PLAY_TO_CLIENT),
   COMPUTER_SYNC(ComputerSyncPacket.class, ComputerSyncPacket::new, NetworkDirection.PLAY_TO_CLIENT),
   COMPUTER_AUTHORITY_SYNC(ComputerAuthoritySyncPacket.class, ComputerAuthoritySyncPacket::new, NetworkDirection.PLAY_TO_CLIENT),
   CLIENTBOUND_FIELD_SYNC(ClientboundFieldSyncPacket.class, ClientboundFieldSyncPacket::new, NetworkDirection.PLAY_TO_CLIENT),
   GENERIC_SERVER(GenericServerPacket.class, GenericServerPacket::new, NetworkDirection.PLAY_TO_SERVER),
   REQUEST_CLIENTBOUND_FIELD_SYNC(RequestClientboundFieldSyncPacket.class, RequestClientboundFieldSyncPacket::new, NetworkDirection.PLAY_TO_SERVER),
   COMPUTER_AUTHORITY_REQUEST(ComputerAuthorityRequestPacket.class, ComputerAuthorityRequestPacket::new, NetworkDirection.PLAY_TO_SERVER),
   COMPUTER_AUTHORITY_RELEASE(ComputerAuthorityReleasePacket.class, ComputerAuthorityReleasePacket::new, NetworkDirection.PLAY_TO_SERVER),
   COMPUTER_CLIENT_NETWORK(ComputerClientNetworkPacket.class, ComputerClientNetworkPacket::new, NetworkDirection.PLAY_TO_SERVER),
   BLOCK_BOUND_SERVER(BlockBoundServerPacket.class, BlockBoundServerPacket::new, NetworkDirection.PLAY_TO_SERVER),
   TERMINAL_SETTINGS_(TerminalSettingsPacket.class, TerminalSettingsPacket::new, NetworkDirection.PLAY_TO_SERVER),
   REQUEST_SYNC(LazyRequestBlockEntitySyncPacket.class, LazyRequestBlockEntitySyncPacket::new, NetworkDirection.PLAY_TO_SERVER),
   SYNC_BLOCKENTITY_SERVER(SyncBlockEntityServerPacket.class, SyncBlockEntityServerPacket::new, NetworkDirection.PLAY_TO_SERVER),
   REMOTE(RemotePacket.class, RemotePacket::new, NetworkDirection.PLAY_TO_SERVER),
   CIMULINK_LINK(CimulinkLinkPacket.class, CimulinkLinkPacket::new, NetworkDirection.PLAY_TO_SERVER),
   CIMULINK_COMPILE(CimulinkCompilePacket.class, CimulinkCompilePacket::new, NetworkDirection.PLAY_TO_SERVER),
   CIRCUIT_SETTINGS(CircuitSettingsPacket.class, CircuitSettingsPacket::new, NetworkDirection.PLAY_TO_SERVER),
   CONTROL_CHAIR_INPUT(ControlChairInputPacket.class, ControlChairInputPacket::new, NetworkDirection.PLAY_TO_SERVER),
   TWEAK_FULL_PRECISION(TweakControllerFullAxisPacket.class, TweakControllerFullAxisPacket::new, NetworkDirection.PLAY_TO_SERVER),
   CODE_UPLOAD(CodeUploadPacket.class, CodeUploadPacket::new, NetworkDirection.PLAY_TO_SERVER);

   public static final String NETWORK_VERSION = "1.5";
   private static SimpleChannel channel;
   private final ControlCraftPackets.PacketType<?> packetType;

   private <T extends SimplePacketBase> ControlCraftPackets(Class<T> type, Function<FriendlyByteBuf, T> factory, NetworkDirection direction) {
      this.packetType = new ControlCraftPackets.PacketType<>(type, factory, direction);
   }

   public static void registerPackets() {
      channel = ChannelBuilder.named(new ResourceLocation("vscontrolcraft", "vscontrolcraft_channel"))
         .networkProtocolVersion(() -> "1.5")
         .clientAcceptedVersions("1.5"::equals)
         .serverAcceptedVersions("1.5"::equals)
         .simpleChannel();

      for (ControlCraftPackets packet : values()) {
         packet.packetType.register();
      }
   }

   public static SimpleChannel getChannel() {
      return channel;
   }

   public static void sendToNear(Level world, BlockPos pos, int range, Object message) {
      getChannel()
         .send(
            PacketDistributor.NEAR
               .with(TargetPoint.p((double)pos.m_123341_(), (double)pos.m_123342_(), (double)pos.m_123343_(), (double)range, world.m_46472_())),
            message
         );
   }

   public static <MSG> void sendToPlayer(MSG message, ServerPlayer player) {
      channel.send(PacketDistributor.PLAYER.with(() -> player), message);
   }

   private static class PacketType<T extends SimplePacketBase> {
      private static int index = 0;
      private final BiConsumer<T, FriendlyByteBuf> encoder = SimplePacketBase::write;
      private final Function<FriendlyByteBuf, T> decoder;
      private final BiConsumer<T, Supplier<Context>> handler;
      private final Class<T> type;
      private final NetworkDirection direction;

      private PacketType(Class<T> type, Function<FriendlyByteBuf, T> factory, NetworkDirection direction) {
         this.decoder = factory;
         this.handler = (packet, contextSupplier) -> {
            Context context = contextSupplier.get();
            if (packet.handle(context)) {
               context.setPacketHandled(true);
            }
         };
         this.type = type;
         this.direction = direction;
      }

      private void register() {
         ControlCraftPackets.getChannel()
            .messageBuilder(this.type, index++, this.direction)
            .encoder(this.encoder)
            .decoder(this.decoder)
            .consumerNetworkThread(this.handler)
            .add();
      }
   }
}
