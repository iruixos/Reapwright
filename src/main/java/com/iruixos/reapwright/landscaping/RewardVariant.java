package com.iruixos.reapwright.landscaping;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.random.RandomGenerator;

import static com.iruixos.reapwright.landscaping.LandscapeConfig.Find;

/** Resolve a successful entry once, before its items are delivered or recorded. */
record RewardVariant(String kind, PotionType potion, double enchantChance) {
    private static final List<String> CALLS = List.of("PONDER", "SING", "SEEK", "FEEL", "ADMIRE", "CALL", "YEARN", "DREAM");

    Find create(Material material, int quantity, String rarity, RandomGenerator random, Location location, TreasureMaps maps) {
        ItemStack stack = ItemStack.of(material);
        String discovery = switch (kind) {
            case "potion" -> {
                stack.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(potion));
                yield potionKey(material);
            }
            case "goat-horn" -> {
                String discoveryKey = CALLS.get(random.nextInt(CALLS.size())) + "_GOAT_HORN";
                var instrument = RegistryAccess.registryAccess().getRegistry(RegistryKey.INSTRUMENT)
                        .getOrThrow(NamespacedKey.minecraft(discoveryKey.toLowerCase(Locale.ROOT)));
                stack.setData(DataComponentTypes.INSTRUMENT, instrument);
                yield discoveryKey;
            }
            case "trident" -> {
                if (random.nextDouble(100) >= enchantChance)
                    yield material.name();
                if (random.nextBoolean()) {
                    stack.addEnchantment(Enchantment.LOYALTY, 3);
                    yield "LOYALTY_III_TRIDENT";
                }
                stack.addEnchantment(Enchantment.IMPALING, 4);
                yield "IMPALING_IV_TRIDENT";
            }
            case "fisher-bundle" -> fisher(stack);
            case "cartographer-bundle" -> {
                var map = maps.find(location);
                if (map == null)
                    yield fisher(stack);
                bundle(stack, "Cartographer’s Bundle",
                        List.of(ItemStack.of(Material.BREAD), ItemStack.of(Material.COMPASS), map));
                yield "CARTOGRAPHER_BUNDLE";
            }
            default -> throw new IllegalStateException("Unknown Landscaping variant " + kind);
        };
        return new Find(material, quantity, rarity, discovery, stack);
    }

    private static String fisher(ItemStack stack) {
        bundle(stack, "Fisher’s Bundle", List.of(ItemStack.of(Material.BREAD), ItemStack.of(Material.NAUTILUS_SHELL),
                ItemStack.of(Material.STICK, 3), ItemStack.of(Material.STRING, 2)));
        return "FISHER_BUNDLE";
    }

    private static void bundle(ItemStack stack, String name, List<ItemStack> items) {
        stack.editMeta(BundleMeta.class, meta -> {
            meta.itemName(Component.text(name));
            meta.setItems(items);
        });
    }

    private String potionKey(Material material) {
        if (material == Material.POTION && potion == PotionType.WATER)
            return "WATER_BOTTLE";
        return potion.name() + "_" + material.name();
    }

    void catalogue(Material material, Set<String> discoveries) {
        switch (kind) {
            case "potion" -> discoveries.add(potionKey(material));
            case "goat-horn" -> CALLS.forEach(call -> discoveries.add(call + "_GOAT_HORN"));
            case "trident" -> {
                if (enchantChance < 100)
                    discoveries.add(material.name());
                if (enchantChance > 0) {
                    discoveries.add("LOYALTY_III_TRIDENT");
                    discoveries.add("IMPALING_IV_TRIDENT");
                }
            }
            case "fisher-bundle" -> discoveries.add("FISHER_BUNDLE");
            case "cartographer-bundle" -> {
                discoveries.add("CARTOGRAPHER_BUNDLE");
                discoveries.add("FISHER_BUNDLE");
            }
            default -> throw new IllegalStateException("Unknown Landscaping variant " + kind);
        }
    }
}
