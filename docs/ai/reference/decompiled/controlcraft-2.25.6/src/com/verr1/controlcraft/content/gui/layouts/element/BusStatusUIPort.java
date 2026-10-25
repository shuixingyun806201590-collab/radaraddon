package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.gui.widgets.IconSelectionScrollInput;
import com.verr1.controlcraft.content.gui.widgets.SmallIconButton;
import com.verr1.controlcraft.content.links.bus.BusBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.BusLinkPort;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.BusPort;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public class BusStatusUIPort extends TypedUIPort<BusLinkPort.Status> {
   private final FormattedLabel available = CimulinkUIFactory.title(UIContents.AVAILABLE_PORTS).toDescriptiveLabel();
   private final FormattedLabel exposed = CimulinkUIFactory.title(UIContents.EXPOSED_PORTS).toUILabel();
   private final FormattedLabel addLabel = CimulinkUIFactory.title(UIContents.ADD_PORT_TO_BUS).toUILabel();
   private final FormattedLabel retLabel = CimulinkUIFactory.title(UIContents.RET_PORT_FROM_BUS).toUILabel();
   private final FormattedLabel availNameView = new FormattedLabel(10, 10, Component.m_237113_(""));
   private final FormattedLabel availPortView = new FormattedLabel(10, 10, Component.m_237113_(""));
   private final IconSelectionScrollInput availNames = new IconSelectionScrollInput(
      ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED
   );
   private final IconSelectionScrollInput availPorts = new IconSelectionScrollInput(
      ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED
   );
   private final FormattedLabel usedNamePortView = new FormattedLabel(10, 10, Component.m_237113_(""));
   private final IconSelectionScrollInput usedNamePort = new IconSelectionScrollInput(
      ControlCraftGuiTextures.SMALL_BUTTON_SELECTION, ControlCraftGuiTextures.SMALL_BUTTON_SELECTION_PRESSED
   );
   private final SmallIconButton add = (SmallIconButton)new SmallIconButton(
         ControlCraftGuiTextures.SMALL_BUTTON_YES, ControlCraftGuiTextures.SMALL_BUTTON_YES_PRESSED
      )
      .withCallback(this::addToUsed);
   private final SmallIconButton ret = (SmallIconButton)new SmallIconButton(
         ControlCraftGuiTextures.SMALL_BUTTON_NO, ControlCraftGuiTextures.SMALL_BUTTON_NO_PRESSED
      )
      .withCallback(this::removeUsed);
   final List<String> currentIn = new ArrayList<>();
   final List<String> currentOut = new ArrayList<>();
   final Map<String, Set<String>> availableIn = new HashMap<>();
   final Map<String, Set<String>> availableOut = new HashMap<>();
   final List<String> allNames = new ArrayList<>();
   final Map<String, List<String>> availablePorts = new HashMap<>();

   public BusStatusUIPort(BlockPos boundPos) {
      super(boundPos, BusBlockEntity.STATUS, BusLinkPort.Status.class, BusLinkPort.Status.EMPTY);
   }

   @Override
   public void initLayout(GridLayout layoutToFill) {
      int line = 0;
      layoutToFill.m_264188_(this.available, line, 0, 1, 5);
      layoutToFill.m_264379_(this.availNames, ++line, 0);
      layoutToFill.m_264379_(this.availNameView, line, 1);
      layoutToFill.m_264379_(this.availPorts, line, 2);
      layoutToFill.m_264379_(this.availPortView, line, 3);
      layoutToFill.m_264188_(this.addLabel, ++line, 0, 1, 5);
      layoutToFill.m_264379_(this.add, line, 2);
      layoutToFill.m_264188_(this.exposed, ++line, 0, 1, 5);
      layoutToFill.m_264379_(this.usedNamePort, ++line, 0);
      layoutToFill.m_264379_(this.usedNamePortView, line, 1);
      layoutToFill.m_264188_(this.retLabel, ++line, 0, 1, 5);
      layoutToFill.m_264379_(this.ret, line, 2);
      layoutToFill.m_267749_(2).m_267750_(4);
   }

   public BusLinkPort.Status readGUI() {
      return new BusLinkPort.Status(Map.of(), Map.of(), this.currentIn, this.currentOut);
   }

   private void clear() {
      this.availableIn.clear();
      this.availableOut.clear();
      this.currentIn.clear();
      this.currentOut.clear();
      this.allNames.clear();
      this.availablePorts.clear();
   }

   private static List<String> combine(Set<String> s0, Set<String> s1) {
      Set<String> res = new HashSet<>();
      res.addAll(s0);
      res.addAll(s1);
      return res.stream().sorted().toList();
   }

   private void updateWidget() {
      this.availNameView.setTextOnly(Component.m_237113_("-").m_130938_(Converter::optionStyle));
      this.availPortView.setTextOnly(Component.m_237113_("-").m_130938_(Converter::optionStyle));
      this.usedNamePortView.setTextOnly(Component.m_237113_("----").m_130938_(Converter::optionStyle));
      if (!this.allNames.isEmpty()) {
         this.availNames.forOptions(this.allNames.stream().map(Component::m_237113_).toList()).withRange(0, this.allNames.size()).calling(i -> {
            if (i < this.allNames.size()) {
               String name = this.allNames.get(i);
               this.availNameView.setTextOnly(Component.m_237113_(name).m_130938_(Converter::optionStyle));
               List<String> avail = this.availablePorts.getOrDefault(name, List.of());
               if (!avail.isEmpty()) {
                  this.availPorts.forOptions(avail.stream().map(Component::m_237113_).toList()).withRange(0, avail.size()).calling(id -> {
                     if (id < avail.size()) {
                        String portName = avail.get(id);
                        this.availPortView.setTextOnly(Component.m_237113_(portName).m_130938_(Converter::optionStyle));
                     }
                  }).setState(0).onChanged();
               }
            }
         }).setState(0).onChanged();
         List<String> ports = this.availablePorts.values().stream().flatMap(Collection::stream).distinct().sorted().toList();
         int maxLenName = MinecraftUtils.maxTitleLength(this.allNames);
         int maxLenPort = MinecraftUtils.maxTitleLength(ports);
         this.availNameView.withWidth(maxLenName);
         this.availPortView.withWidth(maxLenPort);
         this.updateUsed();
         this.redoLayout();
      }
   }

   private List<String> allUsedName() {
      return ArrayUtils.flatten(this.currentIn, this.currentOut);
   }

   private void updateUsed() {
      List<String> allUsed = this.allUsedName();
      this.usedNamePortView.setTextOnly(Component.m_237113_("----").m_130938_(Converter::optionStyle));
      this.usedNamePort.forOptions(allUsed.stream().map(Component::m_237113_).toList()).withRange(0, allUsed.size()).calling(i -> {
         if (i >= allUsed.size()) {
            this.usedNamePortView.setTextOnly(Component.m_237113_("----").m_130938_(Converter::optionStyle));
         } else {
            String name = allUsed.get(i);
            this.usedNamePortView.setTextOnly(Component.m_237113_(name).m_130938_(Converter::optionStyle));
         }
      }).setState(0).onChanged();
   }

   private void removeUsed() {
      List<String> allUsed = this.allUsedName();
      if (this.usedNamePort.getState() >= allUsed.size()) {
         this.updateUsed();
      } else {
         String name = allUsed.get(this.usedNamePort.getState());
         this.currentIn.remove(name);
         this.currentOut.remove(name);
         this.updateUsed();
      }
   }

   private void addToUsed() {
      if (this.availNames.getState() < this.allNames.size()) {
         String name = this.allNames.get(this.availNames.getState());
         List<String> ports = this.availablePorts.getOrDefault(name, List.of());
         if (!ports.isEmpty()) {
            if (this.availPorts.getState() < ports.size()) {
               String port = ports.get(this.availPorts.getState());
               String compressed = BusPort.compress(name, port);
               if (this.availableIn.getOrDefault(name, Set.of()).contains(port) && !this.currentIn.contains(compressed)) {
                  this.currentIn.add(compressed);
               }

               if (this.availableOut.getOrDefault(name, Set.of()).contains(port) && !this.currentOut.contains(compressed)) {
                  this.currentOut.add(compressed);
               }

               this.updateUsed();
            }
         }
      }
   }

   public void writeGUI(BusLinkPort.Status value) {
      this.clear();
      this.availableIn.putAll(value.availableIn());
      this.availableOut.putAll(value.availableOut());
      this.currentOut.addAll(value.definedOutputs());
      this.currentIn.addAll(value.definedInputs());
      this.allNames.addAll(combine(this.availableIn.keySet(), this.availableOut.keySet()));
      this.allNames
         .forEach(name -> this.availablePorts.put(name, combine(this.availableIn.getOrDefault(name, Set.of()), this.availableOut.getOrDefault(name, Set.of()))));
      this.updateWidget();
   }
}
