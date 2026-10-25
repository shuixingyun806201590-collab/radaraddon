/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.links.fma;

import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.digital.FMALinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.links.Coefficients;
import com.verr1.controlcraft.foundation.data.links.StringDouble;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class LinearAdderBlockEntity
extends CimulinkBlockEntity<FMALinkPort> {
    public static final Serializer<StringDouble> NAMED_COEFF_SERIALIZER = SerializeUtils.of(StringDouble::serialize, StringDouble::deserialize);
    public static final Serializer<List<StringDouble>> COEFF_LIST_SERIALIZER = SerializeUtils.ofList(NAMED_COEFF_SERIALIZER);
    public static final Serializer<Coefficients> COEFF_SERIALIZER = SerializeUtils.of(c -> COEFF_LIST_SERIALIZER.serialize(c.content()), t -> new Coefficients(COEFF_LIST_SERIALIZER.deserialize((CompoundTag)t)));
    public static final NetworkKey COEFF = NetworkKey.create("coeffs");
    public static final NetworkKey INC = NetworkKey.create("increase_input");
    public static final NetworkKey DEC = NetworkKey.create("decrease_input");

    public LinearAdderBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.buildRegistry(COEFF).withBasic(SerializePort.of(this::viewCoefficients, this::setCoefficients, COEFF_SERIALIZER)).runtimeOnly().withClient(new ClientBuffer<Coefficients>(COEFF_SERIALIZER, Coefficients.class)).register();
        this.panel().registerUnit(INC, this::increaseInput);
        this.panel().registerUnit(DEC, this::decreaseInput);
    }

    public void increaseInput() {
        List<Double> coeffs = ((FMALinkPort)this.linkPort()).viewCoefficients();
        ArrayList<Double> newCoeffs = new ArrayList<Double>(coeffs);
        newCoeffs.add(1.0);
        ((FMALinkPort)this.linkPort()).setCoefficients(newCoeffs);
    }

    public void decreaseInput() {
        List<Double> coeffs = ((FMALinkPort)this.linkPort()).viewCoefficients();
        ((FMALinkPort)this.linkPort()).setCoefficients(coeffs.subList(0, coeffs.size() - 1));
    }

    public void setCoefficients(Coefficients coeffs) {
        if (coeffs.content().isEmpty() || coeffs.content().size() > 6) {
            return;
        }
        ((FMALinkPort)this.linkPort()).setNamedCoefficients(coeffs.content().stream().map(StringDouble::mapToPair).toList());
    }

    public Coefficients viewCoefficients() {
        return new Coefficients(((FMALinkPort)this.linkPort()).viewNamedCoefficients().stream().map(StringDouble::fromPair).toList());
    }

    @Override
    protected FMALinkPort create() {
        return new FMALinkPort();
    }
}

