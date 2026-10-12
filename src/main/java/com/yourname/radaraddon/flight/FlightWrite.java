package com.yourname.radaraddon.flight;

/** 内核算出的下一拍速度。位置是预测值，主线程只写速度，避免和实体碰撞位移叠成两步。 */
public final class FlightWrite {

    public int entityId;
    public long uuidMost;
    public long uuidLeast;
    public long gameTime;
    public double px;
    public double py;
    public double pz;
    public double vx;
    public double vy;
    public double vz;
    public double bodyX;
    public double bodyY;
    public double bodyZ;
    public boolean gravity;
    public boolean overshot;
    public boolean steered;
}
