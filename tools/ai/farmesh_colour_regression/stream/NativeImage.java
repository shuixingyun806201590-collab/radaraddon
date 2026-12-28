package com.mojang.blaze3d.platform;
public class NativeImage {
    public int phase;
    public int getPixelRGBA(int x,int y){return phase ^ (x+217*y)*0x324589df;}
}
