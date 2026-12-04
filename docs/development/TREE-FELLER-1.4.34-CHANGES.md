# Reapwright 1.4.34-dev — Jungle vine-chain harvesting

- Fix downward vine-chain traversal: every `VINE` or `PALE_HANGING_MOSS` directly attached to a selected log/leaf becomes a chain seed, not only blocks found on the `DOWN` face. This fixes long side-attached vines being left behind after a Jungle trunk is removed.
- Add a one-block, tree-supported lateral seed check for neighbouring vine columns at the canopy edge. It is not an unrestricted horizontal flood-fill.
- Retain finite vine-count and hanging-length limits, chunk-loaded checks, and single-tree harvesting scope.
- Keep original crops, drops, replanting, and other species' logic unchanged.

## Important limitations

The pass plans attachments **before** block removal; it is not an asynchronous post-harvest cleanup job. Vines without any direct or bounded attachment connection to the selected tree may remain, particularly in overlapping canopies. No source compiled or runtime-tested in this environment against Java 25/Paper 26.3. Test in a disposable world.
