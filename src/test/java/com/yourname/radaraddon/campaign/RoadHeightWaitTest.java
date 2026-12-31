package com.yourname.radaraddon.campaign;

import org.junit.Test;
import static org.junit.Assert.*;

public class RoadHeightWaitTest {
    @Test public void cappedHeightRetry() {
        assertEquals(1200, CampaignRoadJob.heightRetryTicks(1));
        assertEquals(2400, CampaignRoadJob.heightRetryTicks(2));
        assertEquals(6000, CampaignRoadJob.heightRetryTicks(3));
        assertEquals(6000, CampaignRoadJob.heightRetryTicks(20));
    }
}
