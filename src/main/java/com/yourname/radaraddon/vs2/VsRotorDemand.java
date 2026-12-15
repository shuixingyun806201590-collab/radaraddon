package com.yourname.radaraddon.vs2;

record VsRotorDemand(long expires, double capacity, boolean tail, double heading, double yaw,
                     double forward, double right, double climb, boolean automatic, double collective,
                     double aid, double leveling) {}
