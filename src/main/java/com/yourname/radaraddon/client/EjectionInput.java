package com.yourname.radaraddon.client;

/** A press while still riding, climbing or using a screen cannot carry into free fall. */
final class EjectionInput {
    private int seat;
    private boolean held;

    void sync(int id,boolean down){
        seat=id;
        held=down;
    }

    boolean ready(){return seat!=0;}

    int poll(boolean down,boolean focused,boolean falling){
        boolean pressed=down && !held;
        held=down || !focused;
        return focused && falling && pressed?seat:0;
    }
}
