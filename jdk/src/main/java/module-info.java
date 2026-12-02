module com.festivaltap.ingress.jdk {
    requires transitive com.festivaltap.core.ports;
    requires transitive com.festivaltap.contract;
    requires jdk.httpserver;

    exports com.festival.tap.ingress;
    exports com.festival.tap.ingress.http;
}
