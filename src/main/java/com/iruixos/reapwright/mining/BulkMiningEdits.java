package com.iruixos.reapwright.mining;

import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Collect bulk writes by section, including writes reported from a WorldEdit worker. All PDC access is on Paper's thread. */
final class BulkMiningEdits {
    private record Area(World world, int x, int z) {}
    record Position(World world, int x, int y, int z) {}
    private final Map<Area, Map<Integer, BitSet>> pending = new LinkedHashMap<>();
    private final Map<Position, Integer> inFlight = new ConcurrentHashMap<>();
    private final Plugin plugin;
    private final ChunkOrigins local;

    BulkMiningEdits(Plugin plugin, ChunkOrigins local) {
        this.plugin = plugin;
        this.local = local;
    }

    void begin(Position pos) { inFlight.merge(pos, 1, Integer::sum); }

    void end(Position pos) {
        inFlight.computeIfPresent(pos, (key, count) -> count == 1 ? null : count - 1);
    }

    boolean busy(Block b) {
        return !inFlight.isEmpty() && inFlight.containsKey(new Position(b.getWorld(), b.getX(), b.getY(), b.getZ()));
    }

    synchronized void record(Position pos) {
        Area area = new Area(pos.world(), pos.x() >> 4, pos.z() >> 4);
        int position = ((pos.y() & 15) << 8) | ((pos.z() & 15) << 4) | (pos.x() & 15);
        pending.computeIfAbsent(area, ignored -> new HashMap<>())
                .computeIfAbsent(pos.y() >> 4, ignored -> new BitSet()).set(position);
    }

    private NamespacedKey deferredKey(Area area) {
        return new NamespacedKey(plugin, "mining_deferred_edits_" + area.x() + "_" + area.z());
    }

    private synchronized Map<Integer, BitSet> take(Area area) {
        return pending.remove(area);
    }

    void beforeLocalAccess(Chunk chunk) {
        synchronized (this) {
            if (pending.isEmpty()) return;
        }
        var sections = take(new Area(chunk.getWorld(), chunk.getX(), chunk.getZ()));
        if (sections != null) sections.forEach((y, positions) -> local.bulkChanged(chunk, y, positions));
    }

    void load(Chunk chunk) {
        var area = new Area(chunk.getWorld(), chunk.getX(), chunk.getZ());
        var storage = area.world().getPersistentDataContainer();
        var key = deferredKey(area);
        int[] saved = storage.get(key, PersistentDataType.INTEGER_ARRAY);
        if (saved != null) {
            Map<Integer, BitSet> sections = new HashMap<>();
            mergeSaved(sections, saved);
            sections.forEach((y, positions) -> local.bulkChanged(chunk, y, positions));
            storage.remove(key);
        }
        beforeLocalAccess(chunk);
    }

    private static void mergeSaved(Map<Integer, BitSet> sections, int[] saved) {
        for (int value : saved) sections.computeIfAbsent(value >> 12, ignored -> new BitSet()).set(value & 4095);
    }

    void flush(World selected, int limit) {
        List<Area> batch;
        synchronized (this) {
            if (pending.isEmpty()) return;
            batch = new ArrayList<>(Math.min(pending.size(), limit));
            for (Area area : pending.keySet()) {
                if (selected == null || area.world().equals(selected)) batch.add(area);
                if (batch.size() >= limit) break;
            }
        }
        for (Area area : batch) {
            if (area.world().isChunkLoaded(area.x(), area.z())) {
                beforeLocalAccess(area.world().getChunkAt(area.x(), area.z()));
                continue;
            }
            var sections = take(area);
            if (sections == null) continue;
            // Persist edits to unloaded chunks with their own world. Never generate or force-load an edited chunk.
            var storage = area.world().getPersistentDataContainer();
            var key = deferredKey(area);
            var old = storage.get(key, PersistentDataType.INTEGER_ARRAY);
            if (old != null) mergeSaved(sections, old);
            int[] values = sections.entrySet().stream().flatMapToInt(e ->
                    e.getValue().stream().map(pos -> (e.getKey() << 12) | pos)).toArray();
            storage.set(key, PersistentDataType.INTEGER_ARRAY, values);
        }
    }
}
