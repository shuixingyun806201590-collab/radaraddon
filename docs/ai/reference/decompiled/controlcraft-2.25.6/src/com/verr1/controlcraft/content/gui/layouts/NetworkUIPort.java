package com.verr1.controlcraft.content.gui.layouts;

import com.verr1.controlcraft.content.gui.layouts.api.TabListener;
import java.util.Collection;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.layouts.GridLayout;
import org.jetbrains.annotations.Nullable;

public abstract class NetworkUIPort<T> implements TabListener {
   private final GridLayout layout = new GridLayout();
   protected boolean isActivated = false;
   public VerticalFlow parent;

   protected abstract void consume(T var1);

   protected abstract T provide();

   public void setParent(VerticalFlow parent) {
      this.parent = parent;
   }

   public GridLayout layout() {
      return this.layout;
   }

   @Nullable
   public VerticalFlow parent() {
      return this.parent;
   }

   public void onScreenInit() {
      this.initLayout(this.layout);
   }

   public void readToLayout() {
      this.writeGUI(this.provide());
   }

   @Override
   public void onActivatedTab() {
      this.isActivated = true;
      this.layout.m_264134_(e -> e.f_93624_ = true);
   }

   protected void redoLayout() {
      if (this.parent != null) {
         this.parent.redoLayout();
      }
   }

   @Override
   public void onAddRenderable(Collection<AbstractWidget> toAdd) {
      this.layout.m_264134_(toAdd::add);
   }

   @Override
   public void onRemovedTab() {
      this.isActivated = false;
      this.layout.m_264134_(e -> e.f_93624_ = false);
   }

   public final void writeFromLayout() {
      T value = this.readGUI();
      if (value != null) {
         this.consume(value);
      }
   }

   public abstract void initLayout(GridLayout var1);

   public abstract T readGUI();

   public abstract void writeGUI(T var1);
}
