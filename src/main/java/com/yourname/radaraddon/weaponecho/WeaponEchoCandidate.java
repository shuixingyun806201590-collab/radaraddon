package com.yourname.radaraddon.weaponecho;
import net.minecraft.world.entity.Entity;
record WeaponEchoCandidate(Entity entity,WeaponEchoRow row,double distance,int interval){}
