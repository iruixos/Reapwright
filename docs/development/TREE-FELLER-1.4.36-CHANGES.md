# Reapwright 1.4.36-dev — touching-canopy isolation

- Domino remains opt-in. Its disabled state does not, by itself, determine the original tree's log/leaf ownership.
- SingleTreeScope now detects competing grounded trunk columns for ordinary single-stem vanilla log types, not only 2x2 species. The selected tree is bounded against other discovered grounded trunks.
- LeafPlanner conservatively excludes natural leaves which retain an orthogonal leaf-path connection to any surviving log (within the six-step vanilla leaf-support range). Those leaves may stay behind and are allowed to decay naturally, rather than being harvested from a neighbouring tree.
- No new configuration settings. No changes to the optional Domino queue.
- Safety caveat: highly intertwined trees may remain partially leafed; the recovery algorithms are still experimental. This revision was source-inspected and ZIP-validated, not compiled against Paper 26.3/Java 25 or tested in-game.
