# Reapwright 1.4.63-dev — CoreProtect Maven dependency correction

- Corrected Maven coordinate to `net.coreprotect:coreprotect:24.1` (provided), as published in PlayPro’s public Maven repository.
- Reduced the runtime CoreProtect API minimum from 13 to 10: `logRemoval(String, BlockState)` and `logPlacement(String, BlockState)` were introduced in API v10.
- The runtime plugin may be newer than the API jar used for compilation.
- No changes to the tree-harvesting, WorldGuard, or auditing logic beyond the API version gate.
- Full Java 25 Maven compilation and live server validation have not been performed.
