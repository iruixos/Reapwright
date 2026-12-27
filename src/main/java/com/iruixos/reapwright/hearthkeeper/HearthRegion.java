package com.iruixos.reapwright.hearthkeeper;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.regions.QueryCache;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** Load only when WorldGuard is present. Shared kitchens can be opened with the use flag. */
final class HearthRegion {
    private HearthRegion() {}

    static boolean mayUse(Player player, Block pot) {
        var local = WorldGuardPlugin.inst().wrapPlayer(player);
        var platform = WorldGuard.getInstance().getPlatform();
        if (platform.getSessionManager().hasBypass(local, BukkitAdapter.adapt(pot.getWorld()))) return true;
        return new RegionQuery(new QueryCache()).testBuild(BukkitAdapter.adapt(pot.getLocation()), local, Flags.USE);
    }
}
