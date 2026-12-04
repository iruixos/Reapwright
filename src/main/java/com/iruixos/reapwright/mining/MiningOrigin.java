package com.iruixos.reapwright.mining;

/** The origin of the block before the successful break. */
enum MiningOrigin {
    NATURAL(true), PRESUMED_NATURAL(true), PLACED(false), FORMED(false), DISTURBED(false), UNKNOWN(false), GUILD_GENERATED(false);

    final boolean earnsBonus;

    MiningOrigin(boolean earnsBonus) {
        this.earnsBonus = earnsBonus;
    }
}
