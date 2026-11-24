# Fail-Closed Durability Profile

Strict durability uses a qualified storage profile that combines file forces, directory namespace barriers, atomic publication, and a dedicated directory lease, and it fails closed when any required capability is unsupported or has an unknown outcome. Java 17 cannot portably directory-sync Windows, so strict Windows support remains a separate decision rather than silently weakening the durability claim.
