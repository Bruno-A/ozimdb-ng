module ozimdb.api {
    requires java.base;

    exports org.ozim.db.api;
    exports org.ozim.db.api.config;
    exports org.ozim.db.api.query;
    exports org.ozim.db.api.schema;
    exports org.ozim.db.api.adapter;
    exports org.ozim.db.api.index;
    exports org.ozim.db.api.integrity;
    exports org.ozim.db.api.history;
    exports org.ozim.db.api.exception;
}
