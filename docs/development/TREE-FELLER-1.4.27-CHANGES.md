# Reapwright 1.4.27-dev — connectivity-aware safety hardening

## Fixes

- `GroundedCompletenessGuard` no longer treats a nearby three-log vertical column as an automatic indication of an incomplete harvest.
- Nearby columns must have an actual **face-connected log path** to the planned tree to be considered potential missing lower trunk sections.
- Unrelated trees detected solely by proximity are counted separately and ignored, reducing false positives in dense Dark Forests.
- Added a bounded same-material connection scan (`max-connection-scan`, default 512), with reused component results to reduce repeated work.
- Failure `CONNECTED_UNPLANNED_LOWER_LOG_COLUMNS` now specifically indicates an established connection to the plan. The scanner continues to reject genuinely unplanned connected lower sections rather than risk partial harvesting.
- Unloaded adjacent chunks are not by themselves evidence that an unrelated nearby trunk is missing from the harvest plan. Existing planned-block chunk checks remain intact.

## Configuration

```yaml
tree-feller:
  detection:
    grounded-completeness:
      horizontal-margin: 2
      max-downward-scan: 64
      max-connection-scan: 512
```

`max-connection-scan` is capped at 2,048; it controls guard traversal, not the tree's log harvest maximum. This revision does not make scans unlimited.

## Safety and limitations

- Existing Creaking Heart/sensitive block, unloaded planned chunk, CoreProtect/WorldGuard, bee nest, harvest limits and 2x2 anchor checks are unchanged.
- The connection test follows face-connected logs only. Diagonally connected omitted lower trunks may require a future integrated pre-planning recovery mechanism.
- This is a targeted false-positive correction, **not** full multi-tree structural reconstruction.
- No live Paper 26.3 verification has been performed. Test ordinary Dark Oaks and connected Dark Oak groups in a disposable world first.
