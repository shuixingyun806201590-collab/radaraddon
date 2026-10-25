/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.Create
 *  com.simibubi.create.content.redstone.link.IRedstoneLinkable
 *  com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler$Frequency
 *  com.simibubi.create.foundation.utility.Couple
 *  kotlin.Pair
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.MenuProvider
 *  net.minecraft.world.entity.player.Inventory
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.inventory.AbstractContainerMenu
 *  net.minecraft.world.inventory.MenuType
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.level.LevelAccessor
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.items.ItemStackHandler
 *  net.minecraftforge.network.NetworkHooks
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.links.integration;

import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.terminal.TerminalBlockEntity;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.content.links.integration.IWirelessLinkProvider;
import com.verr1.controlcraft.content.links.integration.IoSettings;
import com.verr1.controlcraft.content.links.integration.WirelessIO;
import com.verr1.controlcraft.content.links.integration.WrappedChannel;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.misc.CircuitWirelessMenu;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.PlantProxy;
import com.verr1.controlcraft.foundation.cimulink.game.port.packaged.WrappedLinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.links.IntegrationPortStatus;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.redstone.$IRedstoneLinkable;
import com.verr1.controlcraft.registry.ControlCraftMenuTypes;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import kotlin.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public abstract class WirelessIntegrationBlockEntity<W extends NamedComponent, T extends WrappedLinkPort<W>>
extends CimulinkBlockEntity<T>
implements MenuProvider,
IWirelessLinkProvider {
    public static Serializer<List<IntegrationPortStatus>> CPS_SER = SerializeUtils.ofList(SerializeUtils.of(IntegrationPortStatus::serialize, IntegrationPortStatus::deserialize));
    public static Serializer<Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>>> PAIR_SER = SerializeUtils.ofPair(CPS_SER);
    public static final NetworkKey CIRCUIT = NetworkKey.create("circuit");
    public static final NetworkKey DECIMAL = NetworkKey.create("decimal");
    public static final NetworkKey CHANNEL = NetworkKey.create("channel");
    public static final NetworkKey WRAPPER = NetworkKey.create("wrapper");
    private static final int MAX_CHANNEL_SIZE = 24;
    private final List<WirelessIO> io = new ArrayList<WirelessIO>(ArrayUtils.ListOf(24, () -> new WirelessIO(this)));
    private int validSize = 0;
    private final WrappedChannel wrapper;
    private boolean useDecimalNetwork = false;

    protected WirelessIntegrationBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.wrapper = new WrappedChannel(pos);
        this.buildRegistry(CIRCUIT).withBasic(CompoundTagPort.of(() -> PAIR_SER.serialize(((WrappedLinkPort)this.linkPort()).viewStatus()), t -> this.setStatus(PAIR_SER.deserialize((CompoundTag)t)))).withClient(ClientBuffer.UNIT.get()).runtimeOnly().register();
        this.buildRegistry(DECIMAL).withBasic(SerializePort.of(this::useDecimalNetwork, this::setUseDecimalNetwork, SerializeUtils.BOOLEAN)).withClient(ClientBuffer.BOOLEAN.get()).register();
        this.buildRegistry(WRAPPER).withBasic(CompoundTagPort.of(this.wrapper::saveToTag, this.wrapper::loadFromTag)).register();
        this.buildRegistry(CHANNEL).withBasic(CompoundTagPort.of(this::serializeIo, this::deserializeIo)).register();
    }

    public void openScreen(Player player) {
        this.wrapper.overrideData(this.io.subList(0, this.validSize));
        NetworkHooks.openScreen((ServerPlayer)((ServerPlayer)player), (MenuProvider)this, this.wrapper::write);
    }

    @Override
    public boolean useDecimalNetwork() {
        return this.useDecimalNetwork;
    }

    public void setUseDecimalNetwork(boolean useDecimalNetwork) {
        this.useDecimalNetwork = useDecimalNetwork;
    }

    public W linkCircuit() {
        return (W)((WrappedLinkPort)this.linkPort()).component();
    }

    public PlantProxy linkProxy() {
        return ((WrappedLinkPort)this.linkPort()).proxy();
    }

    protected void setStatus(Pair<List<IntegrationPortStatus>, List<IntegrationPortStatus>> statues) {
        ((WrappedLinkPort)this.linkPort()).setStatus(statues);
        this.updateIOName();
    }

    protected void updateIOName() {
        AtomicInteger ioIndex = new AtomicInteger(0);
        this.linkProxy().inputsExcludeSignals().forEach(s -> {
            int ioId = ioIndex.get();
            if (ioId >= this.io.size()) {
                return;
            }
            ioIndex.getAndIncrement();
            WirelessIO wirelessIO = this.io.get(ioId);
            wirelessIO.setAsInput((String)s);
        });
        this.linkProxy().outputs().forEach(s -> {
            int ioId = ioIndex.get();
            if (ioId >= this.io.size()) {
                return;
            }
            ioIndex.getAndIncrement();
            WirelessIO wirelessIO = this.io.get(ioId);
            wirelessIO.setAsOutput((String)s);
        });
        for (int i = ioIndex.get(); i < this.io.size(); ++i) {
            WirelessIO wirelessIO = this.io.get(i);
            wirelessIO.setAsRedundant();
        }
        this.validSize = ioIndex.get();
    }

    protected void removeFromNetwork() {
        this.io.forEach(e -> {
            ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.removeFromNetwork((LevelAccessor)this.f_58857_, ($IRedstoneLinkable)e);
            Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork((LevelAccessor)this.f_58857_, (IRedstoneLinkable)e);
        });
    }

    protected void addToNetwork() {
        this.io.stream().filter(o -> !o.isRedundant).forEach(e -> {
            ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.addToNetwork((LevelAccessor)this.f_58857_, ($IRedstoneLinkable)e);
            Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork((LevelAccessor)this.f_58857_, (IRedstoneLinkable)e);
        });
    }

    protected CompoundTag serializeIo() {
        CompoundTag tag = new CompoundTag();
        for (int i = 0; i < 24; ++i) {
            WirelessIO wirelessIO = this.io.get(i);
            tag.m_128365_("io" + i, (Tag)wirelessIO.serialize());
        }
        return tag;
    }

    protected void deserializeIo(CompoundTag tag) {
        for (int i = 0; i < 24; ++i) {
            WirelessIO wirelessIO = this.io.get(i);
            wirelessIO.deserialize(tag.m_128469_("io" + i));
        }
    }

    @Override
    protected void initializeExtra() {
        super.initializeExtra();
        this.addToNetwork();
        this.updateIOName();
    }

    public void setWithIoSettings(List<IoSettings> settings) {
        this.removeFromNetwork();
        int size = Math.min(settings.size(), this.io.size());
        for (int i = 0; i < size; ++i) {
            IoSettings setting = settings.get(i);
            WirelessIO wirelessIO = this.io.get(i);
            wirelessIO.enabled = setting.enabled();
            wirelessIO.minMax = Couple.create((Object)setting.min(), (Object)setting.max());
        }
        this.addToNetwork();
    }

    @Override
    public void remove() {
        super.remove();
        this.removeFromNetwork();
    }

    public void updateKeys(List<Couple<RedstoneLinkNetworkHandler.Frequency>> newKeys) {
        this.removeFromNetwork();
        for (int i = 0; i < Math.min(newKeys.size(), this.io.size()); ++i) {
            this.io.get((int)i).key = newKeys.get(i);
        }
        this.addToNetwork();
    }

    public void setFrequency() {
        ArrayList<Couple<RedstoneLinkNetworkHandler.Frequency>> newKeys = new ArrayList<Couple<RedstoneLinkNetworkHandler.Frequency>>();
        for (int i = 0; i < this.wrapper.ioDatas.size(); ++i) {
            newKeys.add(WirelessIntegrationBlockEntity.toFrequency(this.wrapper, i));
        }
        this.updateKeys(newKeys);
        this.m_6596_();
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.updateTransmission();
    }

    public void updateTransmission() {
        this.io.stream().filter(io -> io.enabled && !io.isInput).forEach(wirelessIO -> {
            if (this.useDecimalNetwork) {
                ControlCraftServer.DECIMAL_LINK_NETWORK_HANDLER.updateNetworkOf((LevelAccessor)this.f_58857_, ($IRedstoneLinkable)wirelessIO);
            } else {
                Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf((LevelAccessor)this.f_58857_, (IRedstoneLinkable)wirelessIO);
            }
        });
    }

    @NotNull
    public Component m_5446_() {
        return Component.m_237113_((String)"circuit");
    }

    @Nullable
    public AbstractContainerMenu m_7208_(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new CircuitWirelessMenu((MenuType)ControlCraftMenuTypes.CIRCUIT.get(), id, inv, this.wrapper);
    }

    public static ItemStackHandler getFrequencyItems(WrappedChannel contentHolder) {
        ItemStackHandler newInv = new ItemStackHandler(48);
        CompoundTag invNBT = contentHolder.inventoryTag().m_128469_("items");
        if (!invNBT.m_128456_()) {
            newInv.deserializeNBT(invNBT);
        }
        if (newInv.getSlots() != 48) {
            return new ItemStackHandler(48);
        }
        return newInv;
    }

    public static Couple<RedstoneLinkNetworkHandler.Frequency> toFrequency(WrappedChannel controller, int slot) {
        ItemStackHandler frequencyItems = WirelessIntegrationBlockEntity.getFrequencyItems(controller);
        try {
            return Couple.create((Object)RedstoneLinkNetworkHandler.Frequency.of((ItemStack)frequencyItems.getStackInSlot(2 * slot)), (Object)RedstoneLinkNetworkHandler.Frequency.of((ItemStack)frequencyItems.getStackInSlot(2 * slot + 1)));
        }
        catch (IndexOutOfBoundsException e) {
            return TerminalBlockEntity.EMPTY_FREQUENCY;
        }
    }
}

