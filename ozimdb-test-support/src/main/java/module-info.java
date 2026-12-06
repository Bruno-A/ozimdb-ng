/**
 * Non-public test infrastructure.
 *
 * <p>The fixture and fault-driver packages are exported unqualified because the
 * acceptance suite runs on the class path, where a module descriptor is not
 * read at all, and because the mutation-log fixture is a real named module that
 * reads the same contracts. The module carries no compatibility guarantee: no
 * production module depends on it, the aggregate graph never reaches it, and the
 * public API manifest never mentions its types.</p>
 *
 * <p>The module reads {@code ozimdb.internal.storage} so the deterministic fault
 * driver can decorate the production durable-storage seam, as
 * {@code docs/adr/0014-durable-storage-seam-ownership.md} requires. The
 * dependency is one-way: no production module reads this module.</p>
 */
module ozimdb.test.support {
    requires ozimdb.api;
    requires ozimdb.internal.storage;

    exports org.ozim.db.test.support;
    exports org.ozim.db.test.support.fault;
    exports org.ozim.db.test.support.storage;
}
