// The mutation-log acceptance fixture. It deliberately takes the name
// `ozimdb.internal.engine` so it reads the storage, crypto, and schema packages
// through the same qualified exports the real engine uses. The build leaves the
// real engine jar off the fixture's module path, so exactly one module owns the
// name. This is a test module: no production module requires test-support, and
// the "one engine provider" invariant is proven by the JPMS acceptance tests,
// not here.
module ozimdb.internal.engine {
    requires java.management;
    requires ozimdb.api;
    requires ozimdb.internal.schema;
    requires ozimdb.internal.storage;
    requires ozimdb.internal.crypto;
    requires ozimdb.test.support;
}
