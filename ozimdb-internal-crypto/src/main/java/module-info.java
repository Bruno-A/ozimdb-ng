module ozimdb.internal.crypto {
    requires ozimdb.api;

    exports org.ozim.db.internal.crypto.integrity to ozimdb.internal.engine;
}
