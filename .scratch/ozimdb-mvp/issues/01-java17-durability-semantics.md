# Java 17 Durability Semantics

Type: research
Status: open
Blocked by:

## Question

What exact Java 17 and NIO guarantees and portable limitations apply to `FileChannel.force`, directory fsync, atomic move, file locks, and torn-tail detection on supported platforms, and what filesystem abstraction and test seams are required to implement the validated durability contract?
