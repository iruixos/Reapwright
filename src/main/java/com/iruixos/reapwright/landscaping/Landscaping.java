package com.iruixos.reapwright.landscaping;

import com.iruixos.reapwright.mining.MiningOrigin;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.*;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import static com.iruixos.reapwright.landscaping.LandStore.*;
import static com.iruixos.reapwright.landscaping.LandscapeConfig.*;

public final class Landscaping implements Listener {
    private static final String USE = "reapwright.landscaping";
    record Tool(Material material, int fortune, boolean silk) {
        static Tool capture(ItemStack i) {
            return new Tool(i.getType(), i.getEnchantmentLevel(Enchantment.FORTUNE),
                    i.containsEnchantment(Enchantment.SILK_TOUCH));
        }
        boolean allowed(LandscapeConfig c) {
            return material == Material.DIAMOND_SHOVEL && c.diamond
                    || material == Material.NETHERITE_SHOVEL && c.netherite;
        }
    }
    private record Key(UUID player, Pos pos) {}
    private record Award(String id, FieldRecords.Excavation dig, List<Find> finds, LandscapeConfig config) {}
    private record Batch(CompletableFuture<Void> commit, List<Award> awards, List<Runnable> notices) {}
    private record Root(Tool tool, BlockBreakEvent event, int tick) {}
    private record Drop(Event event, Collection<?> items, boolean originallyNonempty) {
        boolean ok() {
            return !(event instanceof Cancellable cancel && cancel.isCancelled())
                    && (!originallyNonempty || !items.isEmpty());
        }
    }
    private static final class Attempt {
        final BlockBreakEvent event;
        final Material material;
        final State original;
        final LandscapeConfig config;
        final Tool tool;
        final boolean survival, permission, vein;
        final String biome;
        Drop drop;
        Attempt(BlockBreakEvent event, State state, LandscapeConfig config, Tool tool, boolean vein,
                boolean survival, boolean permission, String biome) {
            this.event = event;
            this.original = state;
            this.config = config;
            this.tool = tool;
            this.vein = vein;
            material = event.getBlock().getType();
            this.survival = survival;
            this.permission = permission;
            this.biome = biome;
        }
    }
    private final JavaPlugin plugin;
    private volatile LandscapeConfig config;
    private final LandStore db;
    private final LandOrigins origins;
    private final LandHistory history;
    private final FieldJournal journal;
    private final FieldRecords records;
    private final TreasureMaps maps = new TreasureMaps();
    private final Map<Key, Attempt> pending = new LinkedHashMap<>();
    private final Deque<Batch> committing = new ArrayDeque<>();
    private final List<Award> delivered = new ArrayList<>();
    private final Map<Key, Root> roots = new LinkedHashMap<>();
    private final Map<String, Long> counts = new TreeMap<>();
    private Class<? extends Event> veinBreak;
    private Method source;
    private String veinStatus = "native events only";
    private boolean warned;
    public Landscaping(JavaPlugin plugin) {
        this.plugin = plugin;
        LandStore opened = null;
        try {
            opened = new LandStore(plugin.getDataFolder().toPath().resolve("landscaping/field.sqlite"));
        } catch (Exception e) {
            plugin.getLogger().severe("Landscaping storage unavailable. Payouts suspended. " + e);
        }
        db = opened;
        history = new LandHistory(plugin, db, () -> config);
        origins = new LandOrigins(plugin, db, () -> config, history);
        journal = new FieldJournal(plugin, db, () -> config);
        records = new FieldRecords(db);
    }
    public void start() {
        var manager = Bukkit.getPluginManager();
        manager.registerEvents(origins, plugin);
        manager.registerEvents(this, plugin);
        manager.registerEvents(journal, plugin);
        Bukkit.getWorlds().forEach(origins::resume);
        boolean loaded = loadConfiguration();
        origins.editHook();
        hookVeins();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
        reportConfiguration(loaded ? "Loaded" : "Could not load", Bukkit.getConsoleSender());
    }
    public boolean reload() {
        return reload(Bukkit.getConsoleSender());
    }
    public boolean reload(CommandSender sender) {
        boolean loaded = loadConfiguration();
        reportConfiguration(loaded ? "Reloaded" : "Could not reload", sender);
        return loaded;
    }
    private void reportConfiguration(String outcome, CommandSender sender) {
        String message = outcome + " " + LandscapeConfig.FILE + ". " + status();
        plugin.getLogger().info(message);
        if (sender != Bukkit.getConsoleSender())
            sender.sendMessage(message);
    }
    private boolean loadConfiguration() {
        try {
            var next = LandscapeConfig.load(plugin);
            if (db != null && db.healthy() && !next.enabled && !next.track
                    && (config == null || origins.tracking()))
                db.invalidate();
            config = next;
            history.reset();
            journal.refreshRecipe();
            return true;
        } catch (Exception | LinkageError e) {
            plugin.getLogger().severe("Error applying " + LandscapeConfig.FILE + ": " + e);
            return false;
        }
    }
    public void stop() {
        tick();
        try {
            if (db != null && db.healthy()) {
                publishCommitted(true);
                writeBreaks(List.of()); // Acknowledge the final inventory and world deliveries.
                publishCommitted(true);
                db.awaitCommit();
            }
        } catch (RuntimeException problem) {
            reportFailure(problem);
        }
        try {
            origins.stop();
        } catch (RuntimeException | LinkageError problem) {
            reportFailure(problem);
        }
        try {
            journal.stop();
        } catch (RuntimeException | LinkageError problem) {
            reportFailure(problem);
        }
        if (db != null)
            try {
                db.close();
            } catch (Exception e) {
                plugin.getLogger().severe("Closing Landscaping: " + e);
            }
        pending.clear();
        committing.clear();
        delivered.clear();
        roots.clear();
    }
    private void tick() {
        try {
            if (db == null)
                return;
            if (!db.healthy()) {
                pending.clear();
                committing.clear();
                delivered.clear();
                db.awaitCommit(); // Surface a failed worker commit even on an idle server.
                return;
            }
            publishCommitted(false);
            origins.tick();
            if (!pending.isEmpty()) {
                var completed = List.copyOf(pending.values());
                pending.clear();
                writeBreaks(completed);
            } else if (!delivered.isEmpty()) {
                writeBreaks(List.of()); // The last delivery still needs its receipt on an idle tick.
            }
            history.tick();
            if (!roots.isEmpty() && Bukkit.getCurrentTick() % 100 == 0)
                roots.values().removeIf(r -> Bukkit.getCurrentTick() - r.tick >= 6000);
        } catch (RuntimeException | LinkageError e) {
            reportFailure(e);
        }
    }
    private void reportFailure(Throwable error) {
        if (!warned) {
            warned = true;
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Landscaping could not commit an operation", error);
        }
    }
    private void count(Attempt a, String reason) {
        counts.merge((a.vein ? "vein/" : "manual/") + reason, 1L, Long::sum);
    }
    private void hookVeins() {
        var pluginManager = Bukkit.getPluginManager();
        var vein = pluginManager.getPlugin("Veinminer");
        if (vein == null || !vein.isEnabled())
            return;
        try {
            var loader = vein.getClass().getClassLoader();
            var prefix = "de.miraculixx.veinminer.VeinMinerEvent$";
            var extra = Class.forName(prefix + "VeinminerEvent", false, loader).asSubclass(BlockBreakEvent.class);
            var drops = Class.forName(prefix + "VeinminerDropEvent", false, loader).asSubclass(Event.class);
            var sourceMethod = extra.getMethod("getSourceLocation");
            var who = drops.getMethod("getPlayer");
            var state = drops.getMethod("getBlockState");
            var items = drops.getMethod("getItems");
            pluginManager.registerEvent(drops, this, EventPriority.LOWEST, (listener, event) -> {
                if (!drops.isInstance(event))
                    return;
                try {
                    var player = (Player) who.invoke(event);
                    var block = (BlockState) state.invoke(event);
                    var results = (Collection<?>) items.invoke(event);
                    var a = pending.get(new Key(player.getUniqueId(), Pos.of(block.getBlock())));
                    if (a != null && a.vein && a.material == block.getType() && a.drop == null)
                        a.drop = new Drop(event, results, !results.isEmpty());
                } catch (ReflectiveOperationException | ClassCastException ex) {
                    throw new EventException(ex);
                }
            }, plugin, false);
            source = sourceMethod;
            veinBreak = extra;
            veinStatus = "paired per-block events";
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            veinStatus = "unsupported event API";
            plugin.getLogger().warning("Landscaping Veinminer hook unavailable: " + e);
        }
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void capture(BlockBreakEvent e) {
        if (!origins.tracking())
            return;
        var p = e.getPlayer();
        var b = e.getBlock();
        var c = config;
        boolean vein = veinBreak != null && veinBreak.isInstance(e);
        boolean starter = !vein && veinBreak != null && c != null && c.enabled;
        boolean supported = SUPPORTED.contains(b.getType());
        if (!supported && !starter)
            return;
        Key key = new Key(p.getUniqueId(), Pos.of(b));
        // Paused tracking still spends the revision, but needs no enchantments or biome lookup.
        boolean rewards = c != null && c.enabled && c.bonus;
        Tool tool = starter || (rewards && !vein) ? Tool.capture(p.getInventory().getItemInMainHand()) : null;
        if (starter) {
            Root old = roots.get(key);
            if (tool.allowed(c) || old != null) {
                if (old == null || Bukkit.getCurrentTick() - old.tick >= 6000 || Objects.equals(old.tool, tool)) {
                    if (roots.size() >= 8192)
                        roots.remove(roots.keySet().iterator().next());
                    roots.put(key, new Root(tool, e, Bukkit.getCurrentTick()));
                } else
                    roots.put(key, new Root(null, e, Bukkit.getCurrentTick()));
            }
        }
        if (!supported)
            return;
        if (vein) {
            tool = null;
            try {
                var src = (Location) source.invoke(e);
                if (src != null && src.getWorld() == b.getWorld()) {
                    var r = roots.get(new Key(p.getUniqueId(), Pos.of(src.getBlock())));
                    if (r != null && !r.event.isCancelled() && r.event.isDropItems()
                            && Bukkit.getCurrentTick() - r.tick < 6000)
                        tool = r.tool;
                }
            } catch (ReflectiveOperationException ignored) { /* Unpaired bulk targets cannot earn loot. */
            }
        } else if (e.getClass() != BlockBreakEvent.class) {
            tool = null; // An unknown bulk event has no verified per-block completion contract.
        }
        var prior = pending.remove(key);
        if (prior != null && prior.event != e)
            writeBreaks(List.of(prior));
        if (pending.size() >= 8192) {
            origins.observeRemoval(e, b.getType());
            counts.merge("over capacity", 1L, Long::sum);
            return;
        }
        boolean survival = rewards && p.getGameMode() == GameMode.SURVIVAL && p.isOnline();
        boolean permission = rewards && p.hasPermission(USE);
        String biome = rewards ? b.getBiome().getKey().toString() : null;
        Material material = b.getType();
        World world = b.getWorld();
        boolean canRoll = rewards && survival && permission
                && tool != null && tool.allowed(c) && !tool.silk && c.blocks.contains(material)
                && c.table(world.getName(), world.getEnvironment()).getOrDefault(material, List.of())
                        .stream().anyMatch(entry -> entry.applies(biome));
        var original = origins.state(b, material, canRoll);
        if (canRoll && original.origin() == MiningOrigin.UNKNOWN)
            history.request(world, b.getX() >> 4, b.getZ() >> 4, false);
        pending.put(key, new Attempt(e, original, c, tool, vein, survival, permission, biome));
    }
    @EventHandler(priority = EventPriority.LOWEST)
    public void drops(BlockDropItemEvent e) {
        if (pending.isEmpty()) return;
        var a = pending.get(new Key(e.getPlayer().getUniqueId(), Pos.of(e.getBlock())));
        if (a != null && !a.vein && a.material == e.getBlockState().getType() && a.drop == null)
            a.drop = new Drop(e, e.getItems(), !e.getItems().isEmpty());
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void unload(ChunkUnloadEvent e) {
        var c = e.getChunk();
        history.unload(c);
        flushArea(pos -> pos.world().equals(c.getWorld().getUID())
                && (pos.x() >> 4) == c.getX() && (pos.z() >> 4) == c.getZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unload(WorldUnloadEvent e) {
        UUID world = e.getWorld().getUID();
        flushArea(pos -> pos.world().equals(world));
    }

    private void flushArea(Predicate<Pos> unloading) {
        if (pending.isEmpty() && committing.isEmpty()) return;
        var completed = new ArrayList<Attempt>();
        var iterator = pending.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var p = entry.getKey().pos;
            if (unloading.test(p)) {
                iterator.remove();
                completed.add(entry.getValue());
            }
        }
        if (!completed.isEmpty())
            writeBreaks(completed);
        // Give already-earned ground drops a chance to land before their chunk disappears.
        if (committing.stream().flatMap(batch -> batch.awards().stream())
                .anyMatch(award -> unloading.test(award.dig().pos())))
            publishCommitted(true);
    }

    private void writeBreaks(Collection<Attempt> attempts) {
        if (attempts.isEmpty() && delivered.isEmpty())
            return;
        var awards = new ArrayList<Award>();
        var notices = new ArrayList<Runnable>();
        var acknowledgements = List.copyOf(delivered);
        delivered.clear();
        var commit = db.commitLater(() -> {
            for (Award award : acknowledgements) {
                var first = records.finish(award.id(), award.dig(), award.finds(), award.config());
                notices.add(() -> announce(award, first));
            }
            for (var attempt : attempts)
                finish(attempt, awards);
        });
        if (!awards.isEmpty() || !notices.isEmpty())
            committing.addLast(new Batch(commit, awards, notices));
    }

    private void publishCommitted(boolean wait) {
        while (!committing.isEmpty() && (wait || committing.getFirst().commit().isDone())) {
            var batch = committing.removeFirst();
            batch.commit().join();
            for (Award award : batch.awards()) {
                try {
                    deliver(award);
                } catch (RuntimeException | LinkageError problem) {
                    plugin.getLogger().log(java.util.logging.Level.SEVERE,
                            "Landscaping award awaiting review: " + award.id(), problem);
                }
            }
            for (Runnable notice : batch.notices()) {
                try {
                    notice.run();
                } catch (RuntimeException | LinkageError problem) {
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not display a field find", problem);
                }
            }
        }
    }

    static boolean stillEligible(Player player, World world) {
        return player.isOnline() && player.getWorld() == world && player.getGameMode() == GameMode.SURVIVAL
                && player.hasPermission(USE);
    }

    private void finish(Attempt a, List<Award> awards) {
        var e = a.event;
        var p = e.getPlayer();
        var b = e.getBlock();
        var pos = Pos.of(b);
        if (e.isCancelled()) {
            count(a, "cancelled");
            return;
        }
        if (!LandOrigins.loaded(b) || b.getType() == a.material)
            return;
        var c = a.config;
        String reason = null;
        List<Entry> entries = List.of();
        if (c == null || c != config || !c.enabled || !c.bonus)
            reason = "paused";
        else if (!e.isDropItems() || a.drop == null || !a.drop.ok())
            reason = "suppressed";
        else if (!a.survival || !a.permission || !stillEligible(p, b.getWorld()))
            reason = "permission or gamemode";
        else if (a.tool == null || !a.tool.allowed(c))
            reason = "tool";
        else if (a.tool.silk)
            reason = "silk touch";
        else if (!a.original.origin().eligible() || origins.busy(pos))
            reason = a.original.origin().name().toLowerCase(Locale.ROOT);
        else if (!c.blocks.contains(a.material))
            reason = "material disabled";
        else {
            entries = c.table(b.getWorld().getName(), b.getWorld().getEnvironment())
                              .getOrDefault(a.material, List.of())
                              .stream()
                              .filter(entry -> entry.applies(a.biome))
                              .toList();
            if (entries.isEmpty())
                reason = "no applicable table";
        }
        if (!db.spend(pos, a.material, a.original)) {
            count(a, "superseded");
            return;
        }
        count(a, reason == null
                ? (c.audit ? "audit " : "accepted ") + (a.original.sampled() ? "terrain sample"
                        : a.original.origin().name().toLowerCase(Locale.ROOT))
                : reason);
        if (reason != null || c.audit)
            return;
        var finds = new ArrayList<Find>();
        var dig = b.getLocation();
        for (var entry : entries) {
            var find = entry.roll(c.multiplier(a.tool.fortune), ThreadLocalRandom.current(), dig, maps);
            if (find != null)
                finds.add(find);
        }
        var excavation =
                new FieldRecords.Excavation(p.getUniqueId(), pos, b.getWorld().getName(), a.biome, a.material);
        if (finds.isEmpty())
            records.finish(null, excavation, finds, c);
        else
            awards.add(new Award(records.prepare(excavation, finds), excavation, finds, c));
    }

    private void deliver(Award award) {
        var pos = award.dig().pos();
        var world = Bukkit.getWorld(pos.world());
        if (world == null || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)) {
            plugin.getLogger().warning("Landscaping award awaiting review: " + award.id());
            return;
        }
        var location = new Location(world, pos.x() + .5, pos.y() + .5, pos.z() + .5);
        Player p = Bukkit.getPlayer(award.dig().owner());
        for (var find : award.finds()) {
            int left = find.quantity();
            while (left > 0) {
                int size = Math.min(left, find.stackLimit());
                var stack = find.stack(size);
                left -= size;
                if (award.config().insert && p != null && p.isOnline() && !p.isDead())
                    for (var rest : p.getInventory().addItem(stack).values())
                        world.dropItemNaturally(location, rest);
                else
                    world.dropItemNaturally(location, stack);
            }
        }
        delivered.add(award);
    }

    private void announce(Award award, List<Find> first) {
        var c = award.config();
        var p = Bukkit.getPlayer(award.dig().owner());
        if (p == null || !p.isOnline() || !c.journal)
            return;
        var finds = award.finds();
        var show = new LinkedHashSet<String>();
        if (c.announce)
            first.forEach(f -> show.add(f.discovery()));
        if (c.rare)
            finds.stream().filter(f -> f.rarity().equalsIgnoreCase("rare")).forEach(f -> show.add(f.discovery()));
        if (!show.isEmpty()) {
            var pos = award.dig().pos();
            var world = Bukkit.getWorld(pos.world());
            if (world == null)
                return;
            var location = new Location(world, pos.x() + .5, pos.y() + .5, pos.z() + .5);
            p.sendActionBar(net.kyori.adventure.text.Component.text("Field find · "
                    + String.join(", ", show.stream().map(FieldRecords::label).toList())));
            if (c.sound)
                p.playSound(location, Sound.BLOCK_AMETHYST_BLOCK_CHIME, .5f, 1.3f);
            if (c.particles)
                p.spawnParticle(Particle.HAPPY_VILLAGER, location, 6, .25, .2, .25, 0);
        }
    }
    @EventHandler
    public void quit(PlayerQuitEvent e) {
        roots.keySet().removeIf(k -> k.player.equals(e.getPlayer().getUniqueId()));
    }
    @EventHandler
    public void provider(PluginEnableEvent e) {
        if (e.getPlugin().getName().equals("CoreProtect"))
            history.reset();
    }
    @EventHandler
    public void provider(PluginDisableEvent e) {
        if (e.getPlugin().getName().equals("CoreProtect"))
            history.reset();
    }
    public void recipes() {
        journal.refreshRecipe();
    }
    private String status() {
        String info = config == null ? "has no active configuration"
                                     : (config.enabled ? "enabled" : "disabled")
                        + ", bonus loot " + (config.bonus ? "enabled" : "disabled")
                        + ", origin mode " + (config.audit ? "audit" : "enforce") + ", legacy terrain "
                        + (config.sampleLegacy ? "sample" : "recorded-only") + ", " + config.blocks.size()
                        + " materials, " + ((config.diamond ? 1 : 0) + (config.netherite ? 1 : 0)) + " tools, "
                        + config.environments.size() + " environment and " + config.worlds.size()
                        + " world tables";
        return "Landscaping " + info + ". Gravity tracking " + origins.tracking()
                + ". Journal protection registered. Veinminer: " + veinStatus + ". History: " + history.status()
                + "." + (db == null || !db.healthy() ? " Storage unavailable. Rewards suspended." : "");
    }
    public void command(CommandSender sender, String[] args) {
        if (!sender.hasPermission("reapwright.admin")) {
            sender.sendMessage("You do not have permission.");
            return;
        }
        String action = args.length < 2 ? "status" : args[1].toLowerCase(Locale.ROOT);
        if (action.equals("status")) {
            sender.sendMessage(status());
            if (db == null || !db.healthy())
                return;
            sender.sendMessage("Covered chunks "
                    + db.count("SELECT COUNT(*) FROM chunks WHERE epoch=?", db.epoch()) + ", in flight "
                    + db.count("SELECT COUNT(*) FROM transit WHERE epoch=?", db.epoch()) + ", unresolved awards "
                    + db.count("SELECT COUNT(*) FROM awards") + ", journal recoveries "
                    + db.count("SELECT COUNT(*) FROM recoveries WHERE state!='returned'") + ".");
            sender.sendMessage("Breaks since startup: " + counts);
            if (sender instanceof Player player && config != null && config.sampleLegacy) {
                var here = Pos.of(player.getLocation().getBlock());
                if (!db.coverage(here).equals("NATURAL") && db.samplingBlocked(here))
                    sender.sendMessage("Local sampling here requires a chunk review after a tracking gap. Use /reapwright landscaping reconcile.");
            }
            return;
        }
        if (!origins.tracking()) {
            sender.sendMessage("Landscaping tracking is paused or unavailable.");
            return;
        }
        if (action.equals("inspect") && sender instanceof Player p && args.length == 2) {
            var b = p.getTargetBlockExact(12);
            if (b == null) {
                sender.sendMessage("Look at a block within 12 blocks.");
                return;
            }
            var pos = Pos.of(b);
            var state = origins.state(b, b.getType());
            sender.sendMessage(b.getType() + " at " + pos.x() + ", " + pos.y() + ", " + pos.z() + " in "
                    + b.getWorld().getName() + ". Coverage " + db.coverage(pos) + ". Origin " + state.description()
                    + ". Unspent eligible origin: "
                    + (SUPPORTED.contains(b.getType()) && state.origin().eligible()) + ".");
            if (config != null && config.sampleLegacy && SUPPORTED.contains(b.getType())
                    && state.origin() == MiningOrigin.UNKNOWN) {
                if (db.samplingBlocked(pos))
                    sender.sendMessage("Local sampling here requires a chunk review after a tracking gap. Use /reapwright landscaping reconcile.");
                else if (state.revision() != 0)
                    sender.sendMessage("A local record prevents a fresh terrain sample.");
                else if (origins.busy(pos) || com.iruixos.reapwright.ManagedStructures.guildGenerated(b))
                    sender.sendMessage("Active changes or a managed structure prevent this terrain sample.");
                else if (db.coverage(pos).equals("PENDING")
                        || !history.readyForSample(b.getWorld(), pos.x() >> 4, pos.z() >> 4, db.coverage(pos)))
                    sender.sendMessage("Waiting for a complete CoreProtect chunk lookup. Check landscaping status.");
                else if (db.canSample(pos))
                    sender.sendMessage("The surrounding terrain did not provide enough usable evidence to confirm this block.");
            }
            return;
        }
        if (action.equals("reconcile")) {
            World world = null;
            int x = 0, z = 0;
            if (args.length == 2 && sender instanceof Player p) {
                world = p.getWorld();
                x = p.getLocation().getBlockX() >> 4;
                z = p.getLocation().getBlockZ() >> 4;
            } else if (args.length == 5) {
                world = Bukkit.getWorld(args[2]);
                try {
                    x = Integer.parseInt(args[3]);
                    z = Integer.parseInt(args[4]);
                } catch (NumberFormatException ex) {
                    world = null;
                }
            }
            if (world == null)
                sender.sendMessage("Use /reapwright landscaping reconcile <world> <chunk-x> <chunk-z>.");
            else if (!world.isChunkLoaded(x, z))
                sender.sendMessage("Load the chunk before reconciling it.");
            else {
                if (config != null && config.sampleLegacy) {
                    db.reviewTerrain(world.getUID(), x, z);
                    sender.sendMessage("Local terrain sampling enabled for reviewed chunk " + world.getName() + " " + x
                            + "," + z + ". Each unrecorded block still needs a matching terrain sample.");
                }
                if (history.request(world, x, z, true))
                    sender.sendMessage("Queued the loaded chunk for CoreProtect historical reconciliation.");
                else if (config != null && config.sampleLegacy)
                    sender.sendMessage("CoreProtect is optional for local terrain sampling. No historical lookup was queued.");
                else
                    sender.sendMessage("No CoreProtect lookup queued. Check its availability and the historical reconciliation settings.");
            }
            return;
        }
        if (action.equals("invalidate") && args.length == 3 && args[2].equalsIgnoreCase("confirm")) {
            origins.invalidate();
            sender.sendMessage("Historical and generated coverage invalidated. Player records preserved.");
            return;
        }
        sender.sendMessage("Use /reapwright landscaping status | inspect | reconcile [world chunk-x chunk-z] | "
                           + "invalidate confirm.");
    }
}
