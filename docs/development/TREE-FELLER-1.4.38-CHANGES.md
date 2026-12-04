# Reapwright 1.4.38-dev — Delayed orphan-leaf cleanup

- Added `OrphanLeafCleanup.java`, event-driven with first pass approximately 3s after a fully successful tree fell, second 5s after the first pass completes, and 10s cooldown for overlapping regions.
- Checks non-persistent leaves within the felled tree canopy and four-block margin, **only in loaded chunks**; performs six-step face-adjacent surviving-log support checks.
- Unsupported leaves have their distance set to 7 and are left to vanilla random ticks to decay. Persistent leaves are never modified.
- Avoids forced block deletion; scans in 1,000-block batches per tick, max 160,000-block area and 12 queued regions.
- Reuses an active cleanup job for overlapping areas; new harvests during active cleanup/cooldown queue another two-pass cycle instead of losing the request.
- Config: `tree-feller.orphan-leaf-cleanup: true`. Timing and limits remain internal.
- Does not sweep all loaded chunks or offer a manual cleanup command in this revision.

**Validation:** source was packaged and YAML checked; full Java 25/Paper 26.3 compilation and in-game decay behaviour remain unverified.
