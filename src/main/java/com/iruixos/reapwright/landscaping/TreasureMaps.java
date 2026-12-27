package com.iruixos.reapwright.landscaping;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.MapDecorations;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Chest;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.loot.LootTables;
import org.bukkit.map.MapCursor;
import org.bukkit.map.MapView;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Maps mark a real treasure chest in loaded terrain without opening it or generating chunks. */
final class TreasureMaps {
    private static final int RADIUS = 8;
    private record Area(UUID world, int chunkX, int chunkZ) {}
    private record Search(long time, Location target) {}
    private final LinkedHashMap<Area, Search> recent = new LinkedHashMap<>(16, .75f, true);

    ItemStack find(Location dig) {
        World world = dig.getWorld();
        var area = new Area(world.getUID(), dig.getBlockX() >> 4, dig.getBlockZ() >> 4);
        long now = System.nanoTime();
        var cached = recent.get(area);
        Location target = null;
        if (cached != null && now - cached.time() < TimeUnit.MINUTES.toNanos(1)) {
            target = cached.target();
            if (target == null)
                return null;
            if (!world.isChunkLoaded(target.getBlockX() >> 4, target.getBlockZ() >> 4)
                    || !(world.getBlockAt(target).getState(false) instanceof Chest chest) || !isTreasure(chest))
                target = null;
        }
        if (target == null) {
            target = search(world, area, dig);
            recent.put(area, new Search(now, target));
            if (recent.size() > 128)
                recent.pollFirstEntry();
        }
        return target == null ? null : chart(world, target);
    }

    private static Location search(World world, Area area, Location dig) {
        Location nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (int x = area.chunkX() - RADIUS; x <= area.chunkX() + RADIUS; x++) {
            for (int z = area.chunkZ() - RADIUS; z <= area.chunkZ() + RADIUS; z++) {
                if (!world.isChunkLoaded(x, z))
                    continue;
                var chunk = world.getChunkAt(x, z);
                for (var state : chunk.getTileEntities(block -> block.getType() == Material.CHEST, false)) {
                    if (state instanceof Chest chest && isTreasure(chest)) {
                        var loc = chest.getLocation();
                        double distance = loc.distanceSquared(dig);
                        if (distance < best && world.getWorldBorder().isInside(loc)) {
                            best = distance;
                            nearest = loc;
                        }
                    }
                }
            }
        }
        return nearest;
    }

    private static boolean isTreasure(Chest chest) {
        var table = chest.getLootTable();
        return table != null && LootTables.BURIED_TREASURE.getKey().equals(table.getKey()) && !chest.hasBeenFilled();
    }

    private static ItemStack chart(World world, Location target) {
        var view = Bukkit.createMap(world);
        view.setScale(MapView.Scale.CLOSE);
        view.setCenterX(target.getBlockX());
        view.setCenterZ(target.getBlockZ());
        view.setTrackingPosition(true);
        view.setUnlimitedTracking(true);
        var map = ItemStack.of(Material.FILLED_MAP);
        map.editMeta(MapMeta.class, meta -> {
            meta.setMapView(view);
            meta.itemName(Component.translatable("filled_map.buried_treasure"));
        });
        var marker = MapDecorations.decorationEntry(MapCursor.Type.RED_X, target.getBlockX(), target.getBlockZ(), 180);
        map.setData(DataComponentTypes.MAP_DECORATIONS, MapDecorations.mapDecorations(Map.of("treasure", marker)));
        return map;
    }
}
