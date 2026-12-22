# Review standards

<!-- agent-maintained: recurring review findings. Wrap appends below; humans prune. -->
- **Stale queued write** when a hunk loops over an in-memory batch of persisted writes, taking the lock per item — a newer write replaces a stored item mid-batch and the older one is still sent, undoing it (first seen: PR #212)
