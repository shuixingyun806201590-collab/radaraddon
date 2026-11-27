package com.yourname.radaraddon.weaponecho;
import com.yourname.radaraddon.munition.runtime.net.MunitionEventPacket;
import java.util.*;
final class ExplosionEchoWorld {
    final ArrayList<MunitionEventPacket> pending=new ArrayList<>();
    final ArrayList<MunitionEventPacket> logical=new ArrayList<>();
    final UUID[] owners = new UUID[16];
    long tick=Long.MIN_VALUE,overflow;
}
