# Nava 3.27 compatibility patch

Based on the owner's published Nava 3.26 APK, versionCode 47, SHA-256 `f872e6e584c92b6cb971c7dfd085c10eec9547bc164d9c1856dadb07ede21a12`. The full tracked 3.25 animation/genre source is still not available; the actual current installed APK is retained rather than rebuilding the older full source. Only compiled SongSearch classes and manifest version information change. Verification by disassembly: all non-target classes unchanged, exactly expected assembly, 1,432 to 1,433 total classes (generated helpers changed). All other ZIP data entries are identical.

The 18.5-second foreground wall-clock deadline is removed. Search waits for the full metadata response; ordinary connection/inactivity failure timeouts remain, and user cancellation disconnects the active request. Exact artist/title identity and coin accounting are unchanged. Metadata server 1.9-parallel removes the added search deadline and uses bounded parallel page workers, short-lived shared metadata cache, and in-flight coalescing; public paths, query parameters, schema, item resolution and sources remain unchanged.

Checks: full Android Kotlin compilation, synthetic identity/cleanup and accounting tests, no foreground deadline and cancellation static check, 5 offline server checks. No real media was fetched by these tests.
