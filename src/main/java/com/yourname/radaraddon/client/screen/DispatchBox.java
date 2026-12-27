package com.yourname.radaraddon.client.screen;

record DispatchBox(int x,int y,int w,int h) {
    int right() { return x+w; }
    int bottom() { return y+h; }
    int mid() { return x+w/2; }
}
