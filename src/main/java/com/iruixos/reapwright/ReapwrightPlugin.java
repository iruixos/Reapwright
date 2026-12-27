package com.iruixos.reapwright;

import com.iruixos.reapwright.hearthkeeper.Hearthkeeper;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import org.bukkit.NamespacedKey;
import org.bukkit.event.player.PlayerHarvestBlockEvent;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.inventory.BrewingRecipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class ReapwrightPlugin extends JavaPlugin implements Listener {
    private Hearthkeeper hearthkeeper;
    private NamespacedKey potatoRecipeKey;
    private boolean potatoRecipeActive;
    private com.iruixos.reapwright.treefeller.TreeProtectionAudit cropProtection;
    private com.iruixos.reapwright.treefeller.TreeFeller treeFeller;
    private YamlConfiguration treeFellerConfig = new YamlConfiguration();
    private com.iruixos.reapwright.mining.MiningBonusLoot miningBonusLoot;
    private Set<Material> allowedTools = Set.of();
    private Set<Material> enabledCrops = Set.of();
    private int harvestWidth;
    private boolean harvestParticles;
    private boolean harvestSound;
    private boolean composting;
    private double compostChance;
    private boolean potatoBrewing;

    @Override public void onEnable() {
        printStartupBanner();
        saveDefaultConfig();
        potatoRecipeKey = new NamespacedKey(this, "poisonous_potato_poison");
        cropProtection = new com.iruixos.reapwright.treefeller.TreeProtectionAudit(this);
        loadSettings();
        getServer().getPluginManager().registerEvents(this, this);
        treeFeller = new com.iruixos.reapwright.treefeller.TreeFeller(this);
        getServer().getPluginManager().registerEvents(treeFeller, this);
        miningBonusLoot = new com.iruixos.reapwright.mining.MiningBonusLoot(this);
        getServer().getPluginManager().registerEvents(miningBonusLoot, this);
        com.iruixos.reapwright.mining.VeinminerMiningHook.register(this, miningBonusLoot);
        treeFeller.logStatus();
        hearthkeeper = new Hearthkeeper(this);
        hearthkeeper.reload();
        getServer().getPluginManager().registerEvents(hearthkeeper, this);
    }

    private void printStartupBanner() {
        String version = getPluginMeta().getVersion();
        String minecraftVersion = org.bukkit.Bukkit.getMinecraftVersion();
        String[] lines = {
            "[R] Reapwright v" + version,
            "    by iruixos",
            "    Paper " + minecraftVersion + " / MC " + minecraftVersion
        };
        int contentWidth = 0;
        for (String line : lines) contentWidth = Math.max(contentWidth, line.length());
        int innerWidth = contentWidth + 2;
        String border = "+" + "-".repeat(innerWidth) + "+";
        getLogger().info(" ");
        getLogger().info("  " + border);
        for (String line : lines) {
            getLogger().info("  | " + line + " ".repeat(contentWidth - line.length()) + " |");
        }
        getLogger().info("  " + border);
        getLogger().info(" ");
    }

    private Set<Material> materials(String key) {
        Set<Material> result = EnumSet.noneOf(Material.class);
        for (String name : getConfig().getStringList(key)) {
            Material material = Material.matchMaterial(name);
            if (material == null) getLogger().warning("Unknown material in " + key + ": " + name);
            else result.add(material);
        }
        return result;
    }

    /** Config and Tree Feller share a legacy migration. Validate before applying or writing either. */
    private boolean loadSettings() {
        YamlConfiguration main;
        try {
            main = ModuleConfigFiles.readMain(getDataFolder().toPath().resolve("config.yml"));
        } catch (IOException | InvalidConfigurationException error) {
            getLogger().severe("Could not load config.yml. Keeping current settings: " + error.getMessage());
            return false;
        }
        boolean treesLoaded = loadTreeFellerConfig(main);
        reloadConfig();
        allowedTools = materials("allowed-tools");
        enabledCrops = materials("enabled-crops");
        harvestWidth = Math.max(1, Math.min(9, getConfig().getInt("harvest-area-size", 1)));
        harvestParticles = getConfig().getBoolean("harvest-effects.particles", true);
        harvestSound = getConfig().getBoolean("harvest-effects.sound", true);
        composting = getConfig().getBoolean("poisonous-potatoes.composting.enabled", true);
        compostChance = Math.clamp(getConfig().getDouble("poisonous-potatoes.composting.chance", 0.65), 0.0, 1.0);
        potatoBrewing = getConfig().getBoolean("poisonous-potatoes.brewing.enabled", true);
        syncPotatoRecipe();
        return treesLoaded;
    }

    /** Dedicated Tree Feller configuration; preserves the existing tree-feller.* path. */
    public YamlConfiguration getTreeFellerConfig() {
        return treeFellerConfig;
    }

    private boolean loadTreeFellerConfig(YamlConfiguration main) {
        String fileName = TreeFellerConfigFiles.FILE_NAME;
        try (InputStream stream = getResource(fileName)) {
            if (stream == null) throw new IOException("Bundled " + fileName + " is missing");
            YamlConfiguration defaults = new YamlConfiguration();
            defaults.options().parseComments(true);
            defaults.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            treeFellerConfig = TreeFellerConfigFiles.load(getDataFolder().toPath(), main, defaults,
                    getPluginMeta().getVersion(), getLogger());
            return true;
        } catch (IOException | InvalidConfigurationException error) {
            getLogger().severe("Tree Feller kept its current settings. Check config.yml and " + fileName
                    + ": " + error.getMessage());
            return false;
        }
    }

    @Override public void onDisable() {
        if (miningBonusLoot != null) miningBonusLoot.stop();
        if (hearthkeeper != null) hearthkeeper.stop();
        if (potatoRecipeActive) getServer().removeRecipe(potatoRecipeKey);
        potatoRecipeActive = false;
    }

    // Composter support: mimic the standard potato chance, without changing global vanilla recipes.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCompost(org.bukkit.event.player.PlayerInteractEvent event) {
        if (!getConfig().getBoolean("poisonous-potatoes.composting.enabled", true)) return;
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.COMPOSTER) return;
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType() != Material.POISONOUS_POTATO) return;
        if (!(block.getBlockData() instanceof org.bukkit.block.data.Levelled level)) return;
        if (level.getLevel() >= 8) return;
        event.setCancelled(true);
        if (player.getGameMode() != GameMode.CREATIVE) {
            if (held.getAmount() == 1) player.getInventory().setItemInMainHand(null);
            else held.setAmount(held.getAmount() - 1);
        }
        double chance = Math.max(0, Math.min(1, getConfig().getDouble("poisonous-potatoes.composting.chance", 0.65)));
        boolean success = ThreadLocalRandom.current().nextDouble() < chance;
        if (success) {
            level.setLevel(level.getLevel() + 1);
            block.setBlockData(level);
        }
        block.getWorld().playEffect(block.getLocation(), org.bukkit.Effect.COMPOSTER_FILL_ATTEMPT,
                success ? 1 : 0);
    }

    // Vanilla composters do not accept poisonous potatoes. Handle hopper insertion
    // through the inventory transfer event while leaving ordinary items untouched.
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPoisonousPotatoHopper(org.bukkit.event.inventory.InventoryMoveItemEvent event) {
        if (!getConfig().getBoolean("poisonous-potatoes.composting.enabled", true)) return;
        if (event.getItem().getType() != Material.POISONOUS_POTATO) return;
        org.bukkit.Location destination = event.getDestination().getLocation();
        if (destination == null || destination.getWorld() == null) return;
        Block block = destination.getBlock();
        if (block.getType() != Material.COMPOSTER) return;
        if (!(block.getBlockData() instanceof org.bukkit.block.data.Levelled level)) return;
        if (level.getLevel() >= 8) return;

        // Prevent vanilla insertion (which rejects the item), then consume exactly
        // one item from the source and perform a custom composting attempt.
        event.setCancelled(true);
        org.bukkit.inventory.Inventory source = event.getSource();
        int slot = -1;
        for (int i = 0; i < source.getSize(); i++) {
            ItemStack stack = source.getItem(i);
            if (stack != null && stack.getType() == Material.POISONOUS_POTATO
                    && stack.isSimilar(event.getItem())) { slot = i; break; }
        }
        if (slot < 0) return;
        final int sourceSlot = slot;
        // Defer inventory mutation until after the cancelled transfer completes.
        getServer().getScheduler().runTask(this, () -> {
            if (block.getType() != Material.COMPOSTER) return;
            if (!(block.getBlockData() instanceof org.bukkit.block.data.Levelled current)
                    || current.getLevel() >= 8) return;
            ItemStack stack = source.getItem(sourceSlot);
            if (stack == null || stack.getType() != Material.POISONOUS_POTATO) return;
            if (stack.getAmount() <= 1) source.setItem(sourceSlot, null);
            else { stack.setAmount(stack.getAmount() - 1); source.setItem(sourceSlot, stack); }
            double chance = Math.max(0, Math.min(1,
                    getConfig().getDouble("poisonous-potatoes.composting.chance", 0.65)));
            boolean success = ThreadLocalRandom.current().nextDouble() < chance;
            if (success) {
                current.setLevel(current.getLevel() + 1);
                block.setBlockData(current);
            }
            block.getWorld().playEffect(block.getLocation(), org.bukkit.Effect.COMPOSTER_FILL_ATTEMPT,
                    success ? 1 : 0);
        });
    }

    private static ItemStack potion(PotionType type) {
        ItemStack stack = new ItemStack(Material.POTION);
        stack.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(type));
        return stack;
    }

    private static boolean awkward(ItemStack stack) {
        return stack != null && stack.getType() == Material.POTION
                && stack.getItemMeta() instanceof PotionMeta meta
                && meta.getBasePotionType() == PotionType.AWKWARD;
    }

    @EventHandler
    public void onResourcesReloaded(io.papermc.paper.event.server.ServerResourcesReloadedEvent event) {
        syncPotatoRecipe();
    }

    private void syncPotatoRecipe() {
        if (!potatoBrewing) {
            if (potatoRecipeActive) getServer().removeRecipe(potatoRecipeKey);
            potatoRecipeActive = false;
        } else if (!potatoRecipeActive || getServer().getRecipe(potatoRecipeKey) == null) {
            BrewingRecipe recipe = new BrewingRecipe(potatoRecipeKey, potion(PotionType.POISON),
                    RecipeChoice.predicateChoice(ReapwrightPlugin::awkward, potion(PotionType.AWKWARD)),
                    RecipeChoice.itemType(org.bukkit.inventory.ItemType.POISONOUS_POTATO));
            potatoRecipeActive = getServer().addRecipe(recipe);
            if (!potatoRecipeActive) getLogger().severe("Unable to register the poisonous potato brewing recipe.");
        }
    }

    // Native brewing owns fuel, ingredient validation, hoppers, GUIs and saved progress.
    // Keep the original bottle's name, data and custom effects when changing its base potion.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void preserveBrewMetadata(BrewEvent event) {
        if (potatoRecipeActive) preserveBottleData(event);
    }

    static void preserveBottleData(BrewEvent event) {
        ItemStack ingredient = event.getContents().getIngredient();
        if (ingredient == null || ingredient.getType() != Material.POISONOUS_POTATO) return;
        for (int slot = 0; slot < Math.min(3, event.getResults().size()); slot++) {
            ItemStack input = event.getContents().getItem(slot);
            ItemStack result = event.getResults().get(slot);
            if (!awkward(input) || result == null || result.getType() != Material.POTION
                    || !(result.getItemMeta() instanceof PotionMeta meta)
                    || meta.getBasePotionType() != PotionType.POISON) continue;
            ItemStack converted = input.clone();
            converted.editMeta(PotionMeta.class, bottle -> bottle.setBasePotionType(PotionType.POISON));
            event.getResults().set(slot, converted);
        }
    }

    @Override public java.util.List<String> onTabComplete(CommandSender sender, Command command,
                                                            String alias, String[] args) {
        if (args.length == 1) {
            List<String> choices = new ArrayList<>();
            if (sender.hasPermission(Hearthkeeper.PERMISSION)) choices.add("recipes");
            if (sender.hasPermission("reapwright.admin")) choices.addAll(List.of("reload", "tree", "mining"));
            return choices.stream().filter(s -> s.startsWith(args[0].toLowerCase(java.util.Locale.ROOT))).toList();
        }
        if (!sender.hasPermission("reapwright.admin")) return java.util.List.of();
        if (args.length == 2 && args[0].equalsIgnoreCase("mining")) return List.of("status", "inspect").stream()
                .filter(s -> s.startsWith(args[1].toLowerCase(java.util.Locale.ROOT))).toList();
        if (args.length == 2 && args[0].equalsIgnoreCase("tree")) return java.util.List.of("debug").stream()
                .filter(s -> s.startsWith(args[1].toLowerCase(java.util.Locale.ROOT))).toList();
        return java.util.List.of();
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("mining")) {
            if (!sender.hasPermission("reapwright.admin")) sender.sendMessage("You do not have permission.");
            else if (args.length == 2 && args[1].equalsIgnoreCase("status")) miningBonusLoot.showOriginStatus(sender);
            else if (args.length == 2 && args[1].equalsIgnoreCase("inspect")) {
                if (sender instanceof Player player) miningBonusLoot.inspectOrigin(player);
                else sender.sendMessage("Mining inspect requires an in-game player.");
            } else sender.sendMessage("Usage: /" + label + " mining status | mining inspect");
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("recipes")) {
            if (sender.hasPermission(Hearthkeeper.PERMISSION)) hearthkeeper.showRecipes(sender);
            else sender.sendMessage("You do not have permission.");
            return true;
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("bypass")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("This command requires an in-game player.");
            } else if (treeFeller != null) {
                treeFeller.acknowledgeAxeBreak(player, args[2]);
            }
            return true;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("tree")
                && args[1].equalsIgnoreCase("debug")) {
            if (!sender.hasPermission("reapwright.admin")) {
                sender.sendMessage("You do not have permission."); return true;
            }
            if (!(sender instanceof Player player)) {
                sender.sendMessage("This command requires an in-game player."); return true;
            }
            if (!getTreeFellerConfig().getBoolean("tree-feller.enabled", false)) {
                sender.sendMessage("Tree Feller inspection is disabled in " + TreeFellerConfigFiles.FILE_NAME + "."); return true;
            }
            Block target = player.getTargetBlockExact(12);
            if (target == null) {
                player.sendMessage(ReapwrightChat.PREFIX + "§r Look directly at a tree trunk within 12 blocks."); return true;
            }
            treeFeller.debug(player, target);
            return true;
        }
        if (args.length != 1 || !args[0].equalsIgnoreCase("reload")) {
            sender.sendMessage("Usage: /" + label + " recipes | reload | tree debug | mining status | mining inspect");
            return true;
        }
        if (!sender.hasPermission("reapwright.admin")) {
            sender.sendMessage("You do not have permission.");
            return true;
        }
        List<String> failures = new ArrayList<>();
        if (!loadSettings()) failures.add("config.yml / " + TreeFellerConfigFiles.FILE_NAME);
        if (!miningBonusLoot.reload()) failures.add("config-mining.yml");
        treeFeller.logStatus();
        if (!hearthkeeper.reload()) failures.add("config-hearthkeeper.yml");
        if (failures.isEmpty()) sender.sendMessage("Reapwright configuration reloaded.");
        else sender.sendMessage("Reload incomplete. Previous settings remain active for the failed modules. Check "
                + String.join(", ", failures) + " and the server log.");
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
        // After replanting, Paper can ray-trace the same click onto the next crop with block use denied.
        // Respect both vetoes silently. A denied event alone does not mean the harvest failed.
        if (event.useInteractedBlock() == Event.Result.DENY || event.useItemInHand() == Event.Result.DENY) return;
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        Block block = event.getClickedBlock();
        if (block == null || !enabledCrops.contains(block.getType())) return;
        PlayerInventory inventory = player.getInventory();
        ItemStack hoe = inventory.getItemInMainHand();
        if (!allowedTools.contains(hoe.getType())) return;
        if (!player.hasPermission("reapwright.use")) {
            player.sendActionBar(Component.text("You do not have permission to harvest with a hoe."));
            return;
        }
        if (!(block.getBlockData() instanceof Ageable crop)) return;
        if (crop.getAge() < crop.getMaximumAge()) {
            player.sendActionBar(Component.text("This crop is still growing."));
            return;
        }

        // Select a square independently of the player's facing direction.
        // For even widths, evaluate all possible offsets containing the clicked crop
        // and choose the square with the most mature, connected crops of the same type.
        // The clicked crop is always the first harvested.
        Material cropType = block.getType();
        List<Block> candidates = harvestWidth == 1 ? List.of(block) : selectConnectedArea(block, harvestWidth);
        int harvested = 0;
        String firstDenial = null;
        for (Block candidate : candidates) {
            ItemStack currentHoe = inventory.getItemInMainHand();
            if (!allowedTools.contains(currentHoe.getType())) break;
            if (!candidate.getWorld().isChunkLoaded(candidate.getX() >> 4, candidate.getZ() >> 4)) continue;
            if (candidate.getType() != cropType || !(candidate.getBlockData() instanceof Ageable candidateAge)
                    || candidateAge.getAge() < candidateAge.getMaximumAge()) continue;
            String denial = cropProtection.cropDenial(player, candidate);
            if (denial == null) denial = tryHarvest(player, inventory, currentHoe, candidate, candidateAge);
            if (denial != null) {
                if (firstDenial == null) firstDenial = denial;
                continue;
            }
            harvested++;
            if (harvestParticles) candidate.getWorld().spawnParticle(
                    org.bukkit.Particle.HAPPY_VILLAGER,
                    candidate.getLocation().add(0.5, 0.55, 0.5), 5, 0.22, 0.18, 0.22, 0);
        }
        if (harvested > 0) {
            event.setCancelled(true);
            if (harvestSound) player.playSound(block.getLocation(),
                    org.bukkit.Sound.ITEM_CROP_PLANT, 0.65f, 1.15f);
        } else if (firstDenial != null) {
            player.sendActionBar(Component.text(firstDenial));
        }
    }

    private List<Block> selectConnectedArea(Block origin, int size) {
        Material type = origin.getType();
        return CropArea.select(size, (x, z) -> {
            int worldX = origin.getX() + x, worldZ = origin.getZ() + z;
            if (!origin.getWorld().isChunkLoaded(worldX >> 4, worldZ >> 4)) return false;
            Block block = origin.getRelative(x, 0, z);
            return block.getType() == type && block.getBlockData() instanceof Ageable age
                    && age.getAge() == age.getMaximumAge();
        }).stream().map(cell -> origin.getRelative(cell.x(), 0, cell.z())).toList();
    }

    /** Returns a reason for the player if the crop was left untouched. */
    String tryHarvest(Player player, PlayerInventory inventory, ItemStack hoe, Block block, Ageable crop) {
        Material replantItem = switch (block.getType()) {
            case WHEAT -> Material.WHEAT_SEEDS;
            case CARROTS -> Material.CARROT;
            case POTATOES -> Material.POTATO;
            case BEETROOTS -> Material.BEETROOT_SEEDS;
            case NETHER_WART -> Material.NETHER_WART;
            default -> null;
        };
        if (replantItem == null) return "Reapwright cannot replant this crop.";

        // Query the server's native block loot logic with the actual enchanted hoe.
        Collection<ItemStack> rawDrops = block.getDrops(hoe, player);
        List<ItemStack> drops = new ArrayList<>();
        for (ItemStack drop : rawDrops) drops.add(drop.clone());

        // Vanilla Fortune boosts seeds for wheat and beetroot, not the edible crop.
        // Add 0..Fortune-level extra produce, preserving native seed drops.
        if (getConfig().getBoolean("fortune-boost-produce", true)) {
            Material produce = switch (block.getType()) {
                case WHEAT -> Material.WHEAT;
                case BEETROOTS -> Material.BEETROOT;
                default -> null;
            };
            int fortune = hoe.getEnchantmentLevel(Enchantment.FORTUNE);
            if (produce != null && fortune > 0) {
                int bonus = ThreadLocalRandom.current().nextInt(fortune + 1);
                if (bonus > 0) drops.add(new ItemStack(produce, bonus));
            }
        }

        // Let other harvest listeners veto this cell or adjust its drops before we pay or mutate.
        PlayerHarvestBlockEvent harvest = new PlayerHarvestBlockEvent(player, block, EquipmentSlot.HAND, drops);
        if (!harvest.callEvent()) return "Another plugin blocked harvesting this crop.";
        String denial = cropProtection.cropDenial(player, block);
        if (denial != null) return denial;
        if (!(block.getBlockData() instanceof Ageable now) || !now.equals(crop)
                || !inventory.getItemInMainHand().isSimilar(hoe)) return "The crop or your hoe changed. Try again.";
        drops = new ArrayList<>(harvest.getItemsHarvested());
        drops.removeIf(drop -> drop == null || drop.isEmpty());
        if (!takeOne(drops, replantItem) && (!getConfig().getBoolean("use-inventory-for-replanting", true)
                || !PlantingItems.takeFromStorage(inventory, replantItem, 1))) {
            return "There was nothing available to replant this crop.";
        }
        org.bukkit.block.BlockState original = block.getState();
        Ageable replanted = (Ageable) crop.clone();
        replanted.setAge(0);
        block.setBlockData(replanted, true);
        cropProtection.recordCrop(player, original, block);
        boolean insert = getConfig().getBoolean("insert-drops-into-inventory", true);
        for (ItemStack drop : drops) {
            if (insert) {
                Map<Integer, ItemStack> overflow = inventory.addItem(drop);
                for (ItemStack extra : overflow.values())
                    block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), extra);
            } else {
                block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), drop);
            }
        }
        if (getConfig().getBoolean("consume-durability", true) && player.getGameMode() != GameMode.CREATIVE)
            player.damageItemStack(EquipmentSlot.HAND, 1);
        return null;
    }


    private boolean takeOne(List<ItemStack> drops, Material material) {
        for (int i = 0; i < drops.size(); i++) {
            ItemStack stack = drops.get(i);
            if (PlantingItems.usable(stack, material)) {
                if (stack.getAmount() == 1) drops.remove(i);
                else stack.setAmount(stack.getAmount() - 1);
                return true;
            }
        }
        return false;
    }
}
