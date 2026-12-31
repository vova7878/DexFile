@SuppressWarnings("module")
module com.v7878.dex.ir {
    exports com.v7878.dex.ir;
    exports com.v7878.dex.ir.analysis;
    exports com.v7878.dex.ir.code;
    exports com.v7878.dex.ir.code.iface;
    exports com.v7878.dex.ir.code.enums;
    exports com.v7878.dex.ir.convert;

    requires transitive com.v7878.dex;
}
