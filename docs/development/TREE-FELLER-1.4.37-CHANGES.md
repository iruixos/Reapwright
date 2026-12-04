# Reapwright 1.4.37-dev — Config and foliage update

- Reduced the new-install Tree Feller configuration to gameplay controls, Domino, and compact Overworld/Nether bonus loot tables. Detection and performance limits remain bounded internally, with legacy paths retaining Java defaults.
- Replaced the blanket competing-log foliage veto with a nearest-log comparison. Small-distance ties prefer the geometrically closer selected log; ambiguous distant leaves remain preserved. The single-tree log boundary is unchanged.
- Added independent bonus-loot percentage rolls once per successfully completed tree for eligible tools; all rewards use compact inline YAML and invalid entries are skipped with a warning.
- Domino remains disabled by default. Existing detailed configs are not rewritten on reload. Existing settings in old configs may continue influencing legacy detection paths.

## Limitations

- Java 25/Paper runtime testing is still required. Only syntax/archive/config checks were possible here.
- Existing WorldGuard/CoreProtect and bee-nest restrictions remain unchanged.
- A new install requires only `tree-feller.enabled: true` to opt into this development feature. The legacy experimental-harvesting.enabled toggle is retired; internal detection settings still use Java defaults or existing legacy overrides.
- Bonus rewards do not fire for an incomplete harvest or partially failed attachment/snow removal.
- This is not a migration of previously generated configs: admins may replace the older Tree Feller section after backing up custom settings.
