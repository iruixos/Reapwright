# Reapwright 1.4.53-dev — Mangrove branch-path reconciliation

- Uses Minecraft 26.2 regular/tall Mangrove configured-feature parameters as **reference**, not as proof of per-block provenance. Both use `upwards_branching_trunk_placer`, while tall Mangroves have longer step sequences and larger height offsets.
- Scans the existing bounded tree region once for small disconnected Mangrove-log islands (up to 10 logs each, 40 supplemental logs per tree).
- Validates candidate clusters against plausible short, rising branch routes with natural Mangrove-leaf evidence and existing competing-trunk ownership vetoes. Does not perform an unrestricted same-material flood fill.
- Re-seeds foliage from accepted logs so existing vine, propagule and moss-carpet attachment passes can collect nearby vegetation.
- No changes to other species, existing config/loot values, or Domino.

## Testing and limitations

- Test both regular and tall Mangroves, especially overlapping canopies and uneven terrain.
- Minecraft does not label logs by origin; uncertain clusters remain unharvested rather than risk neighbouring trees.
- Full Java 25/Paper server validation remains necessary.
