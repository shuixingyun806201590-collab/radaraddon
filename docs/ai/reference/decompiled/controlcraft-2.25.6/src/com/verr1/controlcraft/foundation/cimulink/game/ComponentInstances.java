package com.verr1.controlcraft.foundation.cimulink.game;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.components.analog.Functions;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.BooleanCombinational;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.AsyncDFlipFlop;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.AsyncJKFlipFlop;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.AsyncRSFlipFlop;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.AsyncTFlipFlop;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.ff.FlipFlops;
import com.verr1.controlcraft.foundation.cimulink.core.components.digital.gates.Gates;
import java.util.List;
import java.util.function.Supplier;

public class ComponentInstances {
   public static final ComponentInstances.Inspector<BooleanCombinational> AND2 = ComponentInstances.Inspector.of(() -> Gates.AND.apply(2));
   public static final ComponentInstances.Inspector<BooleanCombinational> OR2 = ComponentInstances.Inspector.of(() -> Gates.OR.apply(2));
   public static final ComponentInstances.Inspector<BooleanCombinational> XOR2 = ComponentInstances.Inspector.of(() -> Gates.XOR.apply(2));
   public static final ComponentInstances.Inspector<BooleanCombinational> NOT = ComponentInstances.Inspector.of(() -> Gates.NOT.apply(1));
   public static final ComponentInstances.Inspector<NamedComponent> D_FF = ComponentInstances.Inspector.ofDirect(FlipFlops.D_FF);
   public static final ComponentInstances.Inspector<NamedComponent> T_FF = ComponentInstances.Inspector.ofDirect(FlipFlops.T_FF);
   public static final ComponentInstances.Inspector<NamedComponent> JK_FF = ComponentInstances.Inspector.ofDirect(FlipFlops.JK_FF);
   public static final ComponentInstances.Inspector<NamedComponent> RS_FF = ComponentInstances.Inspector.ofDirect(FlipFlops.RS_FF);
   public static final ComponentInstances.Inspector<NamedComponent> ASYNC_D_FF = ComponentInstances.Inspector.of(AsyncDFlipFlop::new);
   public static final ComponentInstances.Inspector<NamedComponent> ASYNC_T_FF = ComponentInstances.Inspector.of(AsyncTFlipFlop::new);
   public static final ComponentInstances.Inspector<NamedComponent> ASYNC_JK_FF = ComponentInstances.Inspector.of(AsyncJKFlipFlop::new);
   public static final ComponentInstances.Inspector<NamedComponent> ASYNC_RS_FF = ComponentInstances.Inspector.of(AsyncRSFlipFlop::new);
   public static final ComponentInstances.Inspector<NamedComponent> PRODUCT = ComponentInstances.Inspector.of(() -> Functions.PRODUCT.apply(2));
   public static final ComponentInstances.Inspector<NamedComponent> MAX = ComponentInstances.Inspector.of(() -> Functions.MAX.apply(2));
   public static final ComponentInstances.Inspector<NamedComponent> MIN = ComponentInstances.Inspector.of(() -> Functions.MIN.apply(2));
   public static final ComponentInstances.Inspector<NamedComponent> ANGLE_FIX = ComponentInstances.Inspector.of(Functions.ANGLE_FIX::get);
   public static final ComponentInstances.Inspector<NamedComponent> POWER = ComponentInstances.Inspector.of(Functions.POWER::get);
   public static final ComponentInstances.Inspector<NamedComponent> LOGARITHM = ComponentInstances.Inspector.of(Functions.LOGARITHMIC::get);
   public static final ComponentInstances.Inspector<NamedComponent> SIN = ComponentInstances.Inspector.of(Functions.SIN::get);
   public static final ComponentInstances.Inspector<NamedComponent> COS = ComponentInstances.Inspector.of(Functions.COS::get);
   public static final ComponentInstances.Inspector<NamedComponent> TAN = ComponentInstances.Inspector.of(Functions.TAN::get);
   public static final ComponentInstances.Inspector<NamedComponent> ABS = ComponentInstances.Inspector.of(Functions.ABS::get);
   public static final ComponentInstances.Inspector<NamedComponent> DIV = ComponentInstances.Inspector.of(Functions.DIV::get);

   public static class Inspector<T extends NamedComponent> {
      private final NamedComponent instance;
      private final Supplier<T> factory;

      Inspector(Supplier<T> factory) {
         this.instance = factory.get();
         this.factory = factory;
      }

      public T get() {
         return this.factory.get();
      }

      public List<String> inputs() {
         return this.instance.inputs();
      }

      public List<String> outputs() {
         return this.instance.outputs();
      }

      public static <S extends NamedComponent> ComponentInstances.Inspector<S> of(Supplier<S> factory) {
         return new ComponentInstances.Inspector<>(factory);
      }

      public static <S extends NamedComponent> ComponentInstances.Inspector<NamedComponent> ofDirect(Supplier<S> factory) {
         return new ComponentInstances.Inspector<>(factory::get);
      }
   }
}
