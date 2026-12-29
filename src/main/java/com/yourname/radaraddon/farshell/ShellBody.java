package com.yourname.radaraddon.farshell;

import java.util.BitSet;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Only the logical server thread mutates this slot. */
final class ShellBody {
    final int token;
    final long id;
    final String kind;
    final int faction;
    int entity=-1;
    Vec3 center=Vec3.ZERO, velocity=Vec3.ZERO, local;
    final Quaternionf rotation=new Quaternionf();
    int flags,visual;
    long seen,lastProbe;
    long hash;
    ShellScan scan;
    ShellShape shape;
    ShellMesh mesh;
    FarContact target;
    BitSet lost=new BitSet();
    boolean building,posed,shipMounted;
    int revision;
    ShellBody(int token,long id,String kind,int faction){
        this.token=token;this.id=id;this.kind=kind;this.faction=faction;
    }
    boolean ready(){return hash!=0 && (shape!=null||mesh!=null&&posed);}
    int period(){return target!=null||velocity.lengthSqr()<.04?10:velocity.lengthSqr()>4?2:4;}
}
