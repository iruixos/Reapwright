package com.iruixos.reapwright.mining;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.bukkit.BukkitWorld;
import com.sk89q.worldedit.event.extent.EditSessionEvent;
import com.sk89q.worldedit.extent.AbstractDelegateExtent;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.util.eventbus.Subscribe;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import org.bukkit.Bukkit;
import org.bukkit.Material;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/** Standard WorldEdit edits, including undo and redo, reach the BEFORE_CHANGE extent. */
public final class WorldEditOriginHook {
    public interface Observer {
        void begin(org.bukkit.World world, int x, int y, int z);
        void end(org.bukkit.World world, int x, int y, int z, boolean changed);
    }
    private final Set<String> types;
    private final Set<String> removedTypes;
    private final Observer observer;
    private WorldEditOriginHook(Set<String> types, Set<String> removedTypes, Observer observer) {
        this.types = types;
        this.removedTypes = removedTypes;
        this.observer = observer;
    }
    static Runnable start(BulkMiningEdits edits) {
        var types = Arrays.stream(Material.values())
                            .filter(MiningBonusLoot::tracked)
                            .map(type -> type.getKey().toString())
                            .collect(Collectors.toUnmodifiableSet());
        return observe(types, false, new Observer() {
            public void begin(org.bukkit.World w, int x, int y, int z) {
                if (!Bukkit.isPrimaryThread())
                    edits.begin(new BulkMiningEdits.Position(w, x, y, z));
            }
            public void end(org.bukkit.World w, int x, int y, int z, boolean changed) {
                var pos = new BulkMiningEdits.Position(w, x, y, z);
                try {
                    if (changed)
                        edits.record(pos);
                } finally {
                    if (!Bukkit.isPrimaryThread())
                        edits.end(pos);
                }
            }
        });
    }
    public static Runnable observe(Set<String> types, boolean removals, Observer observer) {
        return observe(types, removals ? types : Set.of(), observer);
    }
    public static Runnable observe(Set<String> types, Set<String> removedTypes, Observer observer) {
        var listener = new WorldEditOriginHook(types, removedTypes, observer);
        var bus = WorldEdit.getInstance().getEventBus();
        bus.register(listener);
        return () -> bus.unregister(listener);
    }

    @Subscribe
    public void editSession(EditSessionEvent event) {
        if (event.getStage() != EditSession.Stage.BEFORE_CHANGE
                || !(event.getWorld() instanceof BukkitWorld bukkit))
            return;
        var world = bukkit.getWorld();
        event.setExtent(new AbstractDelegateExtent(event.getExtent()) {
            @Override
            public <T extends BlockStateHolder<T>> boolean setBlock(BlockVector3 position, T value)
                    throws WorldEditException {
                if (!types.contains(value.getBlockType().id())
                        && (removedTypes.isEmpty() || !removedTypes.contains(getBlock(position).getBlockType().id())))
                    return super.setBlock(position, value);
                observer.begin(world, position.x(), position.y(), position.z());
                boolean changed = false;
                try {
                    changed = super.setBlock(position, value);
                    return changed;
                } finally {
                    observer.end(world, position.x(), position.y(), position.z(), changed);
                }
            }
        });
    }
}
