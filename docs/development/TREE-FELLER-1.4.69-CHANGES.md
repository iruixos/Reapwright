# Reapwright 1.4.69-dev — Quiet Tree Feller diagnostics

- Added `tree-feller.debug-messages: false` to suppress routine per-harvest counts, replant summaries, and special-block summaries in player chat.
- Hide developer-style `INCOMPLETE_HARVEST` and `INCOMPLETE_FOLIAGE_HARVEST` output unless diagnostics are explicitly enabled.
- Preserve clickable axe-break acknowledgement, axe-break and partial-harvest notices, protection/cancellation warnings, and a concise warning when an unexpected incomplete harvest occurs.
- Keep `mangrove-debug` and existing server warnings unchanged.
- No changes to harvest detection, drop tables, durability accounting, rollback, or protection logic.

Validation: syntax/config/archive checks only; full Java 25 Maven build and Paper runtime tests not available here.
