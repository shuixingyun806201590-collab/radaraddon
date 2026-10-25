/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.AllItems
 *  com.simibubi.create.AllKeys
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.world.InteractionHand
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.client.event.InputEvent$InteractionKeyMappingTriggered
 *  net.minecraftforge.client.event.InputEvent$MouseScrollingEvent
 *  net.minecraftforge.client.gui.overlay.ForgeGui
 *  net.minecraftforge.client.gui.overlay.IGuiOverlay
 *  net.minecraftforge.event.entity.player.PlayerInteractEvent$LeftClickEmpty
 *  net.minecraftforge.event.entity.player.PlayerInteractEvent$RightClickBlock
 *  org.joml.Matrix4d
 *  org.joml.Matrix4dc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.joml.primitives.AABBdc
 */
package com.verr1.controlcraft.content.gui.wand;

import com.simibubi.create.AllItems;
import com.simibubi.create.AllKeys;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.AbstractMotor;
import com.verr1.controlcraft.content.blocks.motor.DynamicJointMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.DynamicRevoluteMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.KinematicJointMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.motor.KinematicRevoluteMotorBlockEntity;
import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlockEntity;
import com.verr1.controlcraft.content.blocks.slider.KinematicSliderBlockEntity;
import com.verr1.controlcraft.content.gui.wand.ModeSelectionScreen;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.type.WandModesType;
import com.verr1.controlcraft.foundation.type.descriptive.WandGUIModesType;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftItems;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.awt.Color;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;

@OnlyIn(value=Dist.CLIENT)
public class WandGUI
implements IGuiOverlay {
    private final ModeSelectionScreen selectionScreen;
    public WandModesType currentType = WandModesType.DESTROY;
    private boolean shouldSetModeByLooking = false;
    private boolean isConnecting = false;

    public WandGUI() {
        this.selectionScreen = new ModeSelectionScreen(WandGUIModesType.getAllTypes(), this::setMode);
    }

    public void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (Minecraft.m_91087_().f_91080_ != null) {
            return;
        }
        if (this.selectionScreen.focused) {
            this.selectionScreen.cycle((int)event.getScrollDelta());
            event.setCanceled(true);
        }
    }

    public void onKeyInput(int key, boolean pressed) {
        if (!WandGUI.isClientWandInHand()) {
            return;
        }
        if (key != AllKeys.TOOL_MENU.getBoundCode()) {
            return;
        }
        if (pressed && !this.selectionScreen.focused) {
            this.selectionScreen.focused = true;
        }
        if (!pressed && this.selectionScreen.focused) {
            this.selectionScreen.focused = false;
            this.selectionScreen.m_7379_();
        }
    }

    public void render(ForgeGui gui, GuiGraphics graphics, float partialTicks, int width, int height) {
        if (Minecraft.m_91087_().f_91066_.f_92062_) {
            return;
        }
        if (WandGUI.isClientWandInHand()) {
            this.selectionScreen.renderPassive(graphics, partialTicks);
        }
    }

    public static boolean isClientWandInHand() {
        return Optional.ofNullable(Minecraft.m_91087_().f_91074_).map(player -> player.m_21205_().m_41720_() == ControlCraftItems.ALL_IN_WAND.get()).orElse(false);
    }

    public void setModeByLooking() {
        if (WandModesType.modeOf(this.currentType).isRunning()) {
            return;
        }
        Optional.ofNullable(MinecraftUtils.lookingAt()).ifPresent(blockEntity -> {
            if (this.isConnecting) {
                if (blockEntity instanceof DynamicRevoluteMotorBlockEntity || blockEntity instanceof KinematicRevoluteMotorBlockEntity) {
                    this.currentType = WandModesType.SERVO;
                }
                if (blockEntity instanceof DynamicJointMotorBlockEntity || blockEntity instanceof KinematicJointMotorBlockEntity) {
                    this.currentType = WandModesType.JOINT;
                }
                if (blockEntity instanceof DynamicSliderBlockEntity || blockEntity instanceof KinematicSliderBlockEntity) {
                    this.currentType = WandModesType.SLIDER;
                }
                if (blockEntity instanceof AbstractJointBlockEntity) {
                    this.currentType = WandModesType.HINGE;
                }
            } else {
                this.currentType = WandModesType.DESTROY;
            }
            if (blockEntity instanceof CimulinkBlockEntity) {
                this.currentType = this.isConnecting ? WandModesType.LINK : WandModesType.DELINK;
            }
        });
    }

    public void renderOffset() {
        if (!WandGUI.isClientWandInHand() && !WandGUI.isWrenchInHand()) {
            return;
        }
        Optional.ofNullable(MinecraftUtils.lookingAt()).filter(AbstractMotor.class::isInstance).map(AbstractMotor.class::cast).ifPresent(motor -> {
            Matrix4dc transform = Optional.ofNullable(motor.getShipOn()).map(s -> s.getTransform().getShipToWorld()).orElse((Matrix4dc)new Matrix4d());
            Vector3d offsetCenter = transform.transformPosition(motor.getRotationCenterPosJOML());
            ClientOutliner.drawOutline(ValkyrienSkies.toMinecraft((AABBdc)MathUtils.centerWithRadius((Vector3dc)offsetCenter, 0.05)), Color.RED.getRGB(), "portPos", 0.4, 0.0625);
        });
    }

    public void tick() {
        if (!WandGUI.isClientWandInHand()) {
            return;
        }
        this.selectionScreen.update();
        if (this.shouldSetModeByLooking) {
            this.setModeByLooking();
        }
        WandModesType.modeOf(this.currentType).onTick();
        this.renderOffset();
    }

    public void select(WandSelection selection) {
        WandModesType.modeOf(this.currentType).onSelection(selection);
    }

    public void deselect() {
        WandModesType.modeOf(this.currentType).onDeselect();
    }

    public void flush() {
        WandModesType.modeOf(this.currentType).onClear();
    }

    public void confirm() {
        WandModesType.modeOf(this.currentType).onConfirm();
    }

    public void setMode(WandGUIModesType mode) {
        switch (mode) {
            case DISCONNECT: {
                this.currentType = WandModesType.DESTROY;
                break;
            }
            case DISCONNECT_ALL: {
                this.currentType = WandModesType.DESTROY_ALL;
                break;
            }
            case COMPILE: {
                this.currentType = WandModesType.COMPILE;
            }
        }
        this.shouldSetModeByLooking = mode == WandGUIModesType.CONNECT || mode == WandGUIModesType.DISCONNECT;
        this.isConnecting = mode == WandGUIModesType.CONNECT;
    }

    public void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().f_46443_) {
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!WandGUI.isClientWandInHand()) {
            return;
        }
        WandSelection selection = new WandSelection(event.getPos(), event.getFace(), event.getHitVec().m_82450_());
        this.select(selection);
    }

    public void onWandClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (WandGUI.isClientWandInHand()) {
            event.setSwingHand(false);
        }
    }

    public void onRightClickEmpty(boolean shiftDown) {
        if (!shiftDown) {
            this.confirm();
        }
        if (shiftDown) {
            this.flush();
        }
    }

    public void onLeftClickEmpty(PlayerInteractEvent.LeftClickEmpty event) {
        if (!event.getLevel().f_46443_) {
            return;
        }
        if (!WandGUI.isClientWandInHand()) {
            return;
        }
        this.flush();
    }

    public static boolean isWrenchInHand() {
        if (Minecraft.m_91087_().f_91074_ == null) {
            return false;
        }
        return Minecraft.m_91087_().f_91074_.m_21205_().m_150930_(AllItems.WRENCH.m_5456_());
    }
}

