module ozimdb.internal.schema {
    requires ozimdb.api;

    exports org.ozim.db.internal.schema.accessor to ozimdb.internal.engine;
}
