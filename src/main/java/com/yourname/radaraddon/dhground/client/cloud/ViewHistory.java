package com.yourname.radaraddon.dhground.client.cloud;

/** Detect discontinuities of the main camera, ignoring ordinary flight,
 * temporal projection jitter and yaw crossing the +/-180 degree seam. */
final class ViewHistory {
    private int world,entity,view,width,height;
    private double x,y,z;
    private float yaw,pitch,scale;

    boolean changed(int world,int entity,int view,int width,int height,double x,double y,double z,
                    float yaw,float pitch,float scale){
        double dx=x-this.x,dy=y-this.y,dz=z-this.z;
        float turn=Math.abs((yaw-this.yaw)%360f);
        boolean cut=this.world!=world || this.entity!=entity || this.view!=view ||
                width!=this.width || height!=this.height || dx*dx+dy*dy+dz*dz>64*64 ||
                Math.min(turn,360-turn)>55 || Math.abs(pitch-this.pitch)>55 ||
                Math.abs(scale-this.scale)>.25f*Math.max(.001f,Math.abs(this.scale));
        this.world=world; this.entity=entity; this.view=view; this.width=width; this.height=height;
        this.x=x; this.y=y; this.z=z; this.yaw=yaw; this.pitch=pitch; this.scale=scale;
        return cut;
    }
}
