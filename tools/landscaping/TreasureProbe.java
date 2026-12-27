package com.iruixos.reapwright.check;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.loot.LootTables;
import org.bukkit.map.MapCursor;
import org.bukkit.potion.PotionType;

final class TreasureProbe {
    static String config(String enabled, int baseChance, int enchantChance) {
        int start = enabled.indexOf("\ndrops:\n"), end = enabled.indexOf("\nworld-drops:", start);
        return enabled.substring(0, start) + """

                drops:
                  overworld:
                    DIRT:
                      sticks: {item: STICK, chance: 100, min: 3, max: 3}
                      shards: {item: PRISMARINE_SHARD, chance: %1$d, min: 2, max: 3}
                      archer: {item: ARCHER_POTTERY_SHERD, chance: %1$d, min: 1, max: 1}
                      miner: {item: MINER_POTTERY_SHERD, chance: 100, min: 1, max: 1}
                      trident: {item: TRIDENT, variant: trident, enchant-chance: %2$d, chance: %1$d, min: 1, max: 1}
                      horn: {item: GOAT_HORN, variant: goat-horn, chance: %1$d, min: 1, max: 1}
                      water: {item: POTION, variant: potion, potion-type: water, chance: %1$d, min: 1, max: 1}
                      breathing: {item: POTION, variant: potion, potion-type: water_breathing, chance: %1$d, min: 1, max: 1}
                      vision: {item: POTION, variant: potion, potion-type: night_vision, chance: %1$d, min: 1, max: 1}
                      weakness: {item: SPLASH_POTION, variant: potion, potion-type: weakness, chance: %1$d, min: 1, max: 1}
                      fisher: {item: BUNDLE, variant: fisher-bundle, chance: %1$d, min: 1, max: 1}
                      chart: {item: BUNDLE, variant: cartographer-bundle, chance: %1$d, min: 1, max: 1}
                """.formatted(baseChance, enchantChance) + enabled.substring(end);
    }

    static void seedChest(Block block) {
        block.setType(Material.CHEST);
        var chest = (Chest) block.getState();
        chest.setLootTable(LootTables.BURIED_TREASURE.getLootTable());
        check(chest.update(), "buried treasure loot table stored");
    }

    static String verify(List<ItemStack> delivered, Block target, boolean enchanted) {
        var totals = new EnumMap<Material, Integer>(Material.class);
        var potions = new EnumMap<PotionType, Integer>(PotionType.class);
        String horn = null;
        int fisher = 0, charts = 0;
        for (var item : delivered) {
            // Exercise Paper's item persistence, including nested items and map decorations.
            var stack = ItemStack.deserializeBytes(item.serializeAsBytes());
            totals.merge(stack.getType(), stack.getAmount(), Integer::sum);
            switch (stack.getType()) {
                case TRIDENT -> {
                    var enchants = stack.getEnchantments();
                    check(enchanted ? enchants.equals(Map.of(Enchantment.LOYALTY, 3))
                                    || enchants.equals(Map.of(Enchantment.IMPALING, 4)) : enchants.isEmpty(),
                            "unexpected trident enchantments " + enchants);
                }
                case POTION, SPLASH_POTION -> {
                    var potion = (PotionMeta) stack.getItemMeta();
                    var effect = potion.getBasePotionType();
                    check(effect != null && (stack.getType() == Material.SPLASH_POTION) == (effect == PotionType.WEAKNESS),
                            "splash weakness and drinkable water, water breathing and night vision");
                    potions.merge(effect, stack.getAmount(), Integer::sum);
                }
                case GOAT_HORN -> {
                    var instrument = stack.getData(DataComponentTypes.INSTRUMENT);
                    check(instrument != null && instrument.getDuration() > 0, "playable goat horn");
                    var name = RegistryAccess.registryAccess().getRegistry(RegistryKey.INSTRUMENT)
                            .getKeyOrThrow(instrument).value().toUpperCase(java.util.Locale.ROOT);
                    check(horn == null, "each dig yields one instrument");
                    horn = name;
                }
                case BUNDLE -> {
                    var contents = ((BundleMeta) stack.getItemMeta()).getItems();
                    var items = new EnumMap<Material, Integer>(Material.class);
                    for (var part : contents) items.merge(part.getType(), part.getAmount(), Integer::sum);
                    if (items.containsKey(Material.FILLED_MAP)) {
                        check(items.equals(Map.of(Material.FILLED_MAP, 1, Material.COMPASS, 1, Material.BREAD, 1)),
                                "cartographer contents " + items);
                        check(target != null, "unexpected chart without a known treasure target");
                        var map = contents.stream().filter(i -> i.getType() == Material.FILLED_MAP).findFirst().orElseThrow();
                        var view = ((MapMeta) map.getItemMeta()).getMapView();
                        check(view != null && target.getWorld().equals(view.getWorld()), "map belongs to target world");
                        int radius = 64 << view.getScale().getValue();
                        check(Math.abs(view.getCenterX() - target.getX()) < radius &&
                                Math.abs(view.getCenterZ() - target.getZ()) < radius, "treasure fits on map");
                        var markers = map.getData(DataComponentTypes.MAP_DECORATIONS);
                        check(markers != null && markers.decorations().values().stream().anyMatch(
                                m -> m.type() == MapCursor.Type.RED_X && (int) Math.floor(m.x()) == target.getX()
                                    && (int) Math.floor(m.z()) == target.getZ()), "persistent red X at actual chest");
                        charts += stack.getAmount();
                    } else {
                        check(items.equals(Map.of(Material.BREAD, 1, Material.NAUTILUS_SHELL, 1,
                                Material.STICK, 3, Material.STRING, 2)), "fisher contents " + items);
                        fisher += stack.getAmount();
                    }
                }
                default -> { }
            }
        }
        for (Material type : List.of(Material.ARCHER_POTTERY_SHERD, Material.MINER_POTTERY_SHERD,
                Material.TRIDENT, Material.GOAT_HORN, Material.SPLASH_POTION))
            check(totals.getOrDefault(type, 0) == 1, "expected one " + type + ": " + totals);
        check(totals.getOrDefault(Material.STICK, 0) == 3, "configured three-stick payout");
        int shards = totals.getOrDefault(Material.PRISMARINE_SHARD, 0);
        check(shards >= 2 && shards <= 3, "shard payout stays in the configured inclusive range");
        check(potions.equals(Map.of(PotionType.WATER, 1, PotionType.WATER_BREATHING, 1,
                PotionType.NIGHT_VISION, 1, PotionType.WEAKNESS, 1)), "potion types and quantities " + potions);
        check(charts == (target == null ? 0 : 1) && fisher == (target == null ? 2 : 1),
                "expected bundle variants: fisher=" + fisher + ", charts=" + charts);
        return horn;
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
