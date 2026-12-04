package com.iruixos.reapwright.mining;

import org.bukkit.Material;
import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.*;

public class MiningHistoryTest {
    private final UUID world = UUID.fromString("fa518192-84d8-4891-82ab-eccad611fe38");
    private final MiningHistory.Area area = MiningHistory.Area.at(world, -15, -1, 16);
    private final Material ore = Material.DEEPSLATE_DIAMOND_ORE;

    @Test public void untouchedLegacyBlockRequiresBothCompletedCoverageAndTrust() {
        for (var coverage : MiningHistory.Coverage.values()) {
            var history = new MiningHistory(area, coverage);
            assertEquals(MiningOrigin.UNKNOWN, history.resolve(-15, -32, -1, ore, false));
            assertEquals(coverage == MiningHistory.Coverage.COMPLETE ? MiningOrigin.PRESUMED_NATURAL : MiningOrigin.UNKNOWN,
                    history.resolve(-15, -32, -1, ore, true));
        }
    }

    @Test public void considerLatestWorldChangeRegardlessOfActorAndRejectMaterialMismatch() {
        var history = new MiningHistory(area, MiningHistory.Coverage.COMPLETE);
        history.record(-15, -32, -1, 12, 1, "Builder", ore, false);
        history.record(-15, -32, -1, 10, 0, "OtherMiner", ore, false);
        history.record(-15, -32, -1, 15, 2, "Viewer", ore, false);
        assertEquals(MiningOrigin.PLACED, history.resolve(-15, -32, -1, ore, false));
        assertEquals(MiningOrigin.DISTURBED, history.resolve(-15, -32, -1, Material.STONE, true));
        history.record(-15, -32, -1, 13, 0, "OtherMiner", ore, false);
        assertEquals(MiningOrigin.DISTURBED, history.resolve(-15, -32, -1, ore, true));
        assertEquals(MiningOrigin.PRESUMED_NATURAL, history.resolve(-15, -31, -1, ore, true));
    }

    @Test public void rejectConflictingRowsInOneTimestampInEitherOrder() {
        for (boolean reverse : new boolean[]{false, true}) {
            var history = new MiningHistory(area, MiningHistory.Coverage.COMPLETE);
            history.record(-15, 30, -1, 20, reverse ? 0 : 1, "Other", ore, false);
            history.record(-15, 30, -1, 20, reverse ? 1 : 0, "Builder", ore, false);
            history.record(-15, 30, -1, 20, 1, "Builder", ore, false);
            assertEquals(MiningOrigin.UNKNOWN, history.resolve(-15, 30, -1, ore, true));
        }
    }

    @Test public void generatorOrRollbackCannotGrantAGeneratedOrigin() {
        var history = new MiningHistory(area, MiningHistory.Coverage.COMPLETE);
        history.record(-15, -5, -1, 12, 1, "#water", Material.WATER, false);
        history.record(-14, -5, -1, 12, 0, "Miner", ore, true);
        history.record(-13, -5, -1, 12, 1, "Builder", ore, true);
        history.record(-12, -5, -1, 12, 1, "Builder", null, false);
        assertEquals(MiningOrigin.DISTURBED, history.resolve(-15, -5, -1, Material.STONE, true));
        assertEquals(MiningOrigin.UNKNOWN, history.resolve(-14, -5, -1, ore, true));
        assertEquals(MiningOrigin.UNKNOWN, history.resolve(-13, -5, -1, ore, true));
        assertEquals(MiningOrigin.DISTURBED, history.resolve(-12, -5, -1, ore, true));
    }

    @Test public void unpairedPistonSourceInNeighbouringChunkWithholdsOnlyAdjacentCells() {
        for (Material source : new Material[]{ore, null}) {
            var history = new MiningHistory(area, MiningHistory.Coverage.COMPLETE);
            history.record(-17, -31, -6, 12, 0, "#piston", source, false);
            assertEquals(MiningOrigin.UNKNOWN, history.resolve(-16, -31, -6, ore, true));
            assertEquals(MiningOrigin.PRESUMED_NATURAL, history.resolve(-15, -31, -6, ore, true));
            assertEquals(MiningOrigin.PRESUMED_NATURAL, history.resolve(-16, -30, -6, ore, true));
        }
    }

    @Test public void coordinatesRoundDownAcrossChunkAndSubdivisionBoundaries() {
        var left = MiningHistory.Area.at(world, -1, -17, 8);
        assertEquals(-8, left.x());
        assertEquals(-24, left.z());
        assertTrue(left.contains(-8, -17));
        assertFalse(left.contains(0, -17));
        assertFalse(left.contains(-1, -16));
    }
}
