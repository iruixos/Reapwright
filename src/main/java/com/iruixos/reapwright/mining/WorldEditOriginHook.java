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
    private final BulkMiningEdits edits;
    private final Set<String> miningTypes = Arrays.stream(Material.values()).filter(MiningBonusLoot::tracked)
            .map(type -> type.getKey().toString()).collect(Collectors.toUnmodifiableSet());

    private WorldEditOriginHook(BulkMiningEdits edits) { this.edits = edits; }

    static Runnable start(BulkMiningEdits edits) {
        var listener = new WorldEditOriginHook(edits);
        var bus = WorldEdit.getInstance().getEventBus();
        bus.register(listener);
        return () -> bus.unregister(listener);
    }

    @Subscribe
    public void editSession(EditSessionEvent event) {
        if (event.getStage() != EditSession.Stage.BEFORE_CHANGE || !(event.getWorld() instanceof BukkitWorld bukkit)) return;
        var world = bukkit.getWorld();
        event.setExtent(new AbstractDelegateExtent(event.getExtent()) {
            @Override public <T extends BlockStateHolder<T>> boolean setBlock(BlockVector3 position, T value)
                    throws WorldEditException {
                if (!miningTypes.contains(value.getBlockType().id())) return super.setBlock(position, value);
                var spot = new BulkMiningEdits.Position(world, position.x(), position.y(), position.z());
                boolean worker = !Bukkit.isPrimaryThread();
                if (worker) edits.begin(spot);
                try {
                    boolean changed = super.setBlock(position, value);
                    if (changed) edits.record(spot);
                    return changed;
                } finally {
                    if (worker) edits.end(spot);
                }
            }
        });
    }
}
