# Reapwright 1.4.32-dev — vanilla canopy completeness

Based on the 1.4.31-dev single-tree scope. This is a targeted, clean-room improvement informed by Earthcomputer's published Big Oak growth description, Minecraft's tree-generation terminology, and the public Thizzy'z Tree Feller configuration. No external implementation code was reused.

## Changes
- The LeafPlanner optionally traverses diagonally adjacent nonpersistent leaves on Oak, Azalea and Cherry trees. Each leaf still requires selected-tree log support within the existing configured harvesting reach and is excluded when competing log support is found.
- The TreeInspector canopy recovery can recognize an isolated Oak log in a plausible ascending branch direction with five nearby Oak leaves (previously seven), provided there are no nearby foreign logs and the candidate remains within the single-tree boundary.
- Existing single-tree scope, protection restrictions, log and leaf budgets, replanting, and the other vanilla profiles are unchanged.
- `tree-feller.experimental-harvesting.leaves.diagonal-canopy-connections: true` controls the new traversal.

## Deliberate limitations
- This does not reconstruct Minecraft's original tree generator or prove foliage ownership. No extra forest-wide connected-tree expansion has been introduced.
- WorldGuard/CoreProtect integrations, bee nests, and complete attachment handling remain unfinished; experimental safeguards remain.
- Not compiled or runtime-tested against Paper 26.3 and Java 25 here. Test in a disposable world.
- Recommended tests: solitary large Oak with sloping branches; Azalea beside Dark Oak; two touching Oak canopies; and normal Dark Oak as a regression check.
