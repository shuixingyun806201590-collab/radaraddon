package com.yourname.radaraddon.client.rcws;

/** Things the RCWS screen may draw. Visibility per station and display mode: {@link RcwsScreenRules#visible}. */
public enum RcwsElement {
    /** Right rail, block 1: gun ammo. */
    AMMO_BLOCK,
    /** Right rail, block 2: anti-tank missiles. */
    MISSILE_BLOCK,
    /** Right rail, block 3: F/L/G/N mode cells. */
    MODE_BLOCK,
    /** Right rail, block 4: IFF code cells. */
    IFF_BLOCK,
    /** Right rail, block 5: field-of-view steps and slew sensitivity. */
    FOV_BLOCK,
    /** Track box + "TRK" line on the locked ship. */
    TRACK_BOX,
    /** Lead ring, or "无解"/"超射程" beside the track box. */
    LEAD,
    /** Side labels on the azimuth tape (the boxed current bearing always shows). */
    AZIMUTH_LABELS,
    /** Numbers on the elevation scale (the scale and pointer always show). */
    PITCH_LABELS,
    /** 1/2/3 range marks under the reticle. */
    RANGE_MARKS,
    /** "相对船头 / 俯仰" lines next to the hull icon. */
    HULL_TEXT
}
