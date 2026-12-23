# Review standards

<!-- agent-maintained: recurring review findings. Wrap appends below; humans prune. -->
- **Stale queued write** when a hunk loops over an in-memory batch of persisted writes, taking the lock per item — a newer write replaces a stored item mid-batch and the older one is still sent, undoing it (first seen: PR #212)
- **Replacement misses a side effect** when a hunk removes or hides a control and gives its job to another — state only the old control wrote is still read in a degraded mode (expired login, offline), so the title or item stays where it used to clear (first seen: PR #232)
