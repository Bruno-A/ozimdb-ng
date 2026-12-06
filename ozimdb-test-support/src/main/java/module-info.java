/**
 * Non-public test infrastructure.
 *
 * <p>The fixture and fault-driver packages are exported unqualified because the
 * acceptance suite runs on the class path, where a module descriptor is not
 * read at all. The module carries no compatibility guarantee: no production
 * module depends on it, the aggregate graph never reaches it, and the public
 * API manifest never mentions its types.</p>
 */
module ozimdb.test.support {
    requires ozimdb.api;

    exports org.ozim.db.test.support;
    exports org.ozim.db.test.support.fault;
    exports org.ozim.db.test.support.storage;
}
