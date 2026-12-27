package com.iruixos.reapwright;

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
        // Read each position once. A negative mark is a barrier, a positive mark identifies a search.
        int[] marks = new int[extent * extent];
        for (int x = 0; x < extent; x++) {
            for (int z = 0; z < extent; z++) {
                if (!mature.test(first + x, first + z)) marks[x * extent + z] = -1;
            }
        }
        int origin = -first * extent - first;
        if (marks[origin] < 0) return List.of();

        // An 8x8 harvest compares 64 overlapping squares. Reuse the queue and retain just the winner.
        int[] queue = new int[size * size];
        int[] best = new int[queue.length];
        int bestSize = 0, bestDistance = Integer.MAX_VALUE, search = 0;
        for (int x = first; x <= last; x++) {
            for (int z = first; z <= last; z++) {
                int count = connected(marks, extent, origin, x - first, z - first, size, ++search, queue);
                int centerX = 2 * x + size - 1, centerZ = 2 * z + size - 1;
                int distance = centerX * centerX + centerZ * centerZ;
                if (count > bestSize || (count == bestSize && distance < bestDistance)) {
                    int[] swap = best;
                    best = queue;
                    queue = swap;
                    bestSize = count;
                    bestDistance = distance;
                }
            }
        }
        List<Cell> result = new ArrayList<>(bestSize);
        for (int i = 0; i < bestSize; i++) {
            result.add(new Cell(best[i] / extent + first, best[i] % extent + first));
        }
        return result;
    }

    private static int connected(int[] marks, int extent, int origin, int minX, int minZ, int size,
                                 int search, int[] queue) {
        queue[0] = origin;
        marks[origin] = search;
        int count = 1;
        for (int head = 0; head < count; head++) {
            int x = queue[head] / extent, z = queue[head] % extent;
            for (int i = 0; i < DX.length; i++) {
                int nx = x + DX[i], nz = z + DZ[i];
                if (nx < minX || nz < minZ || nx >= minX + size || nz >= minZ + size) continue;
                int index = nx * extent + nz;
                if (marks[index] < 0 || marks[index] == search) continue;
                marks[index] = search;
                queue[count++] = index;
            }
        }
        return count;
    }
}
