# Version 1 Storage Format Contract

OZimDB version 1 uses a deterministic big-endian framed format with stable database identity, explicit commit digests, durable abort boundaries, immutable checkpoints, and an atomically published manifest. Strict corruption and version rules favor auditable recovery over forgiving repair; the exact field-level contract lives in the resolved **Storage Format Contract** ticket.
