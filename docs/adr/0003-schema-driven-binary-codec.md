# Schema-Driven Binary Codec

Persisted values use a custom schema-driven binary codec with stable class and field IDs and per-record schema versions. Java native serialization is rejected because it cannot provide the required schema evolution, deterministic audit format, JPMS compatibility, or long-term historical readability.
