package com.festival.tap.ingress;

import com.festival.tap.core.ports.in.TapCreationUseCase;
import com.festival.tap.core.ports.in.TapEventIngressUseCase;
import com.festival.tap.core.ports.in.TapListUseCase;
import com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase;
import com.festival.tap.ingress.impl.JdkTapHttpServer;

/**
 * Pure-JDK ingress technology entry point backed by {@code com.sun.net.httpserver.HttpServer}
 * and Java 24 virtual threads.
 */
public final class Jdk {

    private Jdk() {
    }

    /**
     * Creates a pure-JDK HTTP server pipeline bound to the given port (use {@code 0}
     * for an ephemeral OS-assigned port).
     *
     * @param port TCP port number ({@code 0} for ephemeral)
     * @return an {@link IngressPipeline} producing a {@link TapHttpServer}
     * @throws IllegalArgumentException if {@code port < 0 || port > 65535}
     */
    public static JdkHttpServerPipeline httpServer(int port) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("port must be between 0 and 65535, got: " + port);
        }
        return new JdkHttpServerPipeline(port);
    }

    /**
     * Fluent pipeline for constructing a {@link TapHttpServer}.
     */
    public static final class JdkHttpServerPipeline implements IngressPipeline {

        private final int port;

        private JdkHttpServerPipeline(int port) {
            this.port = port;
        }

        @Override
        @SuppressWarnings("unchecked")
        public TapHttpServer assemble(
                TapCreationUseCase createTapUseCase,
                TapListUseCase listTapsUseCase,
                TapEventIngressUseCase tapEventUseCase,
                TapUsageReportFetchingUseCase usageReportUseCase) {
            return (TapHttpServer) JdkTapHttpServer.create(
                    port,
                    createTapUseCase,
                    listTapsUseCase,
                    tapEventUseCase,
                    usageReportUseCase);
        }
    }
}
