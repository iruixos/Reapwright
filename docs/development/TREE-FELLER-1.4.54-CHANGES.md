# Reapwright 1.4.54-dev — Mangrove branch-endpoint detection and diagnostics

- Bases Mangrove branch-island validation on the user-supplied Minecraft 26.3 `mangrove.json` and `tall_mangrove.json` feature definitions (`upwards_branching_trunk_placer`, random-spread foliage radius 3).
- Replaces foliage-along-the-branch-path rejection with natural foliage evidence around candidate log islands and a bounded branch-endpoint geometry test.
- Stops rejecting aerial three-log vertical segments as neighbouring trunks; grounded-column detection now requires a downward path to valid terrain.
- Retains horizontal ownership veto against nearby grounded competing Mangrove trunks, bounded scan scope, 14-log candidate groups and a 40-additional-log budget.
- Adds optional `tree-feller.mangrove-debug: false` console summary for accepted/rejected clusters (size, grounded, competitor, foliage, geometry, budget).
- Leaves sapling rates, species loot, replanting, existing vine/carpet logic and other tree types unchanged.

## Testing and limitations

No full Maven build (Java 25/Paper 26.3) or live Paper test was available in the authoring environment. The worldgen JSON is a generation parameter reference, not a persistent tree-owner tag; overlapping Mangrove canopies remain geometrically ambiguous. The debug summary reports counts, not per-block coordinates. Back up the test world and use a non-production server.
