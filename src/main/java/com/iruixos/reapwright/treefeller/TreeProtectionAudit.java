package com.iruixos.reapwright.treefeller;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import com.sk89q.worldguard.protection.flags.Flags;
import net.coreprotect.CoreProtect;
import net.coreprotect.CoreProtectAPI;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import com.iruixos.reapwright.ReapwrightPlugin;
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
        return plugin.getServer().getPluginManager().isPluginEnabled(pluginName);
    }
    private boolean optedIn(String key) {
        return plugin.getTreeFellerConfig().getBoolean("tree-feller.integrations." + key, false);
    }
    String unreadyReason() {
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
        String owner = structures.cropOwnerOf(block);
        if (owner != null) return owner + " has not cleared this crop for harvesting.";
        if (System.currentTimeMillis() < cropAuditRetryAt || (installed("CoreProtect") && !readyCoreProtect()))
            return "Crop harvesting is waiting for CoreProtect. Try again shortly.";
        if (!regionAllowed(player, block, false, false)) return "WorldGuard has not allowed harvesting here.";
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
        return loaded(block) && structures.ownerOf(block) == null && regionAllowed(player, block, false, true);
    }
    boolean canPlace(Player player, Block block) {
        return loaded(block) && structures.ownerOf(block) == null && regionAllowed(player, block, true, true);
    }
    private boolean regionAllowed(Player player, Block block, boolean placing, boolean tree) {
        if (!installed("WorldGuard")) return true;
        if (tree && !optedIn("worldguard")) return false;
        try {
            LocalPlayer local = WorldGuardPlugin.inst().wrapPlayer(player);
            if (WorldGuard.getInstance().getPlatform().getSessionManager()
                    .hasBypass(local, BukkitAdapter.adapt(block.getWorld()))) return true;
            RegionQuery query = WorldGuard.getInstance().getPlatform().getRegionContainer().createQuery();
            return placing ? query.testBuild(BukkitAdapter.adapt(block.getLocation()), local, Flags.BLOCK_PLACE)
                    : query.testBuild(BukkitAdapter.adapt(block.getLocation()), local, Flags.BLOCK_BREAK);
        } catch (RuntimeException | LinkageError failure) {
            plugin.getLogger().warning("WorldGuard permission query failed at " + block.getLocation() + ": " + failure);
            return false;
        }
    }

    String denyingIntegration(Player player, Block block, boolean placing) {
        if (!loaded(block)) return "Unloaded chunk";
        String managed = structures.ownerOf(block);
        if (managed != null) return managed;
        return regionAllowed(player, block, placing, true) ? null : "WorldGuard";
    }

    boolean canHarvest(Player player, Collection<Block> blocks, Collection<Block> placements) {
        for (Block block : blocks) if (!canModify(player, block)) return false;
        for (Block block : placements) if (!canPlace(player, block)) return false;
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
