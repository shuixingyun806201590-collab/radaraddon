package com.yourname.radaraddon.diag.hitch;

import java.util.HashMap;
import java.util.Map;

/** Call-tree node (root to leaf) of the hitch samples. Top-level type. */
final class HitchTrieNode {
    final String name;
    /** A frame of this mod: never hidden when a chain is folded. */
    boolean own;
    int count;
    final Map<String, HitchTrieNode> kids = new HashMap<>();

    HitchTrieNode(String name) { this.name = name; }
}
