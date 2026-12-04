# Tree Feller 1.4.26-dev — partial trunk safety fix

- Added `GroundedCompletenessGuard`, an independent read-only pre-harvest check for unplanned lower same-species log columns. This addresses the failure mode where a connected upper canopy is harvested while lower Dark Oak trunks remain.
- The guard rejects suspect structures **before** any automated block removal, with the coordinate and count of unplanned lower columns. It deliberately prefers occasional false rejections over damage to nearby trees or player builds.
- Keeps the connected-tree planner and saved 2×2 sapling anchor logic from 1.4.25-dev.
- Clarifies `INSUFFICIENT_CANOPY_OR_PREVIOUSLY_HARVESTED` diagnostics for detached remnants after an earlier partial fell; it does not make these remnants eligible for automated removal.
- Adds `tree-feller.detection.grounded-completeness` bounds. No chunk force-loading or asynchronous world access.

## Not addressed
This is a **safety hotfix**, not a complete solution to all irregular/connected tree geometry. It does not automatically infer ownership across missing log connections, and it may reject adjacent same-species trees. CoreProtect, WorldGuard and bees remain intentionally unsupported for destructive felling.

## Testing
Test on a disposable world before production: ordinary Dark Oak 2×2, adjacent Dark Oak 2×2, widened upper trunk, and a pre-existing partially cut tree. Verify that an ambiguous scan does not remove any additional blocks. Java 25 / Paper 26.3 build and runtime validation are still required.
