/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.gui.components.AbstractWidget
 */
package com.verr1.controlcraft.content.gui.layouts.api;

import java.util.Collection;
import net.minecraft.client.gui.components.AbstractWidget;

public interface TabListener {
    default public void onActivatedTab() {
    }

    default public void onRemovedTab() {
    }

    default public void onScreenTick() {
    }

    default public void onMessage(Message msg) {
    }

    default public void onAddRenderable(Collection<AbstractWidget> toAdd) {
    }

    default public void onClose() {
    }

    public record Message(String message) {
        public static Message PRE_APPLY = new Message("pre_apply");
        public static Message POST_APPLY = new Message("post_apply");
        public static Message POST_DO_LAYOUT = new Message("post_do_layout");
        public static Message POST_READ = new Message("post_READ");

        @Override
        public boolean equals(Object o) {
            if (o instanceof Message) {
                Message m = (Message)o;
                return m.message.equals(this.message);
            }
            return false;
        }
    }
}

