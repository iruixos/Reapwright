# Reapwright 1.4.35-dev — Domino prototype

- New `DominoManager` with a per-player single-use harvest session and queued candidate trees.
- Off by default; maximum two additional trees per manual fell.
- Candidates are found at the original tree boundary before its blocks disappear.
- Every additional tree is processed independently through the existing single-tree harvester.
- One accepted domino tree per tick; candidate-check and queue budgets prevent runaway work.
- Duplicate trunk anchors are skipped; logout/world change invalidates the session.
- Preserve existing WorldGuard/CoreProtect and bee-nest restrictions.
- No code copied from Thizzy's Tree Feller. Its cascade model serves as a behavioural reference.

## Known limitations

- Neighbour discovery is experimental and may miss trees with touching foliage but no adjacent log candidate.
- Only `*_LOG` candidates qualify; mixed-species follow-on harvest is optional and unverified.
- No transactional rollback or runtime integration test.
- Java 25/Paper 26.3 compilation is required on a development machine.
