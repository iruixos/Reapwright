package com.iruixos.reapwright.hearthkeeper;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Campfire;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.List;

import static org.bukkit.persistence.PersistentDataType.*;

/** Contents live on the campfire. Its chunk holds only the addresses of simmering pots. */
final class PotStorage {
    private final NamespacedKey pot, ingredients, name, bowl, seconds, servings, simmering;

    PotStorage(Plugin plugin) {
        pot = new NamespacedKey(plugin, "hearth_pot");
        ingredients = new NamespacedKey(plugin, "ingredients");
        name = new NamespacedKey(plugin, "name");
        bowl = new NamespacedKey(plugin, "bowl_item");
        seconds = new NamespacedKey(plugin, "seconds");
        servings = new NamespacedKey(plugin, "servings");
        simmering = new NamespacedKey(plugin, "simmering_hearths");
    }

    boolean occupied(Campfire fire) { return fire.getPersistentDataContainer().has(pot, TAG_CONTAINER); }

    CookingPot read(Campfire fire) {
        var root = fire.getPersistentDataContainer();
        if (!root.has(pot)) return null;
        try {
            var data = root.get(pot, TAG_CONTAINER);
            if (data == null) return CookingPot.Damaged.INSTANCE;
            if (data.has(ingredients)) {
                List<String> items = data.get(ingredients, LIST.strings());
                if (items == null || items.size() > 256 || data.has(bowl)) return CookingPot.Damaged.INSTANCE;
                List<Material> raw = items.stream().map(Material::valueOf).toList();
                if (raw.stream().anyMatch(type -> type.isAir() || !type.isItem() || type == Material.BOWL))
                    return CookingPot.Damaged.INSTANCE;
                return new CookingPot.Ingredients(raw);
            }
            String meal = data.get(bowl, STRING);
            if (meal == null) return CookingPot.Damaged.INSTANCE;
            return new CookingPot.Batch(data.get(name, STRING), Material.valueOf(meal),
                    data.getOrDefault(seconds, INTEGER, -1), data.getOrDefault(servings, INTEGER, 0));
        } catch (IllegalArgumentException | ClassCastException malformed) {
            return CookingPot.Damaged.INSTANCE;
        }
    }

    boolean write(Campfire fire, CookingPot value) {
        if (value instanceof CookingPot.Damaged) return false;
        PersistentDataContainer root = fire.getPersistentDataContainer();
        if (value == null) {
            root.remove(pot);
        } else {
            PersistentDataContainer data = root.getAdapterContext().newPersistentDataContainer();
            if (value instanceof CookingPot.Ingredients raw) {
                data.set(ingredients, LIST.strings(), raw.items().stream().map(Material::name).toList());
            } else if (value instanceof CookingPot.Batch batch) {
                data.set(name, STRING, batch.name());
                data.set(bowl, STRING, batch.bowlItem().name());
                data.set(seconds, INTEGER, batch.seconds());
                data.set(servings, INTEGER, batch.servings());
            }
            root.set(pot, TAG_CONTAINER, data);
        }
        return fire.update(false, false);
    }

    int[] positions(Chunk chunk) {
        return chunk.getPersistentDataContainer().getOrDefault(simmering, INTEGER_ARRAY, new int[0]);
    }

    boolean indexed(Chunk chunk) { return chunk.getPersistentDataContainer().has(simmering, INTEGER_ARRAY); }

    void positions(Chunk chunk, int[] positions) {
        if (positions.length == 0) chunk.getPersistentDataContainer().remove(simmering);
        else chunk.getPersistentDataContainer().set(simmering, INTEGER_ARRAY, positions);
    }

    void track(Block fire) {
        Chunk chunk = fire.getChunk();
        int pos = (fire.getY() << 8) | ((fire.getZ() & 15) << 4) | (fire.getX() & 15);
        int[] old = positions(chunk);
        for (int entry : old) if (entry == pos) return;
        int[] updated = Arrays.copyOf(old, old.length + 1);
        updated[old.length] = pos;
        positions(chunk, updated);
    }

    static Block fireAt(Chunk chunk, int pos) {
        return chunk.getBlock(pos & 15, pos >> 8, (pos >>> 4) & 15);
    }
}
