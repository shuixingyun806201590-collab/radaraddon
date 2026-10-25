package com.yourname.radaraddon.client.observer;

final class ReplayMeshesBudget extends RuntimeException {
    ReplayMeshesBudget() { super("Replay model exceeds the native vertex memory budget"); }
}
