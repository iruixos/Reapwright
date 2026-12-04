# Reapwright 1.4.29-dev — complete connected logs before validation

## Root cause

The first face-connected log scan was complete only **before** diagonal branch and isolated canopy-log recovery. Later additions could connect to lower trunk columns, but those newly connected lower logs were never fully traversed. `GroundedCompletenessGuard` then correctly found them unplanned and rejected normal trees.

## Changes

- A bounded second face-component completion runs after diagonal branch recovery, **before** canopy classification.
- Another completion runs after isolated canopy-log recovery, **before** trunk anchoring and the guard.
- Newly discovered face-connected logs count against the original hard log/radius limits and must be in loaded chunks.
- If late recovered logs expand the canopy, its compatible nonpersistent foliage is recounted.
- `GroundedCompletenessGuard` remains the final safety backstop. It has **not** been bypassed.
- No changes to special block, bee, WorldGuard, or CoreProtect restrictions.

## Validation required

Compilation and live behaviour have **not** been verified on a Java 25 / Paper 26.3 runtime in this environment. Test on an expendable world with normal and interconnected Dark Oaks. If any `UNRESOLVED_CONNECTED_LOWER_COLUMNS` remains, capture `/reapwright tree debug` data before manual removal.
