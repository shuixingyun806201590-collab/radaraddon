package com.yourname.radaraddon.vs2;

record VsRotorDemand(long expires, double capacity, double thrustScale, double tail, double heading, double yaw,
                     double pitch, double roll, double forward, double right, double climb, boolean automatic, double collective,
                     double aid, double leveling, double sightY, double speedLimit) {}
