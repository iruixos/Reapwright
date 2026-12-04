# Reapwright 1.4.31-dev — single-tree scoping (experimental)

- Replaces unrestricted connected-tree authorization with a selected rooted-tree scope.
- Uses nearby grounded 2×2 anchors as ownership boundaries for Dark Oak/Pale Oak and giant Jungle/Spruce.
- Limits single-tree horizontal search and log count independently of the legacy connected-structures options.
- Prevents duplicate multi-tree replanting anchors in a single fell action.
- Retains hard hazards, protection gating, and unloaded-chunk checks.

**Not production-ready:** complex intertwined branches may be excluded or refused.
This is a deliberate rollback of mass-forest felling, not proof of perfect ownership.

The new default is one tree per axe action. The legacy connected-structures option is ignored by the harvester in this dev build.

## Reference methodology

Thizzy'z Tree Feller's public documentation and repository were used as a behavioural reference, especially its separate detection/harvesting parameters and default vanilla focus. No GPL source was incorporated.
