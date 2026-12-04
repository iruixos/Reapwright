# Reapwright 1.4.51-dev — Mangrove canopy log-island reconciliation

- Compared the publicly available Thizzy’z Tree Feller detection implementation: it finds connected trunk materials and searches nearby foliage; it uses broad Mangrove leaf ranges and root-assisted trunk discovery. Reapwright retains its independent, bounded single-tree ownership model.
- Added a pre-harvest reconciliation pass for small disconnected Mangrove log islands embedded in natural foliage.
- Removed the circular requirement for three already-selected leaves around every island: candidates use the original natural leaf envelope plus contact with the selected canopy.
- Restricted candidate islands to at most eight logs, at most 32 new logs overall, within the existing tree bounds, and sufficiently near the selected trunk graph.
- Preserved competing grounded-trunk boundaries, excluded grounded log columns, and refreshed foliage after accepting a branch island so associated vines/carpets can be harvested.
- No changes to bonus loot, sapling drop rates, or config settings.

## Testing and caveats

This is a conservative geometric heuristic: Minecraft does not encode tree-generation ownership in logs. Ambiguous islands remain untouched. Full Paper 26.3 / Java 25 compilation and runtime verification remain required.
