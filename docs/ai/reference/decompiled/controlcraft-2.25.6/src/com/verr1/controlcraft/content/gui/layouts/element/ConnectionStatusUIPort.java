package com.verr1.controlcraft.content.gui.layouts.element;

import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.gui.factory.Converter;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.content.gui.layouts.element.general.TypedUIPort;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.content.gui.widgets.ListSelectionScrollInput;
import com.verr1.controlcraft.content.gui.widgets.SmallIconButton;
import com.verr1.controlcraft.content.links.connector.EasyConnectorBlockEntity;
import com.verr1.controlcraft.foundation.api.delegate.IRemoteDevice;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.network.remote.RemotePanel;
import com.verr1.controlcraft.foundation.type.descriptive.UIContents;
import com.verr1.controlcraft.registry.ControlCraftGuiTextures;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public class ConnectionStatusUIPort extends TypedUIPort<EasyConnectorBlockEntity.Status> {
   public final BlockPos pos;
   private final FormattedLabel nameViewIn = new FormattedLabel(10, 10, Component.m_237113_(""));
   private final FormattedLabel portViewIn = new FormattedLabel(10, 10, Component.m_237113_(""));
   private final ListSelectionScrollInput<WorldBlockPos> availNamesIn = new ListSelectionScrollInput<>(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION);
   private final ListSelectionScrollInput<String> availPortsIn = new ListSelectionScrollInput<>(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION);
   private final FormattedLabel nameViewOut = new FormattedLabel(10, 10, Component.m_237113_(""));
   private final FormattedLabel portViewOut = new FormattedLabel(10, 10, Component.m_237113_(""));
   private final ListSelectionScrollInput<WorldBlockPos> availNamesOut = new ListSelectionScrollInput<>(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION);
   private final ListSelectionScrollInput<String> availPortsOut = new ListSelectionScrollInput<>(ControlCraftGuiTextures.SMALL_BUTTON_SELECTION);
   private final FormattedLabel addLabel = CimulinkUIFactory.title(UIContents.ADD_PORT_TO_BUS).toUILabel();
   private final FormattedLabel retLabel = CimulinkUIFactory.title(UIContents.RET_PORT_FROM_BUS).toUILabel();
   private final SmallIconButton add = (SmallIconButton)new SmallIconButton(
         ControlCraftGuiTextures.SMALL_BUTTON_YES, ControlCraftGuiTextures.SMALL_BUTTON_YES_PRESSED
      )
      .withCallback(this::add);
   private final SmallIconButton ret = (SmallIconButton)new SmallIconButton(
         ControlCraftGuiTextures.SMALL_BUTTON_NO, ControlCraftGuiTextures.SMALL_BUTTON_NO_PRESSED
      )
      .withCallback(this::ret);
   private final FormattedLabel ins = CimulinkUIFactory.title(UIContents.AVAILABLE_IN_PORTS).toDescriptiveLabel();
   private final FormattedLabel outs = CimulinkUIFactory.title(UIContents.AVAILABLE_OUT_PORTS).toUILabel();

   public ConnectionStatusUIPort(BlockPos boundPos) {
      super(boundPos, EasyConnectorBlockEntity.INFO, EasyConnectorBlockEntity.Status.class, EasyConnectorBlockEntity.Status.EMPTY);
      this.pos = boundPos;
   }

   private static void makeScrollWidget(
      List<WorldBlockPos> main,
      Function<WorldBlockPos, String> mainToName,
      Function<WorldBlockPos, List<String>> mainToSub,
      FormattedLabel mainView,
      FormattedLabel subView,
      ListSelectionScrollInput<WorldBlockPos> mainScroll,
      ListSelectionScrollInput<String> subScroll
   ) {
      mainScroll.forOptions(main, wbp -> Component.m_237113_(mainToName.apply(wbp))).calling(i -> {
         if (i >= main.size()) {
            mainView.setTextOnly(Component.m_237113_("----").m_130938_(Converter::optionStyle));
         } else {
            String mainName = mainToName.apply(main.get(i));
            List<String> subs = mainToSub.apply(main.get(i));
            mainView.setTextOnly(Component.m_237113_(mainName).m_130938_(Converter::optionStyle));
            subScroll.forOptions(subs, Component::m_237113_).calling(j -> {
               if (j >= subs.size()) {
                  subView.setTextOnly(Component.m_237113_("----").m_130938_(Converter::optionStyle));
               } else {
                  subView.setTextOnly(Component.m_237113_(subs.get(j)).m_130938_(Converter::optionStyle));
               }
            }).setState(0).onChanged();
         }
      }).setState(0).onChanged();
   }

   @Nullable
   private EasyConnectorBlockEntity.ConnectionStatus currentRequest() {
      Optional<WorldBlockPos> nameOut = this.availNamesOut.currentOptionOpt();
      Optional<WorldBlockPos> nameIn = this.availNamesIn.currentOptionOpt();
      Optional<String> portOut = this.availPortsOut.currentOptionOpt();
      Optional<String> portIn = this.availPortsIn.currentOptionOpt();
      return !nameOut.isEmpty() && !nameIn.isEmpty() && !portOut.isEmpty() && !portIn.isEmpty()
         ? new EasyConnectorBlockEntity.ConnectionStatus(nameOut.get(), nameIn.get(), portOut.get(), portIn.get())
         : null;
   }

   private Optional<RemotePanel> panel() {
      return GenericUIFactory.boundBlockEntity(this.pos, IRemoteDevice.class).map(IRemoteDevice::panel);
   }

   private void add() {
      EasyConnectorBlockEntity.ConnectionStatus r = this.currentRequest();
      if (r != null) {
         this.panel().ifPresent(p -> p.request(r, this.pos, EasyConnectorBlockEntity.CONNECT));
      }
   }

   private void ret() {
      EasyConnectorBlockEntity.ConnectionStatus r = this.currentRequest();
      if (r != null) {
         this.panel().ifPresent(p -> p.request(r, this.pos, EasyConnectorBlockEntity.DISCONNECT));
      }
   }

   @Override
   public void initLayout(GridLayout layoutToFill) {
      int line = 0;
      GridLayout operationLayout = new GridLayout();
      operationLayout.m_264379_(this.addLabel, line, 0);
      operationLayout.m_264379_(this.add, line, 1);
      operationLayout.m_264379_(this.retLabel, line, 2);
      operationLayout.m_264379_(this.ret, line, 3);
      operationLayout.m_267749_(2).m_267750_(2);
      layoutToFill.m_264188_(this.outs, line, 0, 1, 5);
      layoutToFill.m_264379_(this.nameViewOut, ++line, 0);
      layoutToFill.m_264379_(this.availNamesOut, line, 1);
      layoutToFill.m_264379_(this.portViewOut, line, 2);
      layoutToFill.m_264379_(this.availPortsOut, line, 3);
      layoutToFill.m_264188_(this.ins, ++line, 0, 1, 5);
      layoutToFill.m_264379_(this.nameViewIn, ++line, 0);
      layoutToFill.m_264379_(this.availNamesIn, line, 1);
      layoutToFill.m_264379_(this.portViewIn, line, 2);
      layoutToFill.m_264379_(this.availPortsIn, line, 3);
      layoutToFill.m_264188_(operationLayout, ++line, 0, 1, 5);
      layoutToFill.m_267750_(2).m_267749_(2);
   }

   public EasyConnectorBlockEntity.Status readGUI() {
      return EasyConnectorBlockEntity.Status.EMPTY;
   }

   public void writeGUI(EasyConnectorBlockEntity.Status value) {
      List<String> allNames = value.allCimulinks().stream().map(EasyConnectorBlockEntity.LinkStatus::name).distinct().toList();
      List<String> allPortName = value.allCimulinks().stream().flatMap(c -> ArrayUtils.flatten(c.inputNames(), c.outputNames()).stream()).distinct().toList();
      int maxName = MinecraftUtils.maxTitleLength(allNames);
      int maxPortName = MinecraftUtils.maxTitleLength(allPortName);
      this.nameViewIn.m_93674_(maxName);
      this.nameViewOut.m_93674_(maxName);
      this.portViewIn.m_93674_(maxPortName);
      this.portViewOut.m_93674_(maxPortName);
      List<WorldBlockPos> wbp = value.allCimulinks()
         .stream()
         .sorted(Comparator.comparing(EasyConnectorBlockEntity.LinkStatus::name))
         .map(EasyConnectorBlockEntity.LinkStatus::pos)
         .toList();
      Map<WorldBlockPos, String> mainToName = value.allCimulinks()
         .stream()
         .collect(Collectors.toMap(EasyConnectorBlockEntity.LinkStatus::pos, EasyConnectorBlockEntity.LinkStatus::name));
      Map<WorldBlockPos, List<String>> mainToIn = value.allCimulinks()
         .stream()
         .collect(Collectors.toMap(EasyConnectorBlockEntity.LinkStatus::pos, EasyConnectorBlockEntity.LinkStatus::inputNames));
      Map<WorldBlockPos, List<String>> mainToOut = value.allCimulinks()
         .stream()
         .collect(Collectors.toMap(EasyConnectorBlockEntity.LinkStatus::pos, EasyConnectorBlockEntity.LinkStatus::outputNames));
      makeScrollWidget(
         wbp,
         arg -> mainToName.getOrDefault(arg, "--"),
         arg -> mainToOut.getOrDefault(arg, List.of()),
         this.nameViewOut,
         this.portViewOut,
         this.availNamesOut,
         this.availPortsOut
      );
      makeScrollWidget(
         wbp,
         arg -> mainToName.getOrDefault(arg, "--"),
         arg -> mainToIn.getOrDefault(arg, List.of()),
         this.nameViewIn,
         this.portViewIn,
         this.availNamesIn,
         this.availPortsIn
      );
      this.redoLayout();
   }
}
