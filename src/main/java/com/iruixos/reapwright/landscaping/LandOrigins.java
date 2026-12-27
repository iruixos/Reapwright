package com.iruixos.reapwright.landscaping;

import com.iruixos.reapwright.ManagedStructures;
import com.iruixos.reapwright.mining.MiningOrigin;
import com.iruixos.reapwright.mining.WorldEditOriginHook;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.entity.FallingBlock;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.event.server.*;
import org.bukkit.event.world.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import static com.iruixos.reapwright.landscaping.LandStore.*;
import static com.iruixos.reapwright.mining.MiningOrigin.*;

final class LandOrigins implements Listener {
    private record Change(Block block, Material before, Material after, MiningOrigin kind, Cancellable event) {}
    private record FlightEvent(EntityChangeBlockEvent event, Material material, State state) {}
    private record Motion(BlockPistonEvent event, List<Move> moves) {}
    private final JavaPlugin plugin;
    private final LandStore db;
    private final Supplier<LandscapeConfig> settings;
    private final NamespacedKey transit;
    private final Map<Pos, List<Change>> changes = new HashMap<>();
    private final Map<UUID, FlightEvent> launches = new HashMap<>(), landings = new HashMap<>();
    private final List<Motion> motions = new ArrayList<>();
    private final Set<Chunk> generating = new HashSet<>();
    private final Map<Pos, Integer> editing = new ConcurrentHashMap<>();
    private Runnable detachEdit;
    private final LandHistory history;
    private final Map<Pos, Integer> pendingGravity = new HashMap<>();
    private boolean editUnavailable;
    LandOrigins(JavaPlugin plugin, LandStore db, Supplier<LandscapeConfig> settings,
            LandHistory history) {
        this.history = history;
        this.plugin = plugin;
        this.db = db;
        this.settings = settings;
        transit = new NamespacedKey(plugin, "landscape_flight");
    }
    boolean tracking() {
        var c = settings.get();
        return db != null && db.healthy() && (c == null || c.enabled || c.track);
    }
    boolean historical(World w) {
        return history.trusted(w);
    }
    private static boolean supported(Material m) {
        return m != null && LandscapeConfig.SUPPORTED.contains(m);
    }
    static boolean loaded(Block b) {
        return b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4);
    }
    State state(Block b, Material material) {
        return state(b, material, true);
    }
    State state(Block b, Material material, boolean checkEligibility) {
        Pos p = Pos.of(b);
        if (!tracking())
            return new State(UNKNOWN, -1, -1);
        flushMotion(false);
        apply(p);
        // A paused or ineligible break still needs its revision so a completed dig is spent once.
        if (!checkEligibility)
            return db.state(p, material, false);
        var config = settings.get();
        boolean sample = config != null && config.sampleLegacy;
        State known = db.state(p, material, historical(b.getWorld()), sample);
        if (busy(p) || ManagedStructures.guildGenerated(b))
            return new State(UNKNOWN, known.revision(), known.epoch());
        if (known.sampled() && !history.readyForSample(b.getWorld(), p.x() >> 4, p.z() >> 4, db.coverage(p)))
            return new State(UNKNOWN, known.revision(), known.epoch());
        if (sample && known.origin() == UNKNOWN && known.revision() == 0 && supported(material)
                && loaded(b) && b.getType() == material && db.canSample(p)
                && history.readyForSample(b.getWorld(), p.x() >> 4, p.z() >> 4, db.coverage(p))
                && TerrainSample.matches(b, this::usableWitness))
            return new State(PRESUMED_NATURAL, known.revision(), known.epoch(), true);
        return known;
    }
    private boolean usableWitness(Block witness) {
        Pos p = Pos.of(witness);
        if (!loaded(witness) || busy(p) || history.pending(witness.getWorld(), p.x() >> 4, p.z() >> 4)
                || ManagedStructures.guildGenerated(witness))
            return false;
        var state = db.state(p, witness.getType(), historical(witness.getWorld()), true);
        if (state.origin().eligible() && !state.sampled())
            return true;
        if (db.samplingBlocked(p) || !state.sampled() && (state.revision() != 0 || !db.canSample(p)))
            return false;
        return history.readyForSample(witness.getWorld(), p.x() >> 4, p.z() >> 4, db.coverage(p));
    }
    boolean busy(Pos p) {
        if (editUnavailable || editing.containsKey(p) || changes.containsKey(p) || pendingGravity.containsKey(p))
            return true;
        for (var m : motions)
            for (var v : m.moves)
                if (v.from().equals(p) || v.to().equals(p))
                    return true;
        return false;
    }
    void tick() {
        if (!tracking()) {
            changes.clear();
            launches.clear();
            landings.clear();
            pendingGravity.clear();
            motions.clear();
            return;
        }
        flushMotion(true);
        if (changes.isEmpty() && launches.isEmpty() && landings.isEmpty()) return;
        // Confirm late event outcomes in order, using a single durable transaction for this tick.
        db.atomic(() -> {
            for (Pos p : List.copyOf(changes.keySet())) apply(p, true);
            for (var f : launches.values()) {
                var b = f.event.getBlock();
                if (!f.event.isCancelled() && loaded(b) && b.getType() != f.material)
                    db.spend(Pos.of(b), f.material, f.state);
            }
            launches.clear();
            for (var f : landings.values()) {
                var b = f.event.getBlock();
                if (!f.event.isCancelled() && loaded(b) && b.getType() == f.material && db.current(Pos.of(b), f.state))
                    db.mark(Pos.of(b), UNKNOWN, f.material);
                db.abandon(f.event.getEntity().getUniqueId());
            }
            landings.clear();
            pendingGravity.clear();
            return null;
        });
    }
    void observeRemoval(BlockBreakEvent event, Material before) {
        change(event.getBlock(), before, null, DISTURBED, event);
    }
    private void change(Block b, Material before, Material after, MiningOrigin kind, Cancellable event) {
        if (!tracking() || !supported(before) && (after == null || !TerrainSample.GROUND.contains(after)))
            return;
        var pos = Pos.of(b);
        apply(pos);
        changes.computeIfAbsent(pos, k -> new ArrayList<>()).add(new Change(b, before, after, kind, event));
    }
    private void apply(Pos pos) {
        apply(pos, false);
    }
    private void apply(Pos pos, boolean finishTick) {
        var waiting = changes.remove(pos);
        if (waiting == null)
            return;
        for (var c : waiting) {
            if (c.event != null && c.event.isCancelled() || !loaded(c.block))
                continue;
            var actual = c.block.getType();
            if (c.after == null ? actual != c.before : actual == c.after)
                db.mark(pos, c.kind, actual);
            else if (!finishTick)
                changes.computeIfAbsent(pos, k -> new ArrayList<>()).add(c);
        }
    }
    void resume(World w) {
        if (db != null && db.healthy() && !db.resumed(w.getUID(), w.getGameTime()))
            plugin.getLogger().warning("Landscaping detected unobserved world time in " + w.getName()
                    + ". Prior natural coverage needs reconciliation.");
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void worldLoaded(WorldLoadEvent e) {
        resume(e.getWorld());
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void worldUnloaded(WorldUnloadEvent e) {
        if (db != null && db.healthy())
            db.checkpoint(e.getWorld().getUID(), e.getWorld().getGameTime());
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void load(ChunkLoadEvent e) {
        if (tracking() && e.isNewChunk())
            generating.add(e.getChunk());
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void populated(ChunkPopulateEvent e) {
        var c = e.getChunk();
        if (generating.remove(c) && tracking())
            db.covered(c.getWorld().getUID(), c.getX(), c.getZ(), "NATURAL");
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void unload(ChunkUnloadEvent e) {
        generating.remove(e.getChunk());
        if (!tracking())
            return;
        flushMotion(true);
        var c = e.getChunk();
        for (Pos p : List.copyOf(changes.keySet()))
            if (p.world().equals(c.getWorld().getUID()) && p.x() >> 4 == c.getX() && p.z() >> 4 == c.getZ())
                apply(p);
        db.unload(c.getWorld().getUID(), c.getX(), c.getZ());
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void place(BlockPlaceEvent e) {
        if (!e.canBuild())
            return;
        if (e instanceof BlockMultiPlaceEvent multi)
            for (var b : multi.getReplacedBlockStates())
                change(b.getBlock(), b.getType(), b.getBlock().getType(), PLACED, e);
        else
            change(e.getBlockPlaced(), e.getBlockReplacedState().getType(), e.getBlockPlaced().getType(), PLACED,
                    e);
    }
    private void formed(Block b, Material after, Cancellable e) {
        change(b, b.getType(), after, FORMED, e);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void form(BlockFormEvent e) {
        formed(e.getBlock(), e.getNewState().getType(), e);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void spread(BlockSpreadEvent e) {
        formed(e.getBlock(), e.getNewState().getType(), e);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void fade(BlockFadeEvent e) {
        formed(e.getBlock(), e.getNewState().getType(), e);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void grow(BlockGrowEvent e) {
        formed(e.getBlock(), e.getNewState().getType(), e);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void tree(StructureGrowEvent e) {
        for (var b : e.getBlocks()) formed(b.getBlock(), b.getType(), e);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void fertilize(BlockFertilizeEvent e) {
        for (var b : e.getBlocks()) formed(b.getBlock(), b.getType(), e);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void use(PlayerInteractEvent e) {
        var b = e.getClickedBlock();
        if (b == null || e.useInteractedBlock() == Event.Result.DENY || e.getAction() != Action.RIGHT_CLICK_BLOCK
                || e.getItem() == null)
            return;
        var tool = e.getItem().getType();
        if (tool.name().endsWith("_HOE") || tool.name().endsWith("_SHOVEL") || tool == Material.POTION)
            change(b, b.getType(), null, FORMED, e);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void destroy(com.destroystokyo.paper.event.block.BlockDestroyEvent e) {
        change(e.getBlock(), e.getBlock().getType(), e.getNewState().getMaterial(), DISTURBED, e);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void washed(io.papermc.paper.event.block.BlockBreakBlockEvent e) {
        change(e.getBlock(), e.getBlock().getType(), null, DISTURBED, null);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void explode(EntityExplodeEvent e) {
        exploded(e.getExplosionResult(), e.blockList(), e);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void explode(BlockExplodeEvent e) {
        exploded(e.getExplosionResult(), e.blockList(), e);
    }
    private void exploded(ExplosionResult result, List<Block> blocks, Cancellable event) {
        if (!tracking() || (result != ExplosionResult.DESTROY && result != ExplosionResult.DESTROY_WITH_DECAY)) return;
        for (Block block : blocks) change(block, block.getType(), null, DISTURBED, event);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void changing(EntityChangeBlockEvent e) {
        if (!tracking())
            return;
        var b = e.getBlock();
        if (!(e.getEntity() instanceof FallingBlock falling)) {
            formed(b, e.getTo(), e);
            return;
        }
        Material mat = falling.getBlockData().getMaterial();
        if (!LandscapeConfig.gravity(mat)) {
            formed(b, e.getTo(), e);
            return;
        }
        var id = falling.getUniqueId();
        if ((e.getTo().isAir() || e.getTo() == Material.WATER) && b.getType() == mat && !falling.isInWorld()) {
            if (launches.putIfAbsent(id, new FlightEvent(e, mat, state(b, mat))) == null)
                pendingGravity.merge(Pos.of(b), 1, Integer::sum);
        } else if (e.getTo() == mat) {
            if (landings.putIfAbsent(id, new FlightEvent(e, mat, state(b, mat))) == null)
                pendingGravity.merge(Pos.of(b), 1, Integer::sum);
        } else
            formed(b, e.getTo(), e);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void added(com.destroystokyo.paper.event.entity.EntityAddToWorldEvent e) {
        if (!tracking() || !(e.getEntity() instanceof FallingBlock f))
            return;
        var flight = launches.remove(f.getUniqueId());
        if (flight == null)
            return;
        var b = flight.event.getBlock();
        clearPendingGravity(b);
        if (flight.event.isCancelled())
            return;
        if (!loaded(b) || b.getType() == flight.material)
            return;
        var token = db.launch(f.getUniqueId(), Pos.of(b), flight.material, flight.state);
        if (token != null)
            f.getPersistentDataContainer().set(transit, PersistentDataType.STRING, token);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void removed(EntityRemoveEvent e) {
        if (!tracking() || !(e.getEntity() instanceof FallingBlock f))
            return;
        if (e.getCause() == EntityRemoveEvent.Cause.UNLOAD)
            return;
        var landing = landings.remove(f.getUniqueId());
        if (landing != null)
            clearPendingGravity(landing.event.getBlock());
        if (landing != null && !landing.event.isCancelled()) {
            var b = landing.event.getBlock();
            if (loaded(b) && b.getType() == landing.material) {
                String proof = e.getCause() == EntityRemoveEvent.Cause.DESPAWN
                        ? f.getPersistentDataContainer().get(transit, PersistentDataType.STRING)
                        : null;
                db.land(f.getUniqueId(), proof, Pos.of(b), landing.material, landing.state);
                return;
            }
        }
        db.abandon(f.getUniqueId());
    }
    private void clearPendingGravity(Block block) {
        pendingGravity.computeIfPresent(Pos.of(block), (p, n) -> n == 1 ? null : n - 1);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void extend(BlockPistonExtendEvent e) {
        piston(e, e.getBlocks());
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void retract(BlockPistonRetractEvent e) {
        piston(e, e.getBlocks());
    }
    private void piston(BlockPistonEvent e, List<Block> blocks) {
        if (!tracking())
            return;
        var moves = new ArrayList<Move>();
        for (var b : blocks)
            if (TerrainSample.GROUND.contains(b.getType())) {
                var dest = b.getRelative(e.getDirection());
                moves.add(new Move(
                        Pos.of(b), Pos.of(dest), b.getType(), state(b, b.getType()), state(dest, dest.getType())));
            }
        if (!moves.isEmpty())
            motions.add(new Motion(e, List.copyOf(moves)));
    }
    private void flushMotion(boolean finalCheck) {
        if (motions.isEmpty())
            return;
        for (var m : List.copyOf(motions)) {
            if (m.event.isCancelled()) {
                motions.remove(m);
                continue;
            }
            var w = m.event.getBlock().getWorld();
            boolean moved = m.moves.stream().allMatch(v -> {
                var p = v.to();
                if (!w.isChunkLoaded(p.x() >> 4, p.z() >> 4))
                    return false;
                var type = w.getBlockAt(p.x(), p.y(), p.z()).getType();
                return type == Material.MOVING_PISTON || type == v.material();
            });
            // Before Paper applies the piston, adjacent blocks may already share its material.
            boolean changed = m.moves.stream().anyMatch(v -> {
                var p = v.from();
                return w.isChunkLoaded(p.x() >> 4, p.z() >> 4)
                        && w.getBlockAt(p.x(), p.y(), p.z()).getType() != v.material();
            });
            if (!changed && !finalCheck)
                continue;
            motions.remove(m);
            if (moved && changed)
                db.moved(m.moves);
            else if (changed)
                for (var v : m.moves) {
                    if (db.current(v.from(), v.state()))
                        db.mark(v.from(), UNKNOWN, v.material());
                    if (db.current(v.to(), v.destination()))
                        db.mark(v.to(), UNKNOWN, v.material());
                }
        }
    }
    void editHook() {
        if (detachEdit != null || !Bukkit.getPluginManager().isPluginEnabled("WorldEdit"))
            return;
        try {
            Set<String> placed = TerrainSample.GROUND.stream().map(m -> m.getKey().toString()).collect(Collectors.toSet());
            Set<String> removed = LandscapeConfig.SUPPORTED.stream().map(m -> m.getKey().toString()).collect(Collectors.toSet());
            detachEdit = WorldEditOriginHook.observe(placed, removed, new WorldEditOriginHook.Observer() {
                public void begin(World w, int x, int y, int z) {
                    editing.merge(new Pos(w.getUID(), x, y, z), 1, Integer::sum);
                }
                public void end(World w, int x, int y, int z, boolean changed) {
                    Pos p = new Pos(w.getUID(), x, y, z);
                    try {
                        if (changed && tracking())
                            db.mark(p, FORMED, Material.AIR);
                    } finally {
                        editing.computeIfPresent(p, (ignored, n) -> n == 1 ? null : n - 1);
                    }
                }
            });
            editUnavailable = false;
        } catch (RuntimeException | LinkageError ex) {
            editUnavailable = true;
            if (tracking())
                db.invalidate();
            plugin.getLogger().warning("Landscaping cannot observe WorldEdit: " + ex);
        }
    }
    @EventHandler
    public void enabled(PluginEnableEvent e) {
        if (e.getPlugin().getName().equals("WorldEdit"))
            editHook();
    }
    void stop() {
        tick();
        if (db != null && db.healthy())
            for (var w : Bukkit.getWorlds()) db.checkpoint(w.getUID(), w.getGameTime());
        if (detachEdit != null) {
            detachEdit.run();
            detachEdit = null;
        }
    }
    @EventHandler
    public void disabled(PluginDisableEvent e) {
        if (e.getPlugin().getName().equals("WorldEdit") && detachEdit != null) {
            detachEdit.run();
            detachEdit = null;
        }
    }
    private static final Set<String> HISTORY_CHANGES = Set.of("rollback", "rb", "restore", "rs", "undo", "purge", "apply");

    static boolean disruptive(String command) {
        var args = command.toLowerCase(Locale.ROOT).strip().replaceFirst("^/+", "").split("\\s+");
        // A chain of execute ... run commands needs one tokenization and no recursion.
        int i = 0;
        while (i < args.length) {
            String key = args[i++];
            key = key.substring(key.lastIndexOf(':') + 1);
            switch (key) {
                case "co", "core", "coreprotect" -> {
                    return i < args.length && HISTORY_CHANGES.contains(args[i]);
                }
                case "fill", "clone", "setblock", "place", "function" -> { return true; }
                case "execute" -> {
                    while (i < args.length && !args[i].equals("run")) i++;
                    i++;
                }
                default -> { return false; }
            }
        }
        return false;
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void external(PlayerCommandPreprocessEvent e) {
        if (!tracking() || !disruptive(e.getMessage()))
            return;
        var p = e.getPlayer();
        String key = e.getMessage().split(" ", 2)[0].replaceFirst("^/", "").replaceFirst("^.*:", "");
        if (p.isOp() || p.hasPermission("minecraft.command." + key) || p.hasPermission("coreprotect.rollback")
                || p.hasPermission("coreprotect.restore") || p.hasPermission("coreprotect.purge"))
            invalidate();
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void external(ServerCommandEvent e) {
        if (tracking() && disruptive(e.getCommand()))
            invalidate();
    }
    void invalidate() {
        db.invalidate();
        plugin.getLogger().warning(
                "Landscaping coverage invalidated for an external edit. Existing terrain needs reconciliation.");
    }
}
