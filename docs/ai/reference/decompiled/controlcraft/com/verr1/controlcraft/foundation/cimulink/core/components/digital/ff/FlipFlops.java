/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  kotlin.Pair
 */
package com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff;

import com.verr1.controlcraft.foundation.cimulink.core.api.StateFactory;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.BooleanTemporal;
import com.verr1.controlcraft.foundation.cimulink.core.components.general.Temporal;
import com.verr1.controlcraft.foundation.cimulink.core.registry.CimulinkFactory;
import com.verr1.controlcraft.foundation.cimulink.core.registry.Factory;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import java.util.List;
import java.util.function.Supplier;
import kotlin.Pair;

public class FlipFlops {
    public static final Supplier<Temporal<Boolean>> RS_FF = () -> new BooleanTemporal<Boolean>(List.of("R", "S"), List.of("Q", "Qb"), () -> false){
        private final String ID = "RS";

        @Override
        protected Pair<List<Boolean>, Boolean> transitBoolean(List<Boolean> input, Boolean state) {
            boolean r = input.get(0);
            boolean s = input.get(1);
            boolean nextState = state;
            if (r && !s) {
                nextState = false;
            } else if (!r && s) {
                nextState = true;
            } else if (r && s) {
                nextState = false;
            }
            return new Pair(List.of(Boolean.valueOf(nextState), Boolean.valueOf(!nextState)), (Object)nextState);
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.RS_FF;
        }
    };
    public static final Supplier<Temporal<Boolean>> D_FF = () -> new FF11<Boolean>(() -> false){
        private final String ID = "D";

        @Override
        protected Pair<Boolean, Boolean> transit(Boolean input, Boolean state) {
            return new Pair((Object)input, (Object)false);
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.D_FF;
        }
    };
    public static final Supplier<Temporal<Boolean>> T_FF = () -> new FF11<Boolean>(() -> false){
        private final String ID = "T";

        @Override
        protected Pair<Boolean, Boolean> transit(Boolean input, Boolean state) {
            return new Pair((Object)(input == false ? 1 : 0), (Object)false);
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.T_FF;
        }
    };
    public static final Supplier<Temporal<Boolean>> JK_FF = () -> new BooleanTemporal<Boolean>(List.of("J", "K"), List.of("Q", "Qb"), () -> false){
        private final String ID = "JK";

        @Override
        protected Pair<List<Boolean>, Boolean> transitBoolean(List<Boolean> input, Boolean state) {
            boolean j = input.get(0);
            boolean k = input.get(1);
            boolean nextState = state;
            if (j && !k) {
                nextState = true;
            } else if (!j && k) {
                nextState = false;
            } else if (j && k) {
                nextState = state == false;
            }
            return new Pair(List.of(Boolean.valueOf(nextState), Boolean.valueOf(!nextState)), (Object)nextState);
        }

        @Override
        public Factory<? extends NamedComponent> factory() {
            return CimulinkFactory.JK_FF;
        }
    };

    public static abstract class FF11<S>
    extends BooleanTemporal<S> {
        public FF11(StateFactory<S> defaultState) {
            super(ArrayUtils.SINGLE_INPUT, ArrayUtils.SINGLE_OUTPUT, defaultState);
        }

        @Override
        protected Pair<List<Boolean>, S> transitBoolean(List<Boolean> input, S state) {
            Pair<Boolean, S> o = this.transit(input.get(0), state);
            return new Pair(List.of((Boolean)o.getFirst()), o.getSecond());
        }

        protected abstract Pair<Boolean, S> transit(Boolean var1, S var2);
    }
}

