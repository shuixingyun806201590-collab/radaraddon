package com.verr1.controlcraft.content.gui.layouts;

import com.verr1.controlcraft.content.gui.layouts.api.TabListener;

public interface SwitchableTabListener extends TabListener {
   default void onDoLayout() {
   }
}
