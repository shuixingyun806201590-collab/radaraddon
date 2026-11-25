package com.yourname.radaraddon.dhground.client;

/** Exact cloud geometry key; view, lighting and texture drift are not geometry. */
final class DhGroundCloudKey {
    private boolean valid;
    private double inner,reach,y,curve,curveFrom;
    private float rain;
    boolean matches(double i,double r,double h,double c,double f,float w) {
        return valid && Double.doubleToLongBits(inner)==Double.doubleToLongBits(i)
            && Double.doubleToLongBits(reach)==Double.doubleToLongBits(r)
            && Double.doubleToLongBits(y)==Double.doubleToLongBits(h)
            && Double.doubleToLongBits(curve)==Double.doubleToLongBits(c)
            && Double.doubleToLongBits(curveFrom)==Double.doubleToLongBits(f)
            && Float.floatToIntBits(rain)==Float.floatToIntBits(w);
    }
    void set(double i,double r,double h,double c,double f,float w) {
        inner=i; reach=r; y=h; curve=c; curveFrom=f; rain=w;
        valid=Double.isFinite(i)&&Double.isFinite(r)&&Double.isFinite(h)
            && Double.isFinite(c)&&Double.isFinite(f)&&Float.isFinite(w);
    }
    void clear() { valid=false; }
}
