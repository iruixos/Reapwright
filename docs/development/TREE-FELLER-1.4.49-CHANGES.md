# Tree Feller 1.4.49-dev — Mangrove diagonal branch detection

- Mangrove log discovery now includes face-, edge-, and corner-adjacent logs in the upper trunk/canopy. Previously only face-adjacent logs were discovered, leaving natural diagonal branches suspended.
- Diagonal traversal is disabled below the third block above the selected trunk base, limiting cross-trunk jumps near the ground.
- Existing bounded radius/log count, loaded-chunk checks, and nearby competing rooted-trunk ownership tests remain in place.
- Crimson/Warped fungus log traversal remains face-adjacent.
- No changes to sapling drops, bonus loot tables, replanting, canopy/vine/moss harvesting, or configuration.

**Limitations:** This addresses diagonally connected branches only. Branch logs separated from all selected logs by a gap will still be preserved; indiscriminate bridging across gaps could destroy adjacent Mangroves. Test dense forest boundaries before production use. The complete project has not been built with Java 25 or tested on a Paper server.
