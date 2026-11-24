# Explicit Graph Mutation and Referential Integrity

Persisting a root traverses its reachable graph, but updates and deletes remain explicit and there is no implicit POJO dirty tracking or cascade deletion. Deleting an object that is still referenced fails unless references are removed in the same transaction, preserving graph integrity with predictable user intent.
