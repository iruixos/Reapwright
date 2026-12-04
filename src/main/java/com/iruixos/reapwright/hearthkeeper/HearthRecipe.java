package com.iruixos.reapwright.hearthkeeper;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

record HearthRecipe(String name, Map<Material, Integer> ingredients, int seconds, int servings, Material bowlItem) {
    private static final Set<Material> BOWLS = Set.of(Material.MUSHROOM_STEW, Material.BEETROOT_SOUP, Material.RABBIT_STEW);

    static List<HearthRecipe> load(ConfigurationSection config) {
        ConfigurationSection entries = config.getConfigurationSection("recipes");
        if (entries == null || entries.getKeys(false).isEmpty()) throw new IllegalArgumentException("recipes must contain at least one recipe");
        List<HearthRecipe> result = new ArrayList<>();
        for (String id : entries.getKeys(false)) {
            ConfigurationSection row = entries.getConfigurationSection(id);
            if (row == null) throw new IllegalArgumentException("Invalid recipe " + id);
            String name = row.getString("name", "").strip();
            if (name.isEmpty() || !row.isString("name")) throw new IllegalArgumentException(id + " needs a name");
            Material bowl = Material.matchMaterial(row.getString("bowl-item", ""));
            if (bowl == null || !BOWLS.contains(bowl)) throw new IllegalArgumentException(id + " needs a bowl-item of MUSHROOM_STEW, BEETROOT_SOUP or RABBIT_STEW");
            ConfigurationSection mix = row.getConfigurationSection("ingredients");
            if (mix == null || mix.getKeys(false).isEmpty()) throw new IllegalArgumentException(id + " has no ingredients");
            Map<Material, Integer> ingredients = new LinkedHashMap<>();
            for (String key : mix.getKeys(false)) {
                Material material = Material.matchMaterial(key);
                if (material == null || material.isAir() || !material.isItem() || material == Material.BOWL)
                    throw new IllegalArgumentException("Invalid ingredient " + key + " in " + id);
                if (ingredients.put(material, number(mix, key, 64)) != null)
                    throw new IllegalArgumentException("Duplicate ingredient " + key + " in " + id);
            }
            if (ingredients.values().stream().mapToInt(Integer::intValue).sum() > 256)
                throw new IllegalArgumentException(id + " exceeds 256 ingredients per batch");
            HearthRecipe recipe = new HearthRecipe(name, Collections.unmodifiableMap(ingredients),
                    number(row, "cook-seconds", 86400), number(row, "servings", 64), bowl);
            for (HearthRecipe other : result) {
                if (other.fits(ingredients) || recipe.fits(other.ingredients))
                    throw new IllegalArgumentException("Overlapping complete recipes: " + other.name + " and " + name);
            }
            result.add(recipe);
        }
        return List.copyOf(result);
    }

    private static int number(ConfigurationSection section, String key, int max) {
        int n = section.getInt(key);
        if (!section.isInt(key) || n < 1 || n > max)
            throw new IllegalArgumentException(section.getCurrentPath() + "." + key + " must be a whole number from 1 to " + max);
        return n;
    }

    boolean fits(Map<Material, Integer> supplied) {
        return supplied.entrySet().stream().allMatch(e -> ingredients.getOrDefault(e.getKey(), 0) >= e.getValue());
    }

    Map<Material, Integer> missing(Map<Material, Integer> supplied) {
        Map<Material, Integer> remaining = new LinkedHashMap<>();
        ingredients.forEach((item, count) -> {
            int needed = count - supplied.getOrDefault(item, 0);
            if (needed > 0) remaining.put(item, needed);
        });
        return remaining;
    }

    static Map<Material, Integer> counts(List<Material> supplied) {
        Map<Material, Integer> counts = new EnumMap<>(Material.class);
        for (Material item : supplied) counts.merge(item, 1, Integer::sum);
        return counts;
    }

    static String describe(Map<Material, Integer> counts) {
        return counts.entrySet().stream().map(e -> e.getValue() + " × "
                + e.getKey().name().toLowerCase(Locale.ROOT).replace('_', ' ')).collect(Collectors.joining(", "));
    }
}
