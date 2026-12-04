package com.iruixos.reapwright;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

final class CropArea {
    record Cell(int x, int z) {}
    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DZ = {-1, 0, 1, 0};

    private CropArea() {}

    static List<Cell> select(int size, BiPredicate<Integer, Integer> mature) {
        int first = size % 2 == 0 ? 1 - size : -size / 2;
        int last = size % 2 == 0 ? 0 : first;
        int extent = last - first + size;
        boolean[][] field = new boolean[extent][extent];
        for (int x = 0; x < extent; x++) {
            for (int z = 0; z < extent; z++) field[x][z] = mature.test(first + x, first + z);
        }
        List<Cell> best = List.of();
        int bestDistance = Integer.MAX_VALUE;
        for (int x = first; x <= last; x++) {
            for (int z = first; z <= last; z++) {
                List<Cell> cells = connected(field, first, x, z, size);
                int centerX = 2*x + size - 1, centerZ = 2*z + size - 1;
                int distance = centerX*centerX + centerZ*centerZ;
                if (cells.size() > best.size() || (cells.size() == best.size() && distance < bestDistance)) {
                    best = cells;
                    bestDistance = distance;
                }
            }
        }
        return best;
    }

    private static List<Cell> connected(boolean[][] field, int offset, int x, int z, int size) {
        if (!field[-offset][-offset]) return List.of();
        boolean[][] seen = new boolean[size][size];
        List<Cell> cells = new ArrayList<>();
        ArrayDeque<Cell> queue = new ArrayDeque<>();
        queue.add(new Cell(0, 0));
        seen[-x][-z] = true;
        while (!queue.isEmpty()) {
            Cell cell = queue.removeFirst();
            cells.add(cell);
            for (int i = 0; i < DX.length; i++) {
                int nx = cell.x + DX[i], nz = cell.z + DZ[i];
                if (nx < x || nz < z || nx >= x + size || nz >= z + size
                        || seen[nx-x][nz-z] || !field[nx-offset][nz-offset]) continue;
                seen[nx-x][nz-z] = true;
                queue.add(new Cell(nx, nz));
            }
        }
        return cells;
    }
}
