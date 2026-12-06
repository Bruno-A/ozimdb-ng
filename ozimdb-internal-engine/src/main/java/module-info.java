module ozimdb.internal.engine {
    requires ozimdb.api;
    requires ozimdb.internal.schema;
    requires ozimdb.internal.storage;
    requires ozimdb.internal.query;
    requires ozimdb.internal.history;
    requires ozimdb.internal.crypto;

    provides org.ozim.db.api.internal.EngineProvider
        with org.ozim.db.internal.engine.EngineProviderImpl;
}
