package com.iruixos.reapwright.treefeller;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.protection.regions.QueryCache;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import com.sk89q.worldguard.protection.flags.Flags;
import net.coreprotect.CoreProtect;
import net.coreprotect.CoreProtectAPI;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import com.iruixos.reapwright.ReapwrightPlugin;
import com.iruixos.reapwright.BuildAccess;
import java.util.Collection;

/** Optional WorldGuard 7 / CoreProtect API v10+ integration. Fail closed if either API cannot be queried. */
public final class TreeProtectionAudit {
    static final class AuditFailure extends RuntimeException {
        AuditFailure(String message, Throwable cause) { super(message, cause); }
    }
    private final com.iruixos.reapwright.ManagedStructures structures;
    private long cropAuditRetryAt;

    private final ReapwrightPlugin plugin;
    private boolean installed(String pluginName) {
        return plugin.getServer().getPluginManager().getPlugin(pluginName) != null;
    }
    private boolean disabled(String name) {
        Plugin provider = plugin.getServer().getPluginManager().getPlugin(name);
        return provider != null && !provider.isEnabled();
    }
    private boolean optedIn(String key) {
        return plugin.getTreeFellerConfig().getBoolean("tree-feller.integrations." + key, false);
    }
    String unreadyReason() {
        if (disabled("WorldGuard") || disabled("CoreProtect"))
            return "An installed protection or logging plugin is disabled. Automatic felling is blocked.";
        if (installed("WorldGuard") && !optedIn("worldguard"))
            return "WorldGuard integration is disabled in config-treefeller.yml; automatic felling is blocked.";
        if (installed("CoreProtect") && !optedIn("coreprotect"))
            return "CoreProtect integration is disabled in config-treefeller.yml; automatic felling is blocked.";
        if (installed("CoreProtect") && !readyCoreProtect())
            return "CoreProtect audit API unavailable; automatic felling is blocked.";
        return null;
    }
    private boolean readyCoreProtect() {
        try { return api() != null; }
        catch (RuntimeException | LinkageError failure) {
            plugin.getLogger().warning("CoreProtect API unavailable: " + failure);
            return false;
        }
    }
    public TreeProtectionAudit(ReapwrightPlugin plugin) {
        this.plugin = plugin;
        this.structures = new com.iruixos.reapwright.ManagedStructures(plugin);
    }

    public boolean canHarvestCrop(Player player, Block block) {
        return cropDenial(player, block) == null;
    }

    public String cropDenial(Player player, Block block) {
        if (!loaded(block)) return "The crop is no longer loaded.";
        if (!BuildAccess.allowed(plugin.getServer(), player, block.getLocation()))
            return "This crop is protected by the server.";
        String owner = structures.cropOwnerOf(block);
        if (owner != null) return owner + " has not cleared this crop for harvesting.";
        if (System.currentTimeMillis() < cropAuditRetryAt || (installed("CoreProtect") && !readyCoreProtect()))
            return "Crop harvesting is waiting for CoreProtect. Try again shortly.";
        Access access = new Access(player);
        if (!access.regionAllowed(block, false, false)) return "WorldGuard has not allowed harvesting here.";
        return null;
    }

    public void recordCrop(Player player, BlockState before, Block block) {
        if (!installed("CoreProtect")) return;
        try {
            record(player, before, false);
            record(player, block.getState(), true);
        } catch (AuditFailure error) {
            cropAuditRetryAt = System.currentTimeMillis() + 15_000L;
            plugin.getLogger().severe(error.getMessage() + "; further harvesting paused for 15 seconds.");
        }
    }

    static boolean loaded(Block block) {
        return block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4);
    }

    boolean canModify(Player player, Block block) {
        return new Access(player).tree(block, false);
    }
    boolean canPlace(Player player, Block block) {
        return new Access(player).tree(block, true);
    }

    // The default WorldGuard query shares cached regions across ticks. Restrict
    // its lifetime to this pass. A later event or queued job needs fresh data.
    private final class Access {
        private final Player player;
        private LocalPlayer local;
        private RegionQuery query;

        Access(Player player) { this.player = player; }

        boolean tree(Block block, boolean placing) {
            return loaded(block) && BuildAccess.allowed(plugin.getServer(), player, block.getLocation())
                    && structures.ownerOf(block) == null && regionAllowed(block, placing, true);
        }

        boolean regionAllowed(Block block, boolean placing, boolean tree) {
            try {
                if (query == null) {
                    Plugin guard = plugin.getServer().getPluginManager().getPlugin("WorldGuard");
                    if (guard == null) return true;
                    if (!guard.isEnabled()) return false;
                    if (tree && !optedIn("worldguard")) return false;
                    local = WorldGuardPlugin.inst().wrapPlayer(player);
                    query = new RegionQuery(new QueryCache());
                }
                if (WorldGuard.getInstance().getPlatform().getSessionManager()
                        .hasBypass(local, BukkitAdapter.adapt(block.getWorld()))) return true;
                return query.testBuild(BukkitAdapter.adapt(block.getLocation()), local,
                        placing ? Flags.BLOCK_PLACE : Flags.BLOCK_BREAK);
            } catch (RuntimeException | LinkageError failure) {
                plugin.getLogger().warning("WorldGuard permission query failed at " + block.getLocation() + ": " + failure);
                return false;
            }
        }
    }

    String denyingIntegration(Player player, Block block, boolean placing) {
        if (!loaded(block)) return "Unloaded chunk";
        if (!BuildAccess.allowed(plugin.getServer(), player, block.getLocation())) return "Server build limits";
        String managed = structures.ownerOf(block);
        if (managed != null) return managed;
        return new Access(player).regionAllowed(block, placing, true) ? null : "WorldGuard";
    }

    boolean canHarvest(Player player, Collection<Block> blocks, Collection<Block> placements) {
        Access access = new Access(player);
        for (Block block : blocks) if (!access.tree(block, false)) return false;
        for (Block block : placements) if (!access.tree(block, true)) return false;
        return true;
    }

    private CoreProtectAPI api() {
        Plugin installed = plugin.getServer().getPluginManager().getPlugin("CoreProtect");
        if (installed == null || !installed.isEnabled()) return null;
        if (!(installed instanceof CoreProtect cp)) return null;
        CoreProtectAPI api = cp.getAPI();
        return api != null && api.isEnabled() && api.APIVersion() >= 10 ? api : null;
    }

    boolean ready() { return unreadyReason() == null; }

    /** Must be called after a verified successful removal, with the original snapshot. */
    void removed(Player player, BlockState original) {
        if (!installed("CoreProtect") || !optedIn("coreprotect")) return;
        record(player, original, false);
    }

    void placed(Player player, Block block) {
        if (installed("CoreProtect") && optedIn("coreprotect")) record(player, block.getState(), true);
    }

    private void record(Player player, BlockState state, boolean placement) {
        String action = placement ? "placement" : "removal";
        String message = "CoreProtect did not record " + action + " by " + player.getName()
                + " at " + state.getLocation();
        try {
            CoreProtectAPI service = api();
            if (service != null && (placement ? service.logPlacement(player.getName(), state)
                    : service.logRemoval(player.getName(), state))) return;
        } catch (RuntimeException | LinkageError failure) {
            throw new AuditFailure(message, failure);
        }
        throw new AuditFailure(message, null);
    }

    /** Record a block-data mutation as removal of old state followed by placement of new state. */
    void changed(Player player, BlockState original, Block block) {
        removed(player, original);
        placed(player, block);
    }
}
