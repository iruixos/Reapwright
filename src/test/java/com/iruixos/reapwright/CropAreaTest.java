package com.iruixos.reapwright;

import org.junit.Test;
import java.util.HashSet;
import java.util.Set;
import static org.junit.Assert.*;

public class CropAreaTest {
    @Test public void oddAreasAreCenteredAndReadEachCellOnce() {
        Set<CropArea.Cell> seen = new HashSet<>();
        var selected = CropArea.select(9, (x,z) -> {
            assertTrue(seen.add(new CropArea.Cell(x,z)));
            return z == 0 && x >= 0;
        });
        assertEquals(81, seen.size());
        assertEquals(5, selected.size());
        assertEquals(new CropArea.Cell(0,0), selected.getFirst());
    }

    @Test public void evenAreasAdaptAcrossTheClickedCellAndRespectBarriers() {
        Set<CropArea.Cell> known = Set.of(new CropArea.Cell(0,0),new CropArea.Cell(-1,0),
                new CropArea.Cell(-2,0),new CropArea.Cell(-3,0),new CropArea.Cell(-3,-2));
        var selected = CropArea.select(4, (x,z) -> known.contains(new CropArea.Cell(x,z)));
        assertEquals(4, selected.size());
        assertFalse(selected.contains(new CropArea.Cell(-3,-2)));
        assertTrue(CropArea.select(2,(x,z) -> x != 0).isEmpty());
    }
}
