package com.yourname.radaraddon.factory.client;

@FunctionalInterface
interface DepotAction {
    void send(String op,String key,int count);
}
