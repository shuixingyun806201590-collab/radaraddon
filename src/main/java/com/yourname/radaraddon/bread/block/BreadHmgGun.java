package com.yourname.radaraddon.bread.block;

import java.util.UUID;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

/** The three firing heavy machine guns share this. */
public interface BreadHmgGun {
	double aimYaw();
	double aimPitch();
	void setAim(double yaw, double pitch);
	int belt();
	void setBelt(int n);
	Container items();
	UUID operator();
	void setOperator(UUID id);
	long triggerUntil();
	void setTriggerUntil(long tick);
	long reloadUntil();
	void setReloadUntil(long tick);
	long lastShotTick();
	void setLastShotTick(long tick);
	int fireIntervalTicks();
	float damage();
	boolean firingFlash();
	void setFiringFlash(boolean on);
	ItemStack ammoStack();
}
