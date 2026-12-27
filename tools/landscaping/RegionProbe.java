package com.iruixos.reapwright.check;

import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.event.extent.EditSessionEvent;
import com.sk89q.worldedit.extent.NullExtent;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import java.lang.reflect.Proxy;
import org.bukkit.Material;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion;
import org.bukkit.block.Block;

final class RegionProbe {
    static void denied(Block block, Runnable dig) {
        var world = BukkitAdapter.adapt(block.getWorld());
        var manager = WorldGuard.getInstance().getPlatform().getRegionContainer().get(world);
        var where = BlockVector3.at(block.getX(), block.getY(), block.getZ());
        var region = new ProtectedCuboidRegion("reapwright_landscaping_probe", where, where);
        region.setFlag(Flags.BLOCK_BREAK, StateFlag.State.DENY);
        manager.addRegion(region);
        try {
            dig.run();
        } finally {
            manager.removeRegion(region.getId());
        }
    }
    private interface FixtureState extends BlockStateHolder<FixtureState> {}
    static void editEvent(Block block) throws Exception {
        var event = new EditSessionEvent(
                BukkitAdapter.adapt(block.getWorld()), null, 1, EditSession.Stage.BEFORE_CHANGE);
        event.setExtent(new NullExtent() {
            @Override
            public <T extends BlockStateHolder<T>> boolean setBlock(BlockVector3 position, T next) {
                block.setType(Material.COARSE_DIRT, false);
                return true;
            }
        });
        var state = (FixtureState) Proxy.newProxyInstance(
                RegionProbe.class.getClassLoader(), new Class<?>[] {FixtureState.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getBlockType"))
                        return BlockTypes.COARSE_DIRT;
                    throw new UnsupportedOperationException(method.getName());
                });
        WorldEdit.getInstance().getEventBus().post(event);
        if (!event.getExtent().setBlock(BlockVector3.at(block.getX(), block.getY(), block.getZ()), state))
            throw new AssertionError("WorldEdit event fixture declined");
    }
    static void edit(Block block) throws Exception {
        try (var edit = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(block.getWorld()))) {
            if (!edit.setBlock(BlockVector3.at(block.getX(), block.getY(), block.getZ()),
                        BlockTypes.COARSE_DIRT.getDefaultState()))
                throw new AssertionError("test edit declined");
        }
    }
}
