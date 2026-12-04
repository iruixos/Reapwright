# Tree Feller 1.4.23-dev — ownership and planting diagnostics

- Clean-room implementation. Thizzy’z Tree Feller public configuration was consulted for the **behavioural distinction** between leaf detection range and leaf break range; no external source code was imported.
- Azalea can select leaves within the larger detection range only when there is no competing log within its owned-support radius. Persistent leaves are preserved.
- Replanting now reports a specific cause for unavailable sites: unsupported soil (with position/material), conflicting 2×2 anchors, uneven bases, or incomplete grounded columns.
- Pale moss is accepted as a planting substrate. The harvest can proceed when planting is unsafe or impossible.
- Existing limitations remain: no CoreProtect/WorldGuard integration or bee preservation; experimental felling disabled with either plugin installed. No claim of guaranteed canopy completeness.
- Test 2×2 dark/pale oak on pale moss, mixed-height hillsides, overlapping dark oak, and azalea foliage adjacent to other species.

## 1.4.23-dev (experimental)
- The tree inspector now supplies pre-harvest grounded trunk positions to the replanter; the latter never reconstructs a 2x2 footprint after felling.
- Added bounded, conservative canopy-log recovery for vanilla oak/azalea/cherry/acacia/dark oak/pale oak; candidate logs must have abundant natural species-matched leaves and must not touch foreign trunk species.
- Expanded the vertical scanning boundary relative to horizontal reach; avoids rejecting taller vanilla trees merely because the first log was broken near ground level.
- Fixed a scan false-positive where reaching the radius boundary counted as overflow even if no log existed beyond it.
- This does NOT implement custom trees. The known unsupported integrations (WorldGuard, CoreProtect, bee nests) remain disabled for destructive felling.
- No full Paper 26.3 / Java 25 runtime validation performed. Test in a disposable world only.


### 1.4.23-dev regression fix
Canopy recovery has a soft quota (`max-extra-logs`); a full optional recovery budget no longer invalidates the entire scan. True hard scan-limit violations continue to abort. The original 1.4.21 complete-tree detection is otherwise unchanged.

## 1.4.25-dev
See TREE-FELLER-1.4.24-CHANGES.md. Independent bounded mushroom cluster scan added; multi-tree harvest remains future work.

## Connected-tree prototype (1.4.25-dev)
Same-species connected trunk logs may be harvested as a single deduplicated cluster. Each grounded trunk has a separate replant anchor. Connected mixed log materials are not yet merged; safety plugins and bee nests remain hard stops.
