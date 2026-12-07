module ozimdb.internal.storage {
    requires ozimdb.api;

    exports org.ozim.db.internal.storage.seam to ozimdb.internal.engine, ozimdb.test.support;
    exports org.ozim.db.internal.storage.log to ozimdb.internal.engine;
    exports org.ozim.db.internal.storage.publication to ozimdb.internal.engine;
}
