package com.verr1.controlcraft.content.links.connector;

import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkPorts;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.links.BlockPort;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.remote.RemotePort;
import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.ConstraintClusterUtil;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public class EasyConnectorBlockEntity extends OnShipBlockEntity {
   public static final NetworkKey CONNECT = NetworkKey.create("connect");
   public static final NetworkKey DISCONNECT = NetworkKey.create("disconnect");
   public static final NetworkKey INFO = NetworkKey.create("status");

   public EasyConnectorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.buildRegistry(INFO)
         .withBasic(SerializePort.of(this::getLinkStatus, $ -> {
         }, EasyConnectorBlockEntity.Status.STATUS))
         .withClient(new ClientBuffer<>(EasyConnectorBlockEntity.Status.STATUS, EasyConnectorBlockEntity.Status.class))
         .register();
      this.panel()
         .register(CONNECT, RemotePort.of(EasyConnectorBlockEntity.ConnectionStatus.class, this::connect, EasyConnectorBlockEntity.ConnectionStatus.CS));
      this.panel()
         .register(DISCONNECT, RemotePort.of(EasyConnectorBlockEntity.ConnectionStatus.class, this::disconnect, EasyConnectorBlockEntity.ConnectionStatus.CS));
   }

   public Stream<CimulinkPorts> linkStorages() {
      return ConstraintClusterUtil.clusterOf(this.getShipOrGroundID())
         .stream()
         .map(ConstraintClusterUtil::getShipOf)
         .filter(Optional::isPresent)
         .flatMap(Optional::stream)
         .map(CimulinkPorts::getOrCreate);
   }

   public Set<WorldBlockPos> getLinkPositions() {
      return this.linkStorages().flatMap(b -> b.getAll().stream()).collect(Collectors.toSet());
   }

   public EasyConnectorBlockEntity.Status getLinkStatus() {
      Set<WorldBlockPos> wbp = this.getLinkPositions();
      return new EasyConnectorBlockEntity.Status(
         wbp.stream().map(EasyConnectorBlockEntity.LinkStatus::of).filter(Objects::nonNull).toList(), EasyConnectorBlockEntity.ConnectionStatus.of(wbp)
      );
   }

   public void connect(EasyConnectorBlockEntity.ConnectionStatus cs) {
      this.connect(cs.outputPos(), cs.outputName(), cs.inputPos(), cs.inputName());
   }

   public void disconnect(EasyConnectorBlockEntity.ConnectionStatus cs) {
      this.disconnect(cs.outputPos(), cs.outputName(), cs.inputPos(), cs.inputName());
   }

   public void connect(WorldBlockPos out, String outName, WorldBlockPos in, String inName) {
      try {
         BlockLinkPort.of(out).ifPresent(o -> o.connectTo(outName, in, inName));
      } catch (IllegalArgumentException var6) {
      }
   }

   public void disconnect(WorldBlockPos out, String outName, WorldBlockPos in, String inName) {
      try {
         BlockLinkPort.of(out).ifPresent(o -> o.disconnectOutput(outName, new BlockPort(in, inName)));
      } catch (IllegalArgumentException var6) {
      }
   }

   public static record ConnectionStatus(WorldBlockPos outputPos, WorldBlockPos inputPos, String outputName, String inputName) {
      public static final Serializer<WorldBlockPos> POS = SerializeUtils.of(WorldBlockPos::serialize, WorldBlockPos::deserialize);
      public static final Serializer<EasyConnectorBlockEntity.ConnectionStatus> CS = SerializeUtils.of(
         EasyConnectorBlockEntity.ConnectionStatus::serialize, EasyConnectorBlockEntity.ConnectionStatus::deserialize
      );

      public static List<EasyConnectorBlockEntity.ConnectionStatus> of(Set<WorldBlockPos> blps) {
         return blps.stream()
            .map(b -> BlockLinkPort.of(b).orElse(null))
            .filter(Objects::nonNull)
            .flatMap(
               blp -> blp.backwardLinks()
                     .entrySet()
                     .stream()
                     .filter(e -> blps.contains(e.getValue().pos()))
                     .map(e -> new EasyConnectorBlockEntity.ConnectionStatus(e.getValue().pos(), blp.pos(), e.getValue().portName(), e.getKey()))
            )
            .toList();
      }

      public CompoundTag serialize() {
         return new CompoundTagBuilder()
            .withCompound("outputPos", POS.serialize(this.outputPos))
            .withCompound("inputPos", POS.serialize(this.inputPos))
            .withCompound("outputName", SerializeUtils.STRING.serialize(this.outputName))
            .withCompound("inputName", SerializeUtils.STRING.serialize(this.inputName))
            .build();
      }

      public static EasyConnectorBlockEntity.ConnectionStatus deserialize(CompoundTag tag) {
         return new EasyConnectorBlockEntity.ConnectionStatus(
            POS.deserialize(tag.m_128469_("outputPos")),
            POS.deserialize(tag.m_128469_("inputPos")),
            SerializeUtils.STRING.deserialize(tag.m_128469_("outputName")),
            SerializeUtils.STRING.deserialize(tag.m_128469_("inputName"))
         );
      }
   }

   public static record LinkStatus(List<String> inputNames, List<String> outputNames, WorldBlockPos pos, String name) {
      public static final Serializer<List<String>> STRING_LIST = SerializeUtils.ofList(SerializeUtils.STRING);
      public static final Serializer<WorldBlockPos> POS = SerializeUtils.of(WorldBlockPos::serialize, WorldBlockPos::deserialize);
      public static final Serializer<EasyConnectorBlockEntity.LinkStatus> LS = SerializeUtils.of(
         EasyConnectorBlockEntity.LinkStatus::serialize, EasyConnectorBlockEntity.LinkStatus::deserialize
      );

      @Nullable
      public static EasyConnectorBlockEntity.LinkStatus of(WorldBlockPos pos) {
         BlockLinkPort blp = BlockLinkPort.of(pos).orElse(null);
         return blp == null
            ? null
            : new EasyConnectorBlockEntity.LinkStatus(List.copyOf(blp.inputsNamesExcludeSignals()), List.copyOf(blp.outputsNames()), pos, blp.name());
      }

      public CompoundTag serialize() {
         return new CompoundTagBuilder()
            .withCompound("inputNames", STRING_LIST.serialize(this.inputNames))
            .withCompound("outputNames", STRING_LIST.serialize(this.outputNames))
            .withCompound("pos", POS.serialize(this.pos))
            .withCompound("name", SerializeUtils.STRING.serialize(this.name))
            .build();
      }

      public static EasyConnectorBlockEntity.LinkStatus deserialize(CompoundTag tag) {
         return new EasyConnectorBlockEntity.LinkStatus(
            STRING_LIST.deserialize(tag.m_128469_("inputNames")),
            STRING_LIST.deserialize(tag.m_128469_("outputNames")),
            POS.deserialize(tag.m_128469_("pos")),
            SerializeUtils.STRING.deserialize(tag.m_128469_("name"))
         );
      }
   }

   public static record Status(List<EasyConnectorBlockEntity.LinkStatus> allCimulinks, List<EasyConnectorBlockEntity.ConnectionStatus> allConnections) {
      public static final EasyConnectorBlockEntity.Status EMPTY = new EasyConnectorBlockEntity.Status(List.of(), List.of());
      public static final Serializer<List<EasyConnectorBlockEntity.LinkStatus>> LINK_STATUS_LIST = SerializeUtils.ofList(EasyConnectorBlockEntity.LinkStatus.LS);
      public static final Serializer<List<EasyConnectorBlockEntity.ConnectionStatus>> CONNECTION_STATUS_LIST = SerializeUtils.ofList(
         EasyConnectorBlockEntity.ConnectionStatus.CS
      );
      public static final Serializer<EasyConnectorBlockEntity.Status> STATUS = SerializeUtils.of(
         EasyConnectorBlockEntity.Status::serialize, EasyConnectorBlockEntity.Status::deserialize
      );

      public CompoundTag serialize() {
         return new CompoundTagBuilder()
            .withCompound("allCimulinks", LINK_STATUS_LIST.serialize(this.allCimulinks))
            .withCompound("allConnections", CONNECTION_STATUS_LIST.serialize(this.allConnections))
            .build();
      }

      public static EasyConnectorBlockEntity.Status deserialize(CompoundTag tag) {
         return new EasyConnectorBlockEntity.Status(
            LINK_STATUS_LIST.deserialize(tag.m_128469_("allCimulinks")), CONNECTION_STATUS_LIST.deserialize(tag.m_128469_("allConnections"))
         );
      }
   }
}
