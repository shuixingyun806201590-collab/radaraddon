package com.verr1.controlcraft.content.links;

import com.mojang.datafixers.util.Pair;
import com.simibubi.create.CreateClient;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBox;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.gui.wand.WandGUI;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.links.BlockPort;
import com.verr1.controlcraft.foundation.data.links.ClientViewContext;
import com.verr1.controlcraft.foundation.data.links.ConnectionStatus;
import com.verr1.controlcraft.foundation.data.links.LinkPortSlot;
import com.verr1.controlcraft.foundation.data.links.RenderCurveKey;
import com.verr1.controlcraft.foundation.data.links.ValueStatus;
import com.verr1.controlcraft.foundation.data.render.CimulinkWireEntry;
import com.verr1.controlcraft.foundation.managers.render.CimulinkRenderCenter;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4dc;
import org.valkyrienskies.core.api.ships.Ship;

public class CimulinkRenderer implements IRenderer {
   private final CimulinkBlockEntity<?> cbe;
   private int lazyTickCounter = 0;
   private static final int lazyTick = 6;
   private double socketRenderOffset = 0.4;
   private final Map<String, RenderCurveKey> cachedKeys = new HashMap<>();
   ConnectionStatus cachedConnectionStatus = ConnectionStatus.EMPTY;
   ValueStatus cachedCurrentValueStatus = ValueStatus.EMPTY;
   ValueStatus cachedPreviousValueStatus = ValueStatus.EMPTY;
   final List<Vec3> socketPositions = Collections.synchronizedList(new ArrayList<>());
   private static final int MAX_INPUTS_PER_COLUMN = 4;

   public CimulinkRenderer(CimulinkBlockEntity<?> cbe) {
      this.cbe = cbe;
   }

   void tickCached() {
      this.cachedConnectionStatus = Optional.ofNullable(this.cbe.readClientConnectionStatus()).orElse(ConnectionStatus.EMPTY);
      this.cachedPreviousValueStatus = this.cachedCurrentValueStatus;
      this.cachedCurrentValueStatus = Optional.ofNullable(this.cbe.readClientValueStatus()).orElse(ValueStatus.EMPTY);
   }

   List<Integer> changedInput() {
      if (this.cachedCurrentValueStatus != null && this.cachedPreviousValueStatus != null) {
         if (this.cachedCurrentValueStatus.inputValues.size() != this.cachedPreviousValueStatus.inputValues.size()) {
            return List.of();
         } else {
            int size = this.cachedCurrentValueStatus.inputValues.size();
            return IntStream.range(0, size)
               .filter(i -> !Objects.equals(this.cachedCurrentValueStatus.inputValues.get(i), this.cachedPreviousValueStatus.inputValues.get(i)))
               .boxed()
               .toList();
         }
      } else {
         return List.of();
      }
   }

   public List<Vec3> socketPositions() {
      return this.socketPositions;
   }

   public void setSocketRenderOffset(double socketRenderOffset) {
      this.socketRenderOffset = socketRenderOffset;
   }

   private void flash(List<Integer> changedInput) {
      if (this.cbe.m_58904_() != null && this.cbe.m_58904_().f_46443_) {
         changedInput.stream()
            .filter(i -> i < this.n())
            .map(this.cs().inputs::get)
            .map(this.cachedKeys::get)
            .map(ControlCraftClient.CLIENT_CURVE_OUTLINER::retrieveLine)
            .filter(CimulinkWireEntry.class::isInstance)
            .map(CimulinkWireEntry.class::cast)
            .forEach(CimulinkWireEntry::flash);
      }
   }

   public Vec3 socketRenderOffset() {
      return MinecraftUtils.toVec3(this.cbe.getDirection().m_122436_()).m_82490_(-this.socketRenderOffset);
   }

   void tickSocketPositions() {
      synchronized (this.socketPositions) {
         this.socketPositions.clear();
         this.cs().inputPorts.keySet().forEach(inName -> {
            Vec3 offset = this.computeInputPortOffset(this.in(inName));
            this.socketPositions.add(offset.m_82549_(this.socketRenderOffset()));
         });
         this.cs().outputPorts.keySet().forEach(outName -> {
            Vec3 offset = this.computeOutputPortOffset(this.out(outName));
            this.socketPositions.add(offset.m_82549_(this.socketRenderOffset()));
         });
      }
   }

   @Override
   public void tick() {
      this.lazyTick();
      this.tickCached();
      this.tickBox();
      if (WandGUI.isClientWandInHand() || BlockPropertyConfig._ALWAYS_RENDER_WIRE) {
         this.tickCurve();
         this.tickFlash();
      }
   }

   private void lazyTick() {
      if (this.lazyTickCounter-- <= 0) {
         this.lazyTickCounter = 6;
         this.tickSocketPositions();
      }
   }

   @NotNull
   ConnectionStatus cs() {
      return this.cachedConnectionStatus;
   }

   @NotNull
   ValueStatus vs() {
      return this.cachedCurrentValueStatus;
   }

   int in(String name) {
      return this.cs().inputs.indexOf(name);
   }

   int out(String name) {
      return this.cs().outputs.indexOf(name);
   }

   int m() {
      return this.cs().outputs.size();
   }

   int n() {
      return this.cs().inputs.size();
   }

   public Pair<Float, Float> computeLocalOffset(ClientViewContext cvc) {
      if (cvc.isInput()) {
         int index = this.cs().inputs.indexOf(cvc.portName());
         if (index == -1) {
            ControlCraft.LOGGER.error("Failed to find input port index for rendering");
            return Pair.of(0.0F, 0.0F);
         } else {
            return Pair.of(-((float)deltaX(index, this.cs().inputs.size())), (float)deltaY(index, this.cs().inputs.size()));
         }
      } else {
         int index = this.cs().outputs.indexOf(cvc.portName());
         if (index == -1) {
            ControlCraft.LOGGER.error("Failed to find output port index for rendering");
            return Pair.of(0.0F, 0.0F);
         } else {
            return Pair.of((float)deltaX(index, this.cs().outputs.size()), (float)deltaY(index, this.cs().outputs.size()));
         }
      }
   }

   public static double deltaX(int count, int total) {
      int div = count / 4;
      int m_1 = total / 4 + 1;
      double dx = 0.5 / (double)m_1;
      return 0.35 - (double)div * dx;
   }

   public static double deltaY(int count, int total) {
      int total_mod = total % 4;
      int m_1 = count < total - total_mod ? 4 : total_mod;
      int mod = count % 4;
      double dy = 1.0 / (double)m_1;
      return (double)(m_1 - 1) * dy / 2.0 - (double)mod * dy;
   }

   public Vec3 computeOutputPortOffset(int count) {
      double x = deltaX(count, this.m());
      double y = deltaY(count, this.m());
      Vec3 h = MinecraftUtils.toVec3(this.cbe.getHorizontal().m_122436_());
      Vec3 v = MinecraftUtils.toVec3(this.cbe.getVertical().m_122436_());
      return h.m_82490_(x).m_82549_(v.m_82490_(y));
   }

   public Vec3 computeInputPortOffset(int count) {
      double x = -deltaX(count, this.n());
      double y = deltaY(count, this.n());
      Vec3 h = MinecraftUtils.toVec3(this.cbe.getHorizontal().m_122436_());
      Vec3 v = MinecraftUtils.toVec3(this.cbe.getVertical().m_122436_());
      return h.m_82490_(x).m_82549_(v.m_82490_(y));
   }

   @Nullable
   public CimulinkRenderCenter.ComputeContext closestInput(Vec3 viewHitVec) {
      int closestIndex = -1;
      double closestDistance = Double.MAX_VALUE;
      Vec3 closestVec = null;

      for (int i = 0; i < this.n(); i++) {
         Vec3 offset = this.computeInputPortOffset(i);
         Vec3 pos = this.center().m_82549_(offset);
         double distance = pos.m_82557_(viewHitVec);
         if (distance < closestDistance) {
            closestDistance = distance;
            closestIndex = i;
            closestVec = pos;
         }
      }

      return closestIndex == -1
         ? null
         : new CimulinkRenderCenter.ComputeContext(closestIndex, this.cs().in(closestIndex), this.cbe.m_58899_(), closestVec, closestDistance, true);
   }

   public CimulinkRenderCenter.ComputeContext closestOutput(Vec3 viewHitVec) {
      int closestIndex = -1;
      double closestDistance = Double.MAX_VALUE;
      Vec3 closestVec = null;

      for (int i = 0; i < this.m(); i++) {
         Vec3 offset = this.computeOutputPortOffset(i);
         Vec3 pos = this.center().m_82549_(offset);
         double distance = pos.m_82557_(viewHitVec);
         if (distance < closestDistance) {
            closestDistance = distance;
            closestIndex = i;
            closestVec = pos;
         }
      }

      return closestIndex == -1
         ? null
         : new CimulinkRenderCenter.ComputeContext(closestIndex, this.cs().out(closestIndex), this.cbe.m_58899_(), closestVec, closestDistance, false);
   }

   @Nullable
   private static ClientViewContext compareAndMakeContext(
      @Nullable CimulinkRenderCenter.ComputeContext closestInput, @Nullable CimulinkRenderCenter.ComputeContext closestOutput
   ) {
      CimulinkRenderCenter.ComputeContext winner = null;
      if (closestInput == null && closestOutput == null) {
         return null;
      } else {
         if (closestInput == null) {
            winner = closestOutput;
         } else if (closestOutput == null) {
            winner = closestInput;
         } else if (closestInput.result() < closestOutput.result()) {
            winner = closestInput;
         } else {
            winner = closestOutput;
         }

         return new ClientViewContext(winner.pos(), winner.portName(), winner.isInput(), winner.portPos());
      }
   }

   public Vec3 transformIfIncludeShip(Vec3 wc) {
      Ship s = this.cbe.getShipOn();
      return Optional.ofNullable(s)
         .<Matrix4dc>map(Ship::getWorldToShip)
         .map(t -> t.transformPosition(ValkyrienSkies.toJOML(wc)))
         .map(ValkyrienSkies::toMinecraft)
         .orElse(wc);
   }

   @Nullable
   public ClientViewContext computeContext(@NotNull Vec3 viewHitVec, boolean transform) {
      viewHitVec = transform ? this.transformIfIncludeShip(viewHitVec) : viewHitVec;
      CimulinkRenderCenter.ComputeContext closestInput = this.closestInput(viewHitVec);
      CimulinkRenderCenter.ComputeContext closestOutput = this.closestOutput(viewHitVec);
      return compareAndMakeContext(closestInput, closestOutput);
   }

   @Nullable
   public Vec3 outPosition(String name) {
      int index = this.out(name);
      if (index == -1) {
         return null;
      } else {
         Vec3 offset = this.computeOutputPortOffset(index);
         return this.center().m_82549_(offset);
      }
   }

   @Nullable
   public Vec3 inPosition(String name) {
      int index = this.in(name);
      if (index == -1) {
         return null;
      } else {
         Vec3 offset = this.computeInputPortOffset(index);
         return this.center().m_82549_(offset);
      }
   }

   public Vec3 center() {
      return this.cbe.m_58899_().m_252807_();
   }

   public Direction facing() {
      return this.cbe.getDirection();
   }

   public void tickCurve() {
      this.cs()
         .inputPorts
         .forEach(
            (inName, value) -> {
               Vec3 inPosition = this.inPosition(inName);
               Direction inDir = this.facing();
               if (inPosition != null) {
                  BlockPos outPos = value.pos().pos();
                  CimulinkRenderer ord = of(outPos);
                  if (ord != null) {
                     String outName = value.portName();
                     Direction outDir = ord.facing();
                     Vec3 outPosition = ord.outPosition(outName);
                     if (outPosition != null) {
                        BlockPort inPort = new BlockPort(WorldBlockPos.of(this.cbe.m_58904_(), this.cbe.m_58899_()), inName);
                        BlockPort outPort = new BlockPort(WorldBlockPos.of(this.cbe.m_58904_(), outPos), outName);
                        RenderCurveKey k = new RenderCurveKey(
                           inPort, outPort, inPosition, outPosition, inDir, outDir, ord.socketRenderOffset, this.socketRenderOffset
                        );
                        ControlCraftClient.CLIENT_CURVE_OUTLINER.showLine(k, k::createBezier);
                        this.cachedKeys.put(inName, k);
                     }
                  }
               }
            }
         );
   }

   public void tickFlash() {
      this.flash(this.changedInput());
   }

   public static CimulinkRenderer of(BlockPos clientPos) {
      return BlockEntityGetter.getLevelBlockEntityAt(Minecraft.m_91087_().f_91073_, clientPos, CimulinkBlockEntity.class)
         .map(CimulinkBlockEntity::renderer)
         .filter(CimulinkRenderer.class::isInstance)
         .map(CimulinkRenderer.class::cast)
         .orElse(null);
   }

   public void tickBox() {
      if (this.cbe.beingLookedAt()) {
         HitResult target = Minecraft.m_91087_().f_91077_;
         if (!(target instanceof BlockHitResult result) || this.cbe.m_58904_() == null) {
            return;
         }

         if (result.m_82434_() == this.facing()) {
            ClientViewContext cvc = this.computeContext(target.m_82450_(), true);
            if (cvc != null) {
               String portName = cvc.portName();
               ValueStatus vs = this.cbe.readClientValueStatus();
               double val = -1.0;
               if (vs != null) {
                  try {
                     val = cvc.isInput() ? vs.inputValues.get(this.in(cvc.portName())) : vs.outputValues.get(this.out(cvc.portName()));
                  } catch (IndexOutOfBoundsException var16) {
                  }
               }

               AABB bb = new AABB(Vec3.f_82478_, Vec3.f_82478_).m_82400_(0.15F);
               MutableComponent label = Component.m_237113_(portName + " ");
               MutableComponent inout = cvc.isInput() ? Component.m_237113_("Input: ") : Component.m_237113_("Output: ");
               MutableComponent value = Component.m_237113_("[" + "%.4f".formatted(val) + "]")
                  .m_130938_(s -> s.m_131162_(true).m_131140_(ChatFormatting.DARK_AQUA));
               ValueBox box = new ValueBox(label, bb, this.cbe.m_58899_());
               Pair<Float, Float> xy = this.computeLocalOffset(cvc);
               LinkPortSlot transform = (LinkPortSlot)new LinkPortSlot(
                     (Float)xy.getFirst() * 16.0F, (Float)xy.getSecond() * 16.0F, -((float)this.socketRenderOffset) * 16.0F
                  )
                  .fromSide(this.cbe.getDirection());
               CreateClient.OUTLINER.showValueBox(this.cbe.m_58899_(), box.transform(transform)).highlightFace(result.m_82434_());
               List<MutableComponent> tip = new ArrayList<>();
               tip.add(inout.m_7220_(label).m_7220_(value));
               CreateClient.VALUE_SETTINGS_HANDLER.showHoverTip(tip);
            }
         }
      }
   }
}
