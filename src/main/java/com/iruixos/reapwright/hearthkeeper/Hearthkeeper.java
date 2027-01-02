package com.iruixos.reapwright.hearthkeeper;

import com.iruixos.reapwright.BuildAccess;
import com.iruixos.reapwright.ManagedStructures;

import com.iruixos.reapwright.ConfigVersionComments;
import com.iruixos.reapwright.ReapwrightChat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Chunk;
import org.bukkit.ExplosionResult;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Campfire;
import org.bukkit.block.data.Lightable;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event.Result;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.CauldronLevelChangeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class Hearthkeeper implements Listener {
    public static final String PERMISSION = "reapwright.hearthkeeper";
    private static final String FILE = "config-hearthkeeper.yml";
    private final JavaPlugin plugin;
    private final PotStorage store;
    private final ManagedStructures structures;
    private final Set<Chunk> activeChunks = new HashSet<>();
    private List<HearthRecipe> recipes = List.of();
    private Set<Material> ingredients = Set.of();
    private BukkitTask clock;

    public Hearthkeeper(JavaPlugin plugin) {
        this.plugin = plugin;
        store = new PotStorage(plugin);
        structures = new ManagedStructures(plugin);
    }

    public boolean reload() {
        File file = new File(plugin.getDataFolder(), FILE);
        try {
            if (!file.exists()) plugin.saveResource(FILE, false);
            YamlConfiguration config = new YamlConfiguration();
            config.load(file);
            if (!config.isBoolean("enabled")) throw new IllegalArgumentException("enabled must be true or false");
            boolean enabled = config.getBoolean("enabled");
            List<HearthRecipe> next = enabled ? HearthRecipe.load(config) : List.of();
            ConfigVersionComments.ensure(file.toPath(), plugin.getPluginMeta().getVersion(), plugin.getLogger());
            stop();
            recipes = next;
            ingredients = recipes.stream().flatMap(recipe -> recipe.ingredients().keySet().stream()).collect(Collectors.toUnmodifiableSet());
            if (enabled) {
                for (var world : plugin.getServer().getWorlds())
                    for (Chunk chunk : world.getLoadedChunks()) observe(chunk);
                clock = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
            }
            plugin.getLogger().info("Hearthkeeper " + (enabled ? "enabled (" + recipes.size() + " recipes)." : "disabled."));
            return true;
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException error) {
            plugin.getLogger().severe("Could not load " + FILE + ". Keeping the previous Hearthkeeper settings. " + error.getMessage());
            return false;
        }
    }

    public void stop() {
        if (clock != null) clock.cancel();
        clock = null;
        activeChunks.clear();
    }

    public void showRecipes(CommandSender sender) {
        if (clock == null) {
            sender.sendMessage(Component.text("Hearthkeeper is disabled.", NamedTextColor.GRAY));
            return;
        }
        sender.sendMessage(ReapwrightChat.prefix().append(Component.text(" Hearthkeeper recipes", NamedTextColor.GOLD)));
        for (HearthRecipe recipe : recipes) {
            sender.sendMessage(Component.text(recipe.name() + " — ", NamedTextColor.YELLOW)
                    .append(Component.text(HearthRecipe.describe(recipe.ingredients()) + " · "
                            + recipe.seconds() + "s · " + portions(recipe.servings()), NamedTextColor.WHITE)));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onUse(PlayerInteractEvent event) {
        if (clock == null || event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND
                || event.useInteractedBlock() == Result.DENY || event.useItemInHand() == Result.DENY) return;
        Block cauldron = event.getClickedBlock();
        if (cauldron == null || cauldron.getType() != Material.WATER_CAULDRON) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || !player.hasPermission(PERMISSION)) return;
        ItemStack held = player.getInventory().getItemInMainHand();
        Material type = held.getType();
        if (!type.isAir() && type != Material.BOWL && !ingredients.contains(type)) return;
        Campfire fire = fireBelow(cauldron);
        // The visible cauldron and the campfire that owns the ingredients can span two regions.
        if (fire == null || !mayUse(player, cauldron) || !mayUse(player, fire.getBlock())) return;
        event.setCancelled(true);
        CookingPot pot = store.read(fire);
        if (pot instanceof CookingPot.Damaged) {
            tell(player, "This pot has damaged data. Ask a server administrator to check it.");
            return;
        }
        if (type.isAir()) {
            if (player.isSneaking() && pot instanceof CookingPot.Ingredients raw) reclaim(player, fire, raw);
            else if (player.isSneaking() && pot == null) showRecipes(player);
            else tell(player, describe(pot, fire));
        } else if (type == Material.BOWL) {
            if (pot instanceof CookingPot.Batch batch && batch.ready()) serve(player, cauldron, fire, batch, held);
            else tell(player, describe(pot, fire));
        } else if (pot instanceof CookingPot.Batch) {
            tell(player, describe(pot, fire));
        } else if (!lit(fire)) {
            tell(player, "Light the campfire to add ingredients.");
        } else if (held.hasItemMeta()) {
            tell(player, "Use a plain ingredient. This item has been kept.");
        } else {
            List<Material> items = pot instanceof CookingPot.Ingredients raw ? raw.items() : List.of();
            addIngredient(player, fire, held, items);
        }
    }

    boolean mayUse(Player player, Block pot) {
        if (!BuildAccess.allowed(plugin.getServer(), player, pot.getLocation())
                || structures.ownerOf(pot) != null) return false;
        var guard = plugin.getServer().getPluginManager().getPlugin("WorldGuard");
        if (guard == null) return true;
        if (!guard.isEnabled()) return false;
        try {
            return HearthRegion.mayUse(player, pot);
        } catch (RuntimeException | LinkageError error) {
            plugin.getLogger().warning("Hearthkeeper could not check WorldGuard at " + pot.getLocation() + ": " + error);
            return false;
        }
    }

    private void addIngredient(Player player, Campfire fire, ItemStack held, List<Material> items) {
        List<Material> next = new ArrayList<>(items);
        next.add(held.getType());
        Map<Material, Integer> counts = HearthRecipe.counts(next);
        List<HearthRecipe> possible = recipes.stream().filter(r -> r.fits(counts)).toList();
        if (possible.isEmpty()) {
            tell(player, "That ingredient doesn't fit this pot. Check /reapwright recipes.");
            return;
        }
        HearthRecipe exact = possible.stream().filter(r -> r.ingredients().equals(counts)).findFirst().orElse(null);
        CookingPot pot = exact == null ? new CookingPot.Ingredients(next) : CookingPot.Batch.start(exact);
        if (!store.write(fire, pot)) return;
        takeOne(player.getInventory(), held);
        if (exact != null) {
            store.track(fire.getBlock());
            activeChunks.add(fire.getChunk());
        }
        sound(fire.getBlock(), Sound.BLOCK_BUBBLE_COLUMN_BUBBLE_POP, 0.55f);
        tell(player, describe(pot, fire));
    }

    private void reclaim(Player player, Campfire fire, CookingPot.Ingredients raw) {
        if (!store.write(fire, null)) return;
        HearthRecipe.counts(raw.items()).forEach((material, count) -> give(player, ItemStack.of(material, count)));
        tell(player, "Uncooked ingredients returned.");
    }

    private void serve(Player player, Block cauldron, Campfire fire, CookingPot.Batch batch, ItemStack held) {
        if (held.hasItemMeta()) {
            tell(player, "Use a plain empty bowl.");
            return;
        }
        ItemStack meal = ItemStack.of(batch.bowlItem());
        meal.editMeta(meta -> meta.itemName(Component.text(batch.name())));
        CookingPot remaining = batch.serve();
        if (!store.write(fire, remaining)) return;
        PlayerInventory inventory = player.getInventory();
        if (held.getAmount() == 1) inventory.setItemInMainHand(meal);
        else {
            takeOne(inventory, held);
            give(player, meal);
        }
        if (remaining == null) cauldron.setType(Material.CAULDRON);
        sound(cauldron, Sound.ITEM_BOTTLE_FILL, 0.65f);
        tell(player, batch.name() + " · " + portions(batch.servings() - 1) + " remaining");
    }

    private static void takeOne(PlayerInventory inventory, ItemStack held) {
        inventory.setItemInMainHand(held.getAmount() == 1 ? null : held.asQuantity(held.getAmount() - 1));
    }

    private static void give(Player player, ItemStack stack) {
        player.getInventory().addItem(stack).values().forEach(left ->
                player.getWorld().dropItemNaturally(player.getLocation(), left));
    }

    private String describe(CookingPot pot, Campfire fire) {
        if (pot instanceof CookingPot.Batch batch) {
            if (batch.ready()) return batch.name() + " · " + portions(batch.servings()) + " remaining";
            return batch.name() + " · " + (lit(fire) ? "simmering" : "paused, relight the campfire") + " · " + batch.seconds() + "s";
        }
        if (pot instanceof CookingPot.Ingredients raw) {
            Map<Material, Integer> supplied = HearthRecipe.counts(raw.items());
            List<HearthRecipe> possible = recipes.stream().filter(r -> r.fits(supplied)).toList();
            if (possible.size() == 1) {
                HearthRecipe recipe = possible.getFirst();
                Map<Material, Integer> missing = recipe.missing(supplied);
                if (missing.isEmpty()) return "Recipe changed · Sneak + empty hand to reclaim and start a fresh batch";
                return recipe.name() + " · Still needed: " + HearthRecipe.describe(missing);
            }
            return "In the pot: " + HearthRecipe.describe(supplied) + " · Sneak + empty hand to reclaim";
        }
        return "Empty pot · Sneak + empty hand for recipes";
    }

    private static String portions(int count) { return count + (count == 1 ? " serving" : " servings"); }
    private static void tell(Player p, String message) { p.sendActionBar(Component.text(message, NamedTextColor.YELLOW)); }
    private static boolean lit(Campfire fire) { return ((Lightable) fire.getBlockData()).isLit(); }
    private static void sound(Block block, Sound sound, float volume) {
        block.getWorld().playSound(block.getLocation().add(0.5, 0.8, 0.5), sound, volume, 1.0f);
    }

    private static Campfire fireBelow(Block cauldron) {
        if (cauldron.getY() <= cauldron.getWorld().getMinHeight()) return null;
        Block lower = cauldron.getRelative(BlockFace.DOWN);
        return isFire(lower.getType()) && lower.getState() instanceof Campfire fire ? fire : null;
    }

    private static boolean isFire(Material type) { return type == Material.CAMPFIRE || type == Material.SOUL_CAMPFIRE; }

    private void observe(Chunk chunk) { if (store.indexed(chunk)) activeChunks.add(chunk); }

    private void tick() {
        for (var it = activeChunks.iterator(); it.hasNext();) {
            Chunk chunk = it.next();
            if (!chunk.isLoaded()) { it.remove(); continue; }
            int[] positions = store.positions(chunk);
            int kept = 0;
            for (int position : positions) {
                if (advance(PotStorage.fireAt(chunk, position))) positions[kept++] = position;
            }
            if (kept != positions.length) store.positions(chunk, Arrays.copyOf(positions, kept));
            if (kept == 0) it.remove();
        }
    }

    /** Return true while the pot still needs a future cooking tick. */
    private boolean advance(Block block) {
        if (!isFire(block.getType()) || !(block.getState() instanceof Campfire fire)) return false;
        if (!(store.read(fire) instanceof CookingPot.Batch batch) || batch.ready()) return false;
        if (block.getRelative(BlockFace.UP).getType() != Material.WATER_CAULDRON) {
            store.write(fire, null);
            return false;
        }
        if (!lit(fire)) return true;
        CookingPot.Batch next = batch.simmer();
        if (!store.write(fire, next)) return true;
        block.getWorld().spawnParticle(Particle.CLOUD, block.getX() + 0.5, block.getY() + 2.05,
                block.getZ() + 0.5, 1, 0.12, 0.03, 0.12, 0.005);
        if (next.ready()) sound(block, Sound.BLOCK_BREWING_STAND_BREW, 0.65f);
        return !next.ready();
    }

    @EventHandler public void onLoad(ChunkLoadEvent event) { if (clock != null) observe(event.getChunk()); }
    @EventHandler public void onUnload(ChunkUnloadEvent event) { activeChunks.remove(event.getChunk()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnload(WorldUnloadEvent event) { activeChunks.removeIf(c -> c.getWorld().equals(event.getWorld())); }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onWaterChange(CauldronLevelChangeEvent event) {
        if (clock == null || event.getBlock().getType() != Material.WATER_CAULDRON) return;
        Campfire fire = fireBelow(event.getBlock());
        if (fire != null && store.occupied(fire)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWaterRemoved(CauldronLevelChangeEvent event) {
        if (clock == null && event.getNewState().getType() != Material.WATER_CAULDRON) forget(event.getBlock());
    }

    private void forget(Block block) {
        if (block.getType() != Material.WATER_CAULDRON && block.getType() != Material.CAULDRON) return;
        Campfire fire = fireBelow(block);
        if (fire != null && store.occupied(fire)) store.write(fire, null);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) { forget(event.getBlock()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) { if (event.canBuild()) forget(event.getBlockPlaced()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent event) { forgetDestroyed(event.getExplosionResult(), event.blockList()); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) { forgetDestroyed(event.getExplosionResult(), event.blockList()); }

    private void forgetDestroyed(ExplosionResult result, List<Block> blocks) {
        if (result == ExplosionResult.DESTROY || result == ExplosionResult.DESTROY_WITH_DECAY)
            blocks.forEach(this::forget);
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPush(BlockPistonExtendEvent event) { event.getBlocks().forEach(this::forget); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPull(BlockPistonRetractEvent event) { event.getBlocks().forEach(this::forget); }
}
