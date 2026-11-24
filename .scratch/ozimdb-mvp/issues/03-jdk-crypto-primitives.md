# JDK Crypto Primitives

Type: research
Status: resolved
Blocked by:

## Question

Which standard Java 17 APIs and providers support CRC32C, SHA-256, and Ed25519 signing and verification across supported runtimes, and what provider-availability or compatibility constraints must the storage and integrity formats account for?

## Answer

Stock JDK 17 provides all required primitives without third-party dependencies:

- `CRC32C` is a concrete `java.util.zip` API in `java.base`, not a JCA provider service. Persist a fixed-width four-byte checksum with explicitly defined byte order and coverage.
- SHA-256 uses `MessageDigest.getInstance("SHA-256")`; persist the raw 32-byte digest.
- Ed25519 uses standard `KeyPairGenerator`, `KeyFactory`, and `Signature` APIs. Stock JDK 17 supplies it through `SunEC` in `jdk.crypto.ec`; a `java.base`-only `jlink` image does not.
- Persist algorithm identifiers and raw cryptographic values, not provider names, KeyStore types, aliases, or Java implementation classes. Ed25519 public keys are 32 raw bytes and signatures are 64 raw bytes.
- Use pure `Ed25519`, not `SHA256withEd25519`, and include a stable domain-separating prefix in the signed preimage.
- Signed-mode startup must fail explicitly when Ed25519 or `jdk.crypto.ec` is unavailable; it must never downgrade integrity mode.
- Key IDs and fingerprints must resolve to externally trusted public keys. Metadata carried inside a signed record is not itself a trust root.
- Exact canonical signed bytes, CRC coverage, fingerprint construction, and external trust configuration remain decisions for **Integrity Format and Keys**.

Research artifact: `research/jdk-crypto-primitives.md` at `ff674600842e0fcf11d14de659bf62690e360eff` on `research/jdk-crypto-primitives`.
