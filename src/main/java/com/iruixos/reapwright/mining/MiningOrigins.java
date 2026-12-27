package com.iruixos.reapwright.mining;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ExplosionResult;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

final class MiningOrigins implements Listener {
    enum Mode { AUDIT, ENFORCE }
    enum Route { MANUAL, VEINMINER }
    private record Move(Block from, Material material, MiningOrigin origin) {}
    private record Removal(BlockBreakEvent event, Material previous) {}

    private final JavaPlugin plugin;
    private final ChunkOrigins local;
    private final MiningHistoryCache history;
    private final BulkMiningEdits edits;
    private Runnable detachWorldEdit;
    private final Map<Block, Removal> removals = new HashMap<>();
    private final long[][] counts = new long[Route.values().length][MiningOrigin.values().length];
    private long withheld;
    private boolean scheduled;
    private boolean warmHistory;
    private boolean trustDayOne;
    private Mode mode = Mode.AUDIT;

    MiningOrigins(JavaPlugin plugin) {
        this.plugin = plugin;
        local = new ChunkOrigins(plugin);
        history = new MiningHistoryCache(plugin);
        edits = new BulkMiningEdits(plugin, local);
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (Bukkit.getPluginManager().isPluginEnabled("WorldEdit")) attachWorldEdit();
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            history.tick();
            edits.flush(null, 4);
        }, 2, 2);
    }

    void configure(ConfigurationSection options, boolean bonusesActive) {
        String selected = options == null ? "audit" : options.getString("mode", "audit");
        try {
            mode = Mode.valueOf(selected.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            // A typo on an enforcing installation must not turn payouts back on.
            mode = Mode.ENFORCE;
            plugin.getLogger().warning("Mining origin mode '" + selected + "' is invalid. Using enforce.");
        }
        trustDayOne = options == null || options.getBoolean("trust-day-one-history", true);
        int limit = options == null ? 4096 : Math.clamp(options.getInt("max-history-rows", 4096), 128, 16384);
        history.configure(options == null || options.getBoolean("coreprotect-history", true), trustDayOne, limit);
        warmHistory = bonusesActive;
        plugin.getLogger().info("Mining origin tracking: " + mode.name().toLowerCase(Locale.ROOT) + ", history "
                + history.provider() + ", trust day-one coverage " + trustDayOne + ".");
        if (canWarmHistory()) for (Player player : Bukkit.getOnlinePlayers()) warmNearby(player.getLocation());
    }

    MiningOrigin origin(Block block) {
        if (com.iruixos.reapwright.ManagedStructures.guildGenerated(block)) return MiningOrigin.GUILD_GENERATED;
        if (edits.busy(block)) return MiningOrigin.UNKNOWN;
        edits.beforeLocalAccess(block.getChunk());
        MiningOrigin known = local.read(block);
        if (known != null) return known == MiningOrigin.PRESUMED_NATURAL && !trustDayOne ? MiningOrigin.UNKNOWN : known;
        if (local.observedGeneration(block.getChunk())) return MiningOrigin.NATURAL;
        return history.resolve(block);
    }

    boolean allow(MiningOrigin origin, Route route) {
        counts[route.ordinal()][origin.ordinal()]++;
        if (origin == MiningOrigin.GUILD_GENERATED || mode == Mode.ENFORCE && !origin.earnsBonus) {
            withheld++;
            return false;
        }
        return true;
    }

    void status(CommandSender sender) {
        sender.sendMessage("Mining origin mode " + mode.name().toLowerCase(Locale.ROOT) + ". History: " + history.status() + ".");
        for (Route route : Route.values()) {
            long[] values = counts[route.ordinal()];
            var totals = new ArrayList<String>();
            for (MiningOrigin origin : MiningOrigin.values()) totals.add(label(origin) + "=" + values[origin.ordinal()]);
            sender.sendMessage(route.name().toLowerCase(Locale.ROOT) + " candidates: " + String.join(", ", totals));
        }
        sender.sendMessage("Bonus rolls withheld since startup: " + withheld + ".");
    }

    void inspect(Player player) {
        Block target = player.getTargetBlockExact(12);
        if (target == null || !MiningBonusLoot.tracked(target.getType())) {
            player.sendMessage("Look at a supported Mining block within 12 blocks.");
            return;
        }
        MiningOrigin origin = origin(target);
        player.sendMessage(target.getType() + " at " + target.getX() + ", " + target.getY() + ", " + target.getZ()
                + " in " + target.getWorld().getName() + ": " + label(origin)
                + ". Enforce would " + (origin.earnsBonus ? "allow" : "withhold") + " the origin-based bonus roll.");
        if (origin == MiningOrigin.UNKNOWN) player.sendMessage("History may be pending, incomplete or ambiguous. Check again after the background lookup.");
    }

    private static String label(MiningOrigin value) {
        return value.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoad(ChunkLoadEvent event) {
        if (event.isNewChunk()) local.generated(event.getChunk());
        edits.load(event.getChunk());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();
        edits.beforeLocalAccess(chunk);
        finishRemovals(b -> b.getWorld() == chunk.getWorld() && b.getX() >> 4 == chunk.getX() && b.getZ() >> 4 == chunk.getZ());
        history.forget(chunk.getWorld().getUID(), chunk.getX(), chunk.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (!event.canBuild()) return;
        if (event instanceof BlockMultiPlaceEvent multi) {
            for (var old : multi.getReplacedBlockStates()) placed(old.getBlock(), old.getType());
        } else {
            placed(event.getBlockPlaced(), event.getBlockReplacedState().getType());
        }
    }

    private void mark(Block block, MiningOrigin value, Material movedType) {
        edits.beforeLocalAccess(block.getChunk());
        local.write(block, value, movedType);
    }

    private void placed(Block block, Material replaced) {
        if (MiningBonusLoot.tracked(block.getType())) mark(block, MiningOrigin.PLACED, null);
        else if (MiningBonusLoot.tracked(replaced)) mark(block, MiningOrigin.DISTURBED, null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        if (MiningBonusLoot.tracked(event.getNewState().getType())) mark(event.getBlock(), MiningOrigin.FORMED, null);
        else if (MiningBonusLoot.tracked(event.getBlock().getType())) mark(event.getBlock(), MiningOrigin.DISTURBED, null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) {
        if (MiningBonusLoot.tracked(event.getTo()) || MiningBonusLoot.tracked(event.getBlock().getType()))
            mark(event.getBlock(), MiningOrigin.DISTURBED, null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExtend(BlockPistonExtendEvent event) { move(event.getBlocks(), event.getDirection()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRetract(BlockPistonRetractEvent event) { move(event.getBlocks(), event.getDirection()); }

    private void move(List<Block> blocks, BlockFace direction) {
        var moving = new ArrayList<Move>();
        for (Block block : blocks) {
            if (MiningBonusLoot.tracked(block.getType())) moving.add(new Move(block, block.getType(), origin(block)));
        }
        for (Move move : moving) mark(move.from(), MiningOrigin.DISTURBED, null);
        for (Move move : moving) mark(move.from().getRelative(direction), move.origin(), move.material());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplosion(EntityExplodeEvent event) { disturbed(event.getExplosionResult(), event.blockList()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplosion(BlockExplodeEvent event) { disturbed(event.getExplosionResult(), event.blockList()); }

    private void disturbed(ExplosionResult result, List<Block> blocks) {
        if (result != ExplosionResult.DESTROY && result != ExplosionResult.DESTROY_WITH_DECAY) return;
        for (Block b : blocks) if (MiningBonusLoot.tracked(b.getType())) mark(b, MiningOrigin.DISTURBED, null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        var b = event.getBlock();
        if (!MiningBonusLoot.tracked(b.getType())) return;
        removals.put(b, new Removal(event, b.getType()));
        if (!scheduled) {
            scheduled = true;
            Bukkit.getScheduler().runTask(plugin, () -> { scheduled = false; finishRemovals(ignored -> true); });
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDrops(BlockDropItemEvent event) {
        Block b = event.getBlock();
        if (MiningBonusLoot.tracked(event.getBlockState().getType()) && !MiningBonusLoot.tracked(b.getType())) {
            mark(b, MiningOrigin.DISTURBED, null);
            removals.remove(b);
        }
    }

    private void finishRemovals(Predicate<Block> selected) {
        if (removals.isEmpty()) return;
        var iter = removals.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            Block b = entry.getKey();
            if (!selected.test(b)) continue;
            Removal r = entry.getValue();
            iter.remove();
            if (r.event().isCancelled() || !b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4)) continue;
            Material current = b.getType();
            if (current != r.previous() && !MiningBonusLoot.tracked(current)) mark(b, MiningOrigin.DISTURBED, null);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void saveWorld(org.bukkit.event.world.WorldSaveEvent event) {
        edits.flush(event.getWorld(), Integer.MAX_VALUE);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unloadWorld(org.bukkit.event.world.WorldUnloadEvent event) {
        edits.flush(event.getWorld(), Integer.MAX_VALUE);
    }

    private void attachWorldEdit() {
        if (detachWorldEdit != null) return;
        try {
            detachWorldEdit = WorldEditOriginHook.start(edits);
            plugin.getLogger().info("Mining origin tracking: observing WorldEdit edits.");
        } catch (RuntimeException | LinkageError error) {
            plugin.getLogger().warning("Mining could not observe WorldEdit edits: " + error);
        }
    }

    void stop() {
        if (detachWorldEdit != null) { detachWorldEdit.run(); detachWorldEdit = null; }
        edits.flush(null, Integer.MAX_VALUE);
        finishRemovals(ignored -> true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        if (canWarmHistory()) warmNearby(event.getPlayer().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!canWarmHistory()) return;
        Location from = event.getFrom(), to = event.getTo();
        if (to != null && (from.getWorld() != to.getWorld() || from.getBlockX() >> 4 != to.getBlockX() >> 4
                || from.getBlockZ() >> 4 != to.getBlockZ() >> 4)) warmNearby(to);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(BlockDamageEvent event) {
        Block b = event.getBlock();
        if (canWarmHistory() && MiningBonusLoot.tracked(b.getType()) && !local.observedGeneration(b.getChunk())) {
            history.resolve(b);
        }
    }

    private boolean canWarmHistory() {
        return warmHistory && history.available();
    }

    private void warmNearby(Location location) {
        World world = location.getWorld();
        int x = location.getBlockX() >> 4, z = location.getBlockZ() >> 4;
        for (int cx = x - 1; cx <= x + 1; cx++) for (int cz = z - 1; cz <= z + 1; cz++) {
            if (world.isChunkLoaded(cx, cz) && !local.observedGeneration(world.getChunkAt(cx, cz))) {
                history.warm(world, cx << 4, cz << 4);
            }
        }
    }

    @EventHandler public void providerUp(PluginEnableEvent event) {
        if ("CoreProtect".equals(event.getPlugin().getName())) history.resetProvider();
        if ("WorldEdit".equals(event.getPlugin().getName())) attachWorldEdit();
    }
    @EventHandler public void providerDown(PluginDisableEvent event) {
        if ("CoreProtect".equals(event.getPlugin().getName())) history.detach();
        if ("WorldEdit".equals(event.getPlugin().getName()) && detachWorldEdit != null) {
            detachWorldEdit.run();
            detachWorldEdit = null;
        }
    }
}
