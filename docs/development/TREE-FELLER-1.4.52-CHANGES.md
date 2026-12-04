# Reapwright 1.4.52-dev — Mangrove disconnected branch refinement

- Relaxed an over-strict canopy log-island condition: branch groups no longer need to touch previously selected leaves directly.
- Small Mangrove log groups must lie within three blocks (Chebyshev distance) of the selected natural canopy, be embedded in at least three surrounding natural Mangrove leaves, and remain within ten blocks (Euclidean distance) of selected logs.
- Existing competing grounded-trunk ownership checks, maximum eight logs per island, 32 additional logs total, and tree scan bounds remain in place.
- Existing foliage refresh, vines, moss carpets, Nether fungi, sapling replanting, and customized loot tables are unchanged.

## Limitations

This is a more permissive geometric ownership heuristic, not proof of natural-tree provenance. Closely overlapping Mangroves could still be ambiguous. Test against multiple adjacent trees in a disposable world before production use. Full Java 25 / Paper 26.3 Maven compilation and runtime verification are outstanding.
