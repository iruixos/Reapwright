package com.iruixos.reapwright.mining;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

/** Chunk data is changed on the server thread and saved along with the actual blocks. */
final class ChunkOrigins {
    private static final int SECTION_BYTES = 2048;
    private final Plugin plugin;
    private final NamespacedKey generated;
    private final Map<Integer, NamespacedKey> sections = new HashMap<>();

    ChunkOrigins(Plugin plugin) {
        this.plugin = plugin;
        this.generated = new NamespacedKey(plugin, "mining_generation_v1");
    }

    void generated(Chunk chunk) {
        chunk.getPersistentDataContainer().set(generated, PersistentDataType.BYTE, (byte) 1);
    }

    boolean observedGeneration(Chunk chunk) {
        var data = chunk.getPersistentDataContainer();
        return data.has(generated, PersistentDataType.BYTE)
                && data.getOrDefault(generated, PersistentDataType.BYTE, (byte) 0) == 1;
    }

    private NamespacedKey section(int sectionY) {
        return sections.computeIfAbsent(sectionY,
                y -> new NamespacedKey(plugin, "mining_origin_v1_" + y));
    }

    private static int index(Block block) {
        return ((block.getY() & 15) << 8) | ((block.getZ() & 15) << 4) | (block.getX() & 15);
    }

    private NamespacedKey movedMaterial(Block block) {
        return new NamespacedKey(plugin, "mining_moved_" + (block.getX() & 15) + "_" + block.getY() + "_" + (block.getZ() & 15));
    }

    /** A null result falls through to generation or historical evidence. */
    MiningOrigin read(Block block) {
        PersistentDataContainer data = block.getChunk().getPersistentDataContainer();
        NamespacedKey key = section(block.getY() >> 4);
        if (!data.has(key)) return null;
        if (!data.has(key, PersistentDataType.BYTE_ARRAY)) return MiningOrigin.UNKNOWN;
        byte[] page = data.get(key, PersistentDataType.BYTE_ARRAY);
        if (page == null || page.length != SECTION_BYTES) return MiningOrigin.UNKNOWN;
        int index = index(block);
        int value = (page[index >> 1] >> ((index & 1) * 4)) & 15;
        return switch (value) {
            case 0 -> null;
            case 1 -> MiningOrigin.PLACED;
            case 2 -> MiningOrigin.FORMED;
            case 3 -> MiningOrigin.DISTURBED;
            case 7 -> MiningOrigin.GUILD_GENERATED;
            case 5, 6 -> {
                var materialKey = movedMaterial(block);
                boolean matches = data.has(materialKey, PersistentDataType.STRING)
                        && block.getType().getKey().toString().equals(data.get(materialKey, PersistentDataType.STRING));
                yield matches ? (value == 5 ? MiningOrigin.NATURAL : MiningOrigin.PRESUMED_NATURAL) : MiningOrigin.UNKNOWN;
            }
            default -> MiningOrigin.UNKNOWN;
        };
    }

    void bulkChanged(Chunk chunk, int sectionY, BitSet cells) {
        var data = chunk.getPersistentDataContainer();
        var key = section(sectionY);
        byte[] page = writablePage(data, key);
        for (int i = cells.nextSetBit(0); i >= 0; i = cells.nextSetBit(i + 1)) {
            int shift = (i & 1) * 4;
            int previous = (page[i >> 1] >> shift) & 15;
            if (previous == 5 || previous == 6) {
                data.remove(movedMaterial(chunk.getBlock(i & 15, (sectionY << 4) | (i >> 8), (i >> 4) & 15)));
            }
            page[i >> 1] = (byte) ((page[i >> 1] & ~(15 << shift)) | (3 << shift));
        }
        data.set(key, PersistentDataType.BYTE_ARRAY, page);
    }

    private static byte[] writablePage(PersistentDataContainer data, NamespacedKey key) {
        byte[] page = data.has(key, PersistentDataType.BYTE_ARRAY) ? data.get(key, PersistentDataType.BYTE_ARRAY) : null;
        if (page != null && page.length == SECTION_BYTES) return page;
        page = new byte[SECTION_BYTES];
        if (data.has(key)) Arrays.fill(page, (byte) 0x44);
        return page;
    }

    void write(Block block, MiningOrigin origin, Material movedType) {
        int value = switch (origin) {
            case PLACED -> 1;
            case GUILD_GENERATED -> 7;
            case FORMED -> 2;
            case DISTURBED -> 3;
            case UNKNOWN -> 4;
            case NATURAL -> 5;
            case PRESUMED_NATURAL -> 6;
        };
        var data = block.getChunk().getPersistentDataContainer();
        var key = section(block.getY() >> 4);
        byte[] page = writablePage(data, key);
        int index = index(block);
        int shift = (index & 1) * 4;
        int previous = (page[index >> 1] >> shift) & 15;
        if (origin.earnsBonus) {
            data.set(movedMaterial(block), PersistentDataType.STRING, movedType.getKey().toString());
        } else if (previous == 5 || previous == 6) {
            data.remove(movedMaterial(block));
        }
        if (previous == value) return;
        page[index >> 1] = (byte) ((page[index >> 1] & ~(15 << shift)) | (value << shift));
        data.set(key, PersistentDataType.BYTE_ARRAY, page);
    }
}
