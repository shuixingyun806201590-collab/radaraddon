package com.verr1.controlcraft.content.gui.screens;

import com.mojang.blaze3d.platform.InputConstants.Type;
import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.verr1.controlcraft.content.gui.widgets.FormattedLabel;
import com.verr1.controlcraft.foundation.input.ControlChairAxis;
import com.verr1.controlcraft.foundation.input.ControlChairBindingsProfile;
import com.verr1.controlcraft.foundation.input.ControlChairBindingsStore;
import com.verr1.controlcraft.foundation.input.ControlChairButton;
import com.verr1.controlcraft.foundation.input.ControlChairGamepadManager;
import com.verr1.controlcraft.foundation.managers.ClientControlChairManager;
import java.util.Locale;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.Button.OnPress;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

@OnlyIn(Dist.CLIENT)
public class ControlChairBindingsScreen extends AbstractSimiScreen {
   private static final int WINDOW_WIDTH = 464;
   private static final int WINDOW_HEIGHT = 268;
   private static final int ROWS_PER_PAGE = 8;
   private static final int TITLE_COLOR = 15856891;
   private static final int LABEL_COLOR = 14147307;
   private static final int HEADER_COLOR = 11187399;
   private static final int FOOTER_COLOR = 12437208;
   private static final int BORDER_COLOR = -15724010;
   private static final int PANEL_TOP_COLOR = -13091772;
   private static final int PANEL_BOTTOM_COLOR = -14473684;
   private static final int TITLE_BAR_TOP = -11709600;
   private static final int TITLE_BAR_BOTTOM = -12960185;
   private static final int SECTION_COLOR = 1712394775;
   private static final int DIVIDER_COLOR = -9998723;
   private static final int ACCENT_COLOR = -9472174;
   private static final int SIDE_PADDING = 12;
   private static final int TOP_CONTROLS_Y = 24;
   private static final int HEADER_Y = 50;
   private static final int ROWS_Y = 62;
   private static final int FOOTER_Y = 236;
   private static final int BUTTON_HEIGHT = 15;
   private static final int ROW_SPACING = 4;
   private static final int COLUMN_SPACING = 6;
   private static final int LABEL_WIDTH = 42;
   private static final int SLOT_BUTTON_WIDTH = 102;
   private static final int CLEAR_BUTTON_WIDTH = 18;
   private static final int SENSITIVITY_WIDTH = 45;
   private static final int TAB_AXES_WIDTH = 62;
   private static final int TAB_BUTTONS_WIDTH = 78;
   private static final int PAGE_ARROW_WIDTH = 18;
   private static final int PAGE_LABEL_WIDTH = 58;
   private static final int RESET_BUTTON_WIDTH = 74;
   private static final int DONE_BUTTON_WIDTH = 60;
   private static final int BINDING_TEXT_PADDING = 6;
   private static final int SLIDER_TRACK_HEIGHT = 4;
   private static final int SLIDER_HANDLE_WIDTH = 6;
   private static final int SLIDER_HANDLE_HEIGHT = 9;
   private static final int SLIDER_TEXT_COLOR = 15856891;
   private static final int SLIDER_TEXT_DISABLED_COLOR = 8292250;
   private static final int SLIDER_TRACK_COLOR = -15263457;
   private static final int SLIDER_TRACK_FILL_COLOR = -9472174;
   private static final int SLIDER_TRACK_FILL_HOVER_COLOR = -7761052;
   private static final int SLIDER_HANDLE_COLOR = -1577481;
   private static final int SLIDER_HANDLE_DISABLED_COLOR = -7432280;
   private static final int MARQUEE_HOLD_MS = 420;
   private static final int MARQUEE_PIXELS_PER_SECOND = 42;
   private static final double MOUSE_CAPTURE_THRESHOLD = 8.0;
   private static final double GAMEPAD_AXIS_CAPTURE_THRESHOLD = 0.45;
   private final ControlChairBindingsProfile workingCopy = ControlChairBindingsStore.current().copy();
   private final ControlChairBindingsScreen.RowContext[] rows = new ControlChairBindingsScreen.RowContext[8];
   private GridLayout tabsLayout;
   private GridLayout pageLayout;
   private GridLayout headerLayout;
   private GridLayout footerLayout;
   private Button axesTabButton;
   private Button buttonsTabButton;
   private Button previousPageButton;
   private Button nextPageButton;
   private Button resetButton;
   private Button doneButton;
   private FormattedLabel pageIndicatorLabel;
   private FormattedLabel slotHeaderLabel;
   private FormattedLabel primaryHeaderLabel;
   private FormattedLabel secondaryHeaderLabel;
   private FormattedLabel sensitivityHeaderLabel;
   private ControlChairBindingsScreen.Category category = ControlChairBindingsScreen.Category.AXES;
   private int page = 0;
   @Nullable
   private ControlChairBindingsScreen.CaptureTarget captureTarget;
   private ControlChairGamepadManager.Snapshot captureBaseline = ControlChairGamepadManager.Snapshot.disconnected();
   private boolean ignoreNextMouseClick = false;
   private boolean ignoreNextMouseMove = false;
   private double lastMouseX = 0.0;
   private double lastMouseY = 0.0;

   public ControlChairBindingsScreen() {
      super(Component.m_237119_());
   }

   protected void m_7856_() {
      this.setWindowSize(464, 268);
      super.m_7856_();
      this.createControls();
      this.layoutControls();
      this.refreshRows();
   }

   public void m_86600_() {
      super.m_86600_();
      if (!ClientControlChairManager.hasActiveChair()) {
         this.m_7379_();
      } else {
         if (this.captureTarget != null) {
            this.pollGamepadCapture();
         }
      }
   }

   public boolean m_7933_(int keyCode, int scanCode, int modifiers) {
      if (this.captureTarget != null) {
         if (keyCode == 256) {
            this.finishCapture();
            return true;
         } else if (keyCode == 261 || keyCode == 259) {
            this.clearCaptureTargetBinding();
            return true;
         } else if (this.captureTarget.acceptsDigital()) {
            this.applyCapturedDigital(ControlChairBindingsProfile.DigitalBinding.key(keyCode));
            return true;
         } else {
            return true;
         }
      } else if (keyCode == 256) {
         this.m_7379_();
         return true;
      } else {
         return super.m_7933_(keyCode, scanCode, modifiers);
      }
   }

   public boolean m_6375_(double mouseX, double mouseY, int button) {
      boolean handled = super.m_6375_(mouseX, mouseY, button);
      if (this.ignoreNextMouseClick) {
         this.ignoreNextMouseClick = false;
         return true;
      } else if (this.captureTarget != null && this.captureTarget.acceptsDigital()) {
         this.applyCapturedDigital(ControlChairBindingsProfile.DigitalBinding.mouse(button));
         return true;
      } else {
         return handled;
      }
   }

   public void m_94757_(double mouseX, double mouseY) {
      super.m_94757_(mouseX, mouseY);
      double dx = mouseX - this.lastMouseX;
      double dy = mouseY - this.lastMouseY;
      this.lastMouseX = mouseX;
      this.lastMouseY = mouseY;
      if (this.captureTarget != null && this.captureTarget.acceptsAnalog()) {
         if (this.ignoreNextMouseMove) {
            this.ignoreNextMouseMove = false;
            return;
         }

         if (Math.abs(dx) >= Math.abs(dy) && Math.abs(dx) >= 8.0) {
            this.applyCapturedAnalog(
               dx > 0.0 ? ControlChairBindingsProfile.AnalogBinding.mouseYawPositive() : ControlChairBindingsProfile.AnalogBinding.mouseYawNegative()
            );
            return;
         }

         if (Math.abs(dy) >= 8.0) {
            this.applyCapturedAnalog(
               dy > 0.0 ? ControlChairBindingsProfile.AnalogBinding.mousePitchPositive() : ControlChairBindingsProfile.AnalogBinding.mousePitchNegative()
            );
         }
      }
   }

   public void m_7379_() {
      ControlChairBindingsStore.replace(this.workingCopy);
      super.m_7379_();
   }

   protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
      this.renderPanelBackground(graphics);
      graphics.m_280653_(this.f_96547_, Component.m_237113_("Control Chair Bindings"), this.guiLeft + this.windowWidth / 2, this.guiTop + 10, 15856891);
      int contentLeft = this.contentLeft();
      int footerButtonsX = contentLeft + this.contentWidth() - this.layoutWidth(this.footerLayout);
      int footerTextWidth = Math.max(0, footerButtonsX - contentLeft - 6);
      graphics.m_280614_(this.f_96547_, this.trimText(this.footerText(), footerTextWidth), contentLeft, this.guiTop + 236 + 6, 12437208, false);
   }

   protected void renderWindowForeground(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
      this.renderBindingButtonText(graphics);
      super.renderWindowForeground(graphics, mouseX, mouseY, partialTicks);
   }

   private void createControls() {
      this.tabsLayout = new GridLayout();
      this.pageLayout = new GridLayout();
      this.headerLayout = new GridLayout();
      this.footerLayout = new GridLayout();
      this.axesTabButton = this.button(Component.m_237113_("Axes"), button -> this.switchCategory(ControlChairBindingsScreen.Category.AXES), 62);
      this.buttonsTabButton = this.button(Component.m_237113_("Buttons"), button -> this.switchCategory(ControlChairBindingsScreen.Category.BUTTONS), 78);
      this.previousPageButton = this.button(Component.m_237113_("<"), button -> this.changePage(-1), 18);
      this.nextPageButton = this.button(Component.m_237113_(">"), button -> this.changePage(1), 18);
      this.resetButton = this.button(Component.m_237113_("Defaults"), button -> this.resetBindings(), 74);
      this.doneButton = this.button(CommonComponents.f_130655_, button -> this.m_7379_(), 60);
      this.pageIndicatorLabel = this.headerLabel(Component.m_237113_(this.pageLabel()), 58);
      this.slotHeaderLabel = this.headerLabel(Component.m_237113_("Slot"), 42);
      this.primaryHeaderLabel = this.headerLabel(this.primaryHeader(), 102);
      this.secondaryHeaderLabel = this.headerLabel(this.secondaryHeader(), 102);
      this.sensitivityHeaderLabel = this.headerLabel(this.sensitivityHeader(), 45);
      this.tabsLayout.m_264379_(this.axesTabButton, 0, 0);
      this.tabsLayout.m_264379_(this.buttonsTabButton, 0, 1);
      this.tabsLayout.m_267749_(6);
      this.pageLayout.m_264379_(this.previousPageButton, 0, 0);
      this.pageLayout.m_264379_(this.pageIndicatorLabel, 0, 1);
      this.pageLayout.m_264379_(this.nextPageButton, 0, 2);
      this.pageLayout.m_267749_(6);
      this.headerLayout.m_264379_(this.slotHeaderLabel, 0, 0);
      this.headerLayout.m_264379_(this.primaryHeaderLabel, 0, 1);
      this.headerLayout.m_264379_(this.spacerLabel(18), 0, 2);
      this.headerLayout.m_264379_(this.secondaryHeaderLabel, 0, 3);
      this.headerLayout.m_264379_(this.spacerLabel(18), 0, 4);
      this.headerLayout.m_264379_(this.sensitivityHeaderLabel, 0, 5);
      this.headerLayout.m_267749_(6);
      this.footerLayout.m_264379_(this.resetButton, 0, 0);
      this.footerLayout.m_264379_(this.doneButton, 0, 1);
      this.footerLayout.m_267749_(6);
      this.addLayoutWidgets(this.tabsLayout);
      this.addLayoutWidgets(this.pageLayout);
      this.addLayoutWidgets(this.headerLayout);
      this.addLayoutWidgets(this.footerLayout);

      for (int row = 0; row < 8; row++) {
         this.rows[row] = this.createRow(row);
         this.addLayoutWidgets(this.rows[row].layout);
      }
   }

   private void layoutControls() {
      int contentLeft = this.contentLeft();
      int contentWidth = this.contentWidth();
      this.positionLayout(this.tabsLayout, contentLeft, this.guiTop + 24);
      this.positionLayout(this.pageLayout, contentLeft + contentWidth - this.layoutWidth(this.pageLayout), this.guiTop + 24);
      this.positionLayout(this.headerLayout, contentLeft, this.guiTop + 50);
      this.positionLayout(this.footerLayout, contentLeft + contentWidth - this.layoutWidth(this.footerLayout), this.guiTop + 236);

      for (int row = 0; row < 8; row++) {
         int y = this.guiTop + 62 + row * 19;
         this.positionLayout(this.rows[row].layout, contentLeft, y);
      }
   }

   private ControlChairBindingsScreen.RowContext createRow(int rowIndex) {
      ControlChairBindingsScreen.RowContext context = new ControlChairBindingsScreen.RowContext();
      context.labelWidget = this.rowLabel();
      context.primaryButton = this.button(Component.m_237119_(), button -> this.runRowAction(rowIndex, ControlChairBindingsScreen.Slot.PRIMARY), 102);
      context.clearPrimaryButton = this.button(
         Component.m_237113_("X"), button -> this.runRowAction(rowIndex, ControlChairBindingsScreen.Slot.CLEAR_PRIMARY), 18
      );
      context.secondaryButton = this.button(Component.m_237119_(), button -> this.runRowAction(rowIndex, ControlChairBindingsScreen.Slot.SECONDARY), 102);
      context.clearSecondaryButton = this.button(
         Component.m_237113_("X"), button -> this.runRowAction(rowIndex, ControlChairBindingsScreen.Slot.CLEAR_SECONDARY), 18
      );
      context.sensitivitySlider = new ControlChairBindingsScreen.SensitivitySlider();
      context.layout = new GridLayout();
      context.layout.m_264379_(context.labelWidget, 0, 0);
      context.layout.m_264379_(context.primaryButton, 0, 1);
      context.layout.m_264379_(context.clearPrimaryButton, 0, 2);
      context.layout.m_264379_(context.secondaryButton, 0, 3);
      context.layout.m_264379_(context.clearSecondaryButton, 0, 4);
      context.layout.m_264379_(context.sensitivitySlider, 0, 5);
      context.layout.m_267749_(6);
      return context;
   }

   private Button button(Component message, OnPress onPress, int width) {
      return Button.m_253074_(message, onPress).m_252987_(0, 0, width, 15).m_253136_();
   }

   private FormattedLabel rowLabel() {
      return new FormattedLabel(0, 0, Component.m_237119_()).withTextStyle(style -> style.m_178520_(14147307)).withWidth(42);
   }

   private FormattedLabel headerLabel(Component text, int width) {
      return new FormattedLabel(0, 0, text).withTextStyle(style -> style.m_178520_(11187399)).withWidth(width);
   }

   private FormattedLabel spacerLabel(int width) {
      return new FormattedLabel(0, 0, Component.m_237119_()).withWidth(width);
   }

   private void addLayoutWidgets(GridLayout layout) {
      layout.m_264134_(x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      });
   }

   private void positionLayout(GridLayout layout, int x, int y) {
      layout.m_264036_();
      layout.m_252865_(x);
      layout.m_253211_(y);
      layout.m_264036_();
   }

   private int layoutWidth(GridLayout layout) {
      layout.m_264036_();
      return layout.m_5711_();
   }

   private int contentWidth() {
      return this.layoutWidth(this.headerLayout);
   }

   private int contentLeft() {
      return this.guiLeft + Math.max(12, (this.windowWidth - this.contentWidth()) / 2);
   }

   private void switchCategory(ControlChairBindingsScreen.Category nextCategory) {
      if (this.category != nextCategory) {
         this.category = nextCategory;
         this.page = 0;
         this.finishCapture();
         this.refreshRows();
      }
   }

   private void changePage(int delta) {
      int nextPage = Math.max(0, Math.min(this.page + delta, this.totalPages() - 1));
      if (nextPage != this.page) {
         this.page = nextPage;
         this.finishCapture();
         this.refreshRows();
      }
   }

   private void resetBindings() {
      ControlChairBindingsProfile defaults = ControlChairBindingsProfile.defaults();

      for (ControlChairBindingsProfile.AxisDirection direction : ControlChairBindingsProfile.AxisDirection.VALUES) {
         this.workingCopy.setDirectionAnalogBinding(direction, defaults.directionBinding(direction).analogBinding());
         this.workingCopy.setDirectionButtonBinding(direction, defaults.directionBinding(direction).buttonBinding());
      }

      for (ControlChairAxis axis : ControlChairAxis.VALUES) {
         this.workingCopy.setAxisSensitivity(axis, defaults.axisSensitivity(axis));
      }

      for (ControlChairButton button : ControlChairButton.VALUES) {
         this.workingCopy.setButtonBindings(button, defaults.buttonBindings(button));
      }

      this.finishCapture();
      this.refreshRows();
   }

   private void runRowAction(int rowIndex, ControlChairBindingsScreen.Slot slot) {
      ControlChairBindingsScreen.RowContext context = this.rows[rowIndex];
      if (context.visible) {
         switch (slot) {
            case PRIMARY:
               context.primaryAction.run();
               break;
            case CLEAR_PRIMARY:
               context.clearPrimaryAction.run();
               break;
            case SECONDARY:
               context.secondaryAction.run();
               break;
            case CLEAR_SECONDARY:
               context.clearSecondaryAction.run();
         }
      }
   }

   private void refreshRows() {
      this.axesTabButton.f_93623_ = this.category != ControlChairBindingsScreen.Category.AXES;
      this.buttonsTabButton.f_93623_ = this.category != ControlChairBindingsScreen.Category.BUTTONS;
      this.previousPageButton.f_93623_ = this.page > 0;
      this.nextPageButton.f_93623_ = this.page + 1 < this.totalPages();
      this.pageIndicatorLabel.setTextOnly(this.styled(this.pageLabel(), 11187399));
      this.primaryHeaderLabel.setTextOnly(this.styled(this.primaryHeader(), 11187399));
      this.secondaryHeaderLabel.setTextOnly(this.styled(this.secondaryHeader(), 11187399));
      this.sensitivityHeaderLabel.setTextOnly(this.styled(this.sensitivityHeader(), 11187399));

      for (int row = 0; row < 8; row++) {
         ControlChairBindingsScreen.RowContext context = this.rows[row];
         int index = this.page * 8 + row;
         if (index >= this.entryCount()) {
            context.clear();
            this.applyRowContext(context);
         } else {
            if (this.category == ControlChairBindingsScreen.Category.AXES) {
               this.configureAxisRow(context, ControlChairBindingsProfile.AxisDirection.VALUES[index]);
            } else {
               this.configureButtonRow(context, ControlChairButton.VALUES[index]);
            }

            this.applyRowContext(context);
         }
      }
   }

   private void configureAxisRow(ControlChairBindingsScreen.RowContext context, ControlChairBindingsProfile.AxisDirection direction) {
      ControlChairBindingsProfile.DirectionBinding binding = this.workingCopy.directionBinding(direction);
      context.visible = true;
      context.label = this.styled(this.axisRowLabel(direction), 14147307);
      context.primaryLabel = this.analogBindingLabel(binding.analogBinding());
      context.secondaryLabel = this.digitalBindingLabel(binding.buttonBinding());
      context.primaryAction = () -> this.beginCapture(ControlChairBindingsScreen.CaptureTarget.axisAnalog(direction));
      context.clearPrimaryAction = () -> {
         this.workingCopy.setDirectionAnalogBinding(direction, ControlChairBindingsProfile.AnalogBinding.unbound());
         this.finishCapture();
         this.refreshRows();
      };
      context.secondaryAction = () -> this.beginCapture(ControlChairBindingsScreen.CaptureTarget.axisDigital(direction));
      context.clearSecondaryAction = () -> {
         this.workingCopy.setDirectionButtonBinding(direction, ControlChairBindingsProfile.DigitalBinding.unbound());
         this.finishCapture();
         this.refreshRows();
      };
      context.showSensitivity = direction.positive();
      context.sensitivityAxis = direction.axis();
      context.sensitivity = this.workingCopy.axisSensitivity(direction.axis());
   }

   private void configureButtonRow(ControlChairBindingsScreen.RowContext context, ControlChairButton button) {
      ControlChairBindingsProfile.ButtonBindings bindings = this.workingCopy.buttonBindings(button);
      context.visible = true;
      context.label = this.styled(this.buttonRowLabel(button), 14147307);
      context.primaryLabel = this.digitalBindingLabel(bindings.primary());
      context.secondaryLabel = this.digitalBindingLabel(bindings.secondary());
      context.primaryAction = () -> this.beginCapture(ControlChairBindingsScreen.CaptureTarget.buttonPrimary(button));
      context.clearPrimaryAction = () -> {
         this.workingCopy.setButtonPrimaryBinding(button, ControlChairBindingsProfile.DigitalBinding.unbound());
         this.finishCapture();
         this.refreshRows();
      };
      context.secondaryAction = () -> this.beginCapture(ControlChairBindingsScreen.CaptureTarget.buttonSecondary(button));
      context.clearSecondaryAction = () -> {
         this.workingCopy.setButtonSecondaryBinding(button, ControlChairBindingsProfile.DigitalBinding.unbound());
         this.finishCapture();
         this.refreshRows();
      };
      context.showSensitivity = false;
      context.sensitivityAxis = null;
      context.sensitivity = 1.0;
   }

   private void applyRowContext(ControlChairBindingsScreen.RowContext context) {
      context.labelWidget.f_93624_ = context.visible;
      context.primaryButton.f_93624_ = context.visible;
      context.clearPrimaryButton.f_93624_ = context.visible;
      context.secondaryButton.f_93624_ = context.visible;
      context.clearSecondaryButton.f_93624_ = context.visible;
      context.sensitivitySlider.f_93624_ = context.visible && context.showSensitivity;
      context.primaryButton.f_93623_ = context.visible;
      context.clearPrimaryButton.f_93623_ = context.visible;
      context.secondaryButton.f_93623_ = context.visible;
      context.clearSecondaryButton.f_93623_ = context.visible;
      context.sensitivitySlider.f_93623_ = context.visible && context.showSensitivity;
      context.labelWidget.setTextOnly(context.label);
      context.primaryButton.m_93666_(CommonComponents.f_237098_);
      context.primaryButton.m_257544_(context.visible ? Tooltip.m_257550_(context.primaryLabel) : null);
      context.secondaryButton.m_93666_(CommonComponents.f_237098_);
      context.secondaryButton.m_257544_(context.visible ? Tooltip.m_257550_(context.secondaryLabel) : null);
      if (context.showSensitivity && context.sensitivityAxis != null) {
         context.sensitivitySlider.bind(context.sensitivityAxis, context.sensitivity);
      } else {
         context.sensitivitySlider.clearBinding();
      }
   }

   private void beginCapture(ControlChairBindingsScreen.CaptureTarget nextTarget) {
      this.captureTarget = nextTarget;
      this.captureBaseline = ControlChairGamepadManager.snapshot().copy();
      this.ignoreNextMouseClick = true;
      this.ignoreNextMouseMove = true;
   }

   private void finishCapture() {
      this.captureTarget = null;
      this.ignoreNextMouseClick = false;
      this.ignoreNextMouseMove = false;
   }

   private void clearCaptureTargetBinding() {
      if (this.captureTarget != null) {
         switch (this.captureTarget.slotType) {
            case AXIS_ANALOG:
               this.workingCopy.setDirectionAnalogBinding(this.captureTarget.axisDirection, ControlChairBindingsProfile.AnalogBinding.unbound());
               break;
            case AXIS_DIGITAL:
               this.workingCopy.setDirectionButtonBinding(this.captureTarget.axisDirection, ControlChairBindingsProfile.DigitalBinding.unbound());
               break;
            case BUTTON_PRIMARY:
               this.workingCopy.setButtonPrimaryBinding(this.captureTarget.button, ControlChairBindingsProfile.DigitalBinding.unbound());
               break;
            case BUTTON_SECONDARY:
               this.workingCopy.setButtonSecondaryBinding(this.captureTarget.button, ControlChairBindingsProfile.DigitalBinding.unbound());
         }

         this.finishCapture();
         this.refreshRows();
      }
   }

   private void applyCapturedDigital(ControlChairBindingsProfile.DigitalBinding binding) {
      if (this.captureTarget != null) {
         switch (this.captureTarget.slotType) {
            case AXIS_ANALOG:
               return;
            case AXIS_DIGITAL:
               this.workingCopy.setDirectionButtonBinding(this.captureTarget.axisDirection, binding);
               break;
            case BUTTON_PRIMARY:
               this.workingCopy.setButtonPrimaryBinding(this.captureTarget.button, binding);
               break;
            case BUTTON_SECONDARY:
               this.workingCopy.setButtonSecondaryBinding(this.captureTarget.button, binding);
         }

         this.finishCapture();
         this.refreshRows();
      }
   }

   private void applyCapturedAnalog(ControlChairBindingsProfile.AnalogBinding binding) {
      if (this.captureTarget != null && this.captureTarget.acceptsAnalog()) {
         this.workingCopy.setDirectionAnalogBinding(this.captureTarget.axisDirection, binding);
         this.finishCapture();
         this.refreshRows();
      }
   }

   private void pollGamepadCapture() {
      if (this.captureTarget != null) {
         ControlChairGamepadManager.Snapshot snapshot = ControlChairGamepadManager.snapshot();
         if (snapshot.connected()) {
            if (this.captureTarget.acceptsDigital()) {
               for (int button = 0; button < snapshot.buttons().length; button++) {
                  if (snapshot.buttonDown(button) && !this.captureBaseline.buttonDown(button)) {
                     this.applyCapturedDigital(ControlChairBindingsProfile.DigitalBinding.gamepad(button));
                     return;
                  }
               }
            } else {
               ControlChairBindingsProfile.AnalogBinding gamepadAxisBinding = this.detectGamepadAxisBinding(snapshot, this.captureBaseline);
               if (gamepadAxisBinding != null) {
                  this.applyCapturedAnalog(gamepadAxisBinding);
               }
            }
         }
      }
   }

   @Nullable
   private ControlChairBindingsProfile.AnalogBinding detectGamepadAxisBinding(
      ControlChairGamepadManager.Snapshot snapshot, ControlChairGamepadManager.Snapshot baseline
   ) {
      double bestDelta = 0.45;
      ControlChairBindingsProfile.AnalogBinding bestBinding = null;

      for (int axis = 0; axis < snapshot.axes().length; axis++) {
         double current = this.normalizedAxisValue(snapshot, axis);
         double previous = this.normalizedAxisValue(baseline, axis);
         double delta = current - previous;
         double magnitude = Math.abs(delta);
         if (!(magnitude < bestDelta)) {
            if (!(delta >= 0.0) && !this.isTriggerAxis(snapshot, axis)) {
               bestBinding = ControlChairBindingsProfile.AnalogBinding.gamepadAxisNegative(axis);
               bestDelta = magnitude;
            } else {
               bestBinding = ControlChairBindingsProfile.AnalogBinding.gamepadAxisPositive(axis);
               bestDelta = magnitude;
            }
         }
      }

      return bestBinding;
   }

   private double normalizedAxisValue(ControlChairGamepadManager.Snapshot snapshot, int axis) {
      double raw = (double)snapshot.axisValue(axis);
      if (this.isTriggerAxis(snapshot, axis)) {
         raw = (raw + 1.0) * 0.5;
      }

      return Math.abs(raw) < 0.15 ? 0.0 : raw;
   }

   private boolean isTriggerAxis(ControlChairGamepadManager.Snapshot snapshot, int axis) {
      return snapshot.mappedGamepad() && (axis == 4 || axis == 5);
   }

   private int totalPages() {
      return Math.max(1, (this.entryCount() + 8 - 1) / 8);
   }

   private int entryCount() {
      return this.category == ControlChairBindingsScreen.Category.AXES
         ? ControlChairBindingsProfile.AxisDirection.VALUES.length
         : ControlChairButton.VALUES.length;
   }

   private Component primaryHeader() {
      return this.category == ControlChairBindingsScreen.Category.AXES ? Component.m_237113_("Axis") : Component.m_237113_("Button A");
   }

   private Component secondaryHeader() {
      return this.category == ControlChairBindingsScreen.Category.AXES ? Component.m_237113_("Button") : Component.m_237113_("Button B");
   }

   private Component sensitivityHeader() {
      return this.category == ControlChairBindingsScreen.Category.AXES ? Component.m_237113_("Gain") : Component.m_237119_();
   }

   private String pageLabel() {
      return "Page " + (this.page + 1) + "/" + this.totalPages();
   }

   private Component footerText() {
      if (this.captureTarget != null) {
         return this.captureTarget.acceptsAnalog()
            ? Component.m_237113_("Listening for axis input: move mouse or gamepad, Esc cancels")
            : Component.m_237113_("Listening for button input: key, mouse, or gamepad, Esc cancels");
      } else {
         ControlChairGamepadManager.Snapshot snapshot = ControlChairGamepadManager.snapshot();
         if (snapshot.connected()) {
            String name = snapshot.name() == null ? "Gamepad Connected" : "Gamepad: " + snapshot.name();
            return Component.m_237113_(name);
         } else {
            return Component.m_237113_("Axis gain is shared by +/- rows and applies to the final output");
         }
      }
   }

   private Component digitalBindingLabel(ControlChairBindingsProfile.DigitalBinding binding) {
      if (!binding.isBound()) {
         return Component.m_237113_("None");
      } else {
         return (Component)(switch (binding.type()) {
            case NONE -> Component.m_237113_("None");
            case KEYBOARD_KEY -> Type.KEYSYM.m_84895_(binding.code()).m_84875_();
            case MOUSE_BUTTON -> Component.m_237113_(this.mouseButtonLabel(binding.code()));
            case GAMEPAD_BUTTON -> Component.m_237113_(ControlChairGamepadManager.buttonLabel(binding.code()));
         });
      }
   }

   private Component analogBindingLabel(ControlChairBindingsProfile.AnalogBinding binding) {
      if (!binding.isBound()) {
         return Component.m_237113_("None");
      } else {
         return switch (binding.type()) {
            case NONE -> Component.m_237113_("None");
            case GAMEPAD_AXIS_POSITIVE -> Component.m_237113_(ControlChairGamepadManager.axisLabel(binding.code()) + " +");
            case GAMEPAD_AXIS_NEGATIVE -> Component.m_237113_(ControlChairGamepadManager.axisLabel(binding.code()) + " -");
            case MOUSE_YAW_POSITIVE -> Component.m_237113_("Mouse Yaw +");
            case MOUSE_YAW_NEGATIVE -> Component.m_237113_("Mouse Yaw -");
            case MOUSE_PITCH_POSITIVE -> Component.m_237113_("Mouse Pitch +");
            case MOUSE_PITCH_NEGATIVE -> Component.m_237113_("Mouse Pitch -");
         };
      }
   }

   private Component trimText(Component component, int maxWidth) {
      String text = component.getString();
      if (this.f_96547_.m_92895_(text) <= maxWidth) {
         return Component.m_237113_(text);
      } else {
         String trimmed = this.f_96547_.m_92834_(text, Math.max(0, maxWidth - this.f_96547_.m_92895_("...")));
         return Component.m_237113_(trimmed + "...");
      }
   }

   private Component styled(String text, int color) {
      return Component.m_237113_(text).m_130938_(style -> style.m_178520_(color));
   }

   private Component styled(Component component, int color) {
      return Component.m_237113_(component.getString()).m_130938_(style -> style.m_178520_(color));
   }

   private String mouseButtonLabel(int button) {
      return switch (button) {
         case 0 -> "Mouse L";
         case 1 -> "Mouse R";
         case 2 -> "Mouse M";
         default -> "Mouse " + button;
      };
   }

   private String axisRowLabel(ControlChairBindingsProfile.AxisDirection direction) {
      return switch (direction) {
         case YAW_POS -> "Yaw+";
         case YAW_NEG -> "Yaw-";
         case PITCH_POS -> "Pit+";
         case PITCH_NEG -> "Pit-";
         case ROLL_POS -> "Rol+";
         case ROLL_NEG -> "Rol-";
         case THRUST_POS -> "Thr+";
         case THRUST_NEG -> "Thr-";
      };
   }

   private String buttonRowLabel(ControlChairButton button) {
      return "B" + button.ordinal();
   }

   private static double sensitivityToSlider(double sensitivity) {
      double clamped = ControlChairBindingsProfile.clampSensitivity(sensitivity);
      return (clamped - 0.1) / 4.9;
   }

   private static double sliderToSensitivity(double sliderValue) {
      return 0.1 + sliderValue * 4.9;
   }

   private static double snapSensitivity(double sensitivity) {
      double snapped = (double)Math.round(ControlChairBindingsProfile.clampSensitivity(sensitivity) * 10.0) / 10.0;
      return ControlChairBindingsProfile.clampSensitivity(snapped);
   }

   private void renderPanelBackground(GuiGraphics graphics) {
      int left = this.guiLeft;
      int top = this.guiTop;
      int right = this.guiLeft + this.windowWidth;
      int bottom = this.guiTop + this.windowHeight;
      graphics.m_280509_(left, top, right, bottom, -15724010);
      graphics.m_280024_(left + 1, top + 1, right - 1, bottom - 1, -13091772, -14473684);
      graphics.m_280024_(left + 1, top + 1, right - 1, top + 30, -11709600, -12960185);
      graphics.m_280509_(left + 1, bottom - 6, right - 1, bottom - 1, -9472174);
      int contentLeft = this.contentLeft() - 6;
      int contentRight = this.contentLeft() + this.contentWidth() + 6;
      graphics.m_280509_(contentLeft, this.guiTop + 50 - 6, contentRight, this.guiTop + 236 - 10, 1712394775);
      graphics.m_280656_(left + 1, right - 2, top + 30, -9998723);
      graphics.m_280656_(contentLeft, contentRight, this.guiTop + 50 - 8, -9998723);
      graphics.m_280656_(contentLeft, contentRight, this.guiTop + 236 - 8, -9998723);
   }

   private void renderBindingButtonText(GuiGraphics graphics) {
      for (ControlChairBindingsScreen.RowContext context : this.rows) {
         if (context.visible) {
            this.renderButtonText(graphics, context.primaryButton, context.primaryLabel);
            this.renderButtonText(graphics, context.secondaryButton, context.secondaryLabel);
         }
      }
   }

   private void renderButtonText(GuiGraphics graphics, Button button, Component text) {
      if (button.f_93624_) {
         String label = text.getString();
         if (!label.isEmpty()) {
            int left = button.m_252754_() + 6;
            int right = button.m_252754_() + button.m_5711_() - 6;
            int availableWidth = right - left;
            if (availableWidth > 0) {
               int textWidth = this.f_96547_.m_92895_(label);
               int drawY = button.m_252907_() + (button.m_93694_() - 9) / 2;
               int drawX;
               if (textWidth <= availableWidth) {
                  drawX = left + (availableWidth - textWidth) / 2;
               } else {
                  int overflow = textWidth - availableWidth;
                  int offset = button.m_198029_() ? this.marqueeOffset(overflow) : 0;
                  drawX = left - offset;
               }

               int color = button.f_93623_ ? 16777215 : 10526880;
               graphics.m_280588_(left, button.m_252907_() + 2, right, button.m_252907_() + button.m_93694_() - 2);
               graphics.m_280056_(this.f_96547_, label, drawX, drawY, color, false);
               graphics.m_280618_();
            }
         }
      }
   }

   private int marqueeOffset(int overflow) {
      if (overflow <= 0) {
         return 0;
      } else {
         double travelDuration = (double)overflow * 1000.0 / 42.0;
         double cycle = 420.0 + travelDuration + 420.0 + travelDuration;
         double phase = (double)Util.m_137550_() % cycle;
         if (phase < 420.0) {
            return 0;
         } else {
            phase -= 420.0;
            if (phase < travelDuration) {
               return (int)Math.round((double)overflow * (phase / travelDuration));
            } else {
               phase -= travelDuration;
               if (phase < 420.0) {
                  return overflow;
               } else {
                  phase -= 420.0;
                  return overflow - (int)Math.round((double)overflow * (phase / travelDuration));
               }
            }
         }
      }
   }

   private static enum CaptureSlotType {
      AXIS_ANALOG,
      AXIS_DIGITAL,
      BUTTON_PRIMARY,
      BUTTON_SECONDARY;
   }

   private static record CaptureTarget(
      ControlChairBindingsScreen.CaptureSlotType slotType,
      @Nullable ControlChairBindingsProfile.AxisDirection axisDirection,
      @Nullable ControlChairButton button
   ) {
      private static ControlChairBindingsScreen.CaptureTarget axisAnalog(ControlChairBindingsProfile.AxisDirection direction) {
         return new ControlChairBindingsScreen.CaptureTarget(ControlChairBindingsScreen.CaptureSlotType.AXIS_ANALOG, direction, null);
      }

      private static ControlChairBindingsScreen.CaptureTarget axisDigital(ControlChairBindingsProfile.AxisDirection direction) {
         return new ControlChairBindingsScreen.CaptureTarget(ControlChairBindingsScreen.CaptureSlotType.AXIS_DIGITAL, direction, null);
      }

      private static ControlChairBindingsScreen.CaptureTarget buttonPrimary(ControlChairButton button) {
         return new ControlChairBindingsScreen.CaptureTarget(ControlChairBindingsScreen.CaptureSlotType.BUTTON_PRIMARY, null, button);
      }

      private static ControlChairBindingsScreen.CaptureTarget buttonSecondary(ControlChairButton button) {
         return new ControlChairBindingsScreen.CaptureTarget(ControlChairBindingsScreen.CaptureSlotType.BUTTON_SECONDARY, null, button);
      }

      private boolean acceptsDigital() {
         return this.slotType != ControlChairBindingsScreen.CaptureSlotType.AXIS_ANALOG;
      }

      private boolean acceptsAnalog() {
         return this.slotType == ControlChairBindingsScreen.CaptureSlotType.AXIS_ANALOG;
      }
   }

   private static enum Category {
      AXES,
      BUTTONS;
   }

   private static class RowContext {
      private boolean visible = false;
      private boolean showSensitivity = false;
      @Nullable
      private ControlChairAxis sensitivityAxis = null;
      private double sensitivity = 1.0;
      private Component label = Component.m_237119_();
      private Component primaryLabel = Component.m_237119_();
      private Component secondaryLabel = Component.m_237119_();
      private Runnable primaryAction = () -> {
      };
      private Runnable clearPrimaryAction = () -> {
      };
      private Runnable secondaryAction = () -> {
      };
      private Runnable clearSecondaryAction = () -> {
      };
      private GridLayout layout;
      private FormattedLabel labelWidget;
      private Button primaryButton;
      private Button clearPrimaryButton;
      private Button secondaryButton;
      private Button clearSecondaryButton;
      private ControlChairBindingsScreen.SensitivitySlider sensitivitySlider;

      private void clear() {
         this.visible = false;
         this.showSensitivity = false;
         this.sensitivityAxis = null;
         this.sensitivity = 1.0;
         this.label = Component.m_237119_();
         this.primaryLabel = Component.m_237119_();
         this.secondaryLabel = Component.m_237119_();
         this.primaryAction = () -> {
         };
         this.clearPrimaryAction = () -> {
         };
         this.secondaryAction = () -> {
         };
         this.clearSecondaryAction = () -> {
         };
      }
   }

   private final class SensitivitySlider extends AbstractSliderButton {
      @Nullable
      private ControlChairAxis axis = null;
      private boolean suppressWrite = false;

      private SensitivitySlider() {
         super(0, 0, 45, 15, Component.m_237119_(), ControlChairBindingsScreen.sensitivityToSlider(1.0));
         this.m_5695_();
      }

      private void bind(ControlChairAxis axis, double sensitivity) {
         this.axis = axis;
         this.setSensitivityInternal(sensitivity);
      }

      private void clearBinding() {
         this.axis = null;
      }

      private void setSensitivityInternal(double sensitivity) {
         this.suppressWrite = true;
         this.f_93577_ = ControlChairBindingsScreen.sensitivityToSlider(ControlChairBindingsScreen.snapSensitivity(sensitivity));
         this.m_5695_();
         this.suppressWrite = false;
      }

      private double currentSensitivity() {
         return ControlChairBindingsScreen.snapSensitivity(ControlChairBindingsScreen.sliderToSensitivity(this.f_93577_));
      }

      protected void m_5695_() {
         this.m_93666_(Component.m_237113_(String.format(Locale.ROOT, "%.1f", this.currentSensitivity())));
      }

      public void m_87963_(GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
         int left = this.m_252754_();
         int top = this.m_252907_();
         int width = this.m_5711_();
         int height = this.m_93694_();
         int textColor = this.f_93623_ ? 15856891 : 8292250;
         int trackLeft = left + 1;
         int trackRight = left + width - 1;
         int trackY = top + height - 4 - 1;
         int handleTravel = Math.max(0, trackRight - trackLeft - 6);
         int handleX = trackLeft + (int)Math.round((double)handleTravel * this.f_93577_);
         int handleY = trackY - 2;
         int fillRight = trackLeft + (int)Math.round((double)(trackRight - trackLeft) * this.f_93577_);
         graphics.m_280653_(ControlChairBindingsScreen.this.f_96547_, this.m_6035_(), left + width / 2, top, textColor);
         graphics.m_280509_(trackLeft, trackY, trackRight, trackY + 4, -15263457);
         if (fillRight > trackLeft) {
            graphics.m_280509_(trackLeft, trackY, fillRight, trackY + 4, this.m_198029_() ? -7761052 : -9472174);
         }

         graphics.m_280509_(handleX, handleY, handleX + 6, handleY + 9, this.f_93623_ ? -1577481 : -7432280);
      }

      protected void m_5697_() {
         double snapped = this.currentSensitivity();
         this.f_93577_ = ControlChairBindingsScreen.sensitivityToSlider(snapped);
         this.m_5695_();
         if (!this.suppressWrite && this.axis != null) {
            ControlChairBindingsScreen.this.workingCopy.setAxisSensitivity(this.axis, snapped);
         }
      }
   }

   private static enum Slot {
      PRIMARY,
      CLEAR_PRIMARY,
      SECONDARY,
      CLEAR_SECONDARY;
   }
}
