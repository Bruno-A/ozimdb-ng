module ozimdb.internal.schema {
    requires ozimdb.api;

    exports org.ozim.db.internal.schema.accessor to ozimdb.internal.engine;
    exports org.ozim.db.internal.schema.codec to ozimdb.internal.engine;
    exports org.ozim.db.internal.schema.runtime to ozimdb.internal.engine;
}
