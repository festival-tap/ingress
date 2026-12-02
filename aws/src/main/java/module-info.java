module com.festivaltap.ingress.aws {
    requires transitive com.festivaltap.ingress.jdk;
    requires com.festivaltap.core.ports;
    requires com.festivaltap.contract;
    requires aws.lambda.java.core;
    requires aws.lambda.java.events;

    exports com.festival.tap.ingress.aws;
}
