# SWMR with Snapshot Isolation

One writer serializes commits behind a fair lock with a configurable timeout, while readers pin independent snapshots and never block the writer. Write transactions use a private overlay and publish only after a durable commit record; this makes isolation boundaries explicit and avoids ambient transaction state.
