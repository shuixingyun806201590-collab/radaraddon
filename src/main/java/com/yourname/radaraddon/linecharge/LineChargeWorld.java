package com.yourname.radaraddon.linecharge;

import java.util.List;

/** What LineChargeRun needs from a level. LineChargeLevelWorld is the live adapter; the regression test fakes it. */
public interface LineChargeWorld {
    /** Height of the first free cell above the ground near nearY, or NaN when that chunk is not loaded. */
    double ground(double x,double z,double nearY);
    /** The same, the rope also lying on VS ships there except the one it was fired from (UR77-2). */
    default double ground(double x,double z,double nearY,long skipShip){return ground(x,z,nearY);}
    /** Living entities, vehicles and naval mines in a box (loaded chunks only). */
    List<LineChargeTarget> targets(double minX,double minY,double minZ,double maxX,double maxY,double maxZ);
    void damage(LineChargeLine line,LineChargeTarget target,double amount);
    /** Naval mine in the corridor: armed ones detonate, unarmed ones are destroyed. */
    void clearNavalMine(LineChargeLine line,LineChargeTarget mine);
    List<LineChargeTarget> ships(double minX,double minY,double minZ,double maxX,double maxY,double maxZ);
    void punchShip(LineChargeLine line,LineChargeTarget ship,double x,double y,double z);
    List<LineChargeTarget> ghostMines(double minX,double minZ,double maxX,double maxZ);
    void clearGhostMine(LineChargeLine line,LineChargeTarget mine);
    /**
     * One corridor block column: bread mines there are set off, ground layer and obstacles go to the destruction
     * service. Returns block candidates read, or -1 when the chunk is not loaded (wait).
     */
    int column(LineChargeLine line,int x,int z,double ropeY,double groundY);
    /** Pure display event, sent once per detonation. */
    void announceBlast(LineChargeLine line);
}
