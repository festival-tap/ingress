package com.festival.tap.ingress.impl;

import com.festival.tap.core.ports.in.TapCreationUseCase;
import com.festival.tap.core.ports.in.TapEventIngressUseCase;
import com.festival.tap.core.ports.in.TapListUseCase;
import com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase;
import com.festival.tap.ingress.TapHttpServer;
import com.festival.tap.ingress.http.TapHttpDispatcher;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Unexported pure-JDK {@link TapHttpServer} realization using {@link HttpServer}
 * and Java 24 virtual threads.
 */
public final class JdkTapHttpServer implements TapHttpServer {

    private final HttpServer server;
    private final ExecutorService virtualExecutor;
    private final int port;

    private JdkTapHttpServer(HttpServer server, ExecutorService virtualExecutor, int port) {
        this.server = server;
        this.virtualExecutor = virtualExecutor;
        this.port = port;
    }

    public static TapHttpServer create(
            int port,
            TapCreationUseCase createTapUseCase,
            TapListUseCase listTapsUseCase,
            TapEventIngressUseCase tapEventUseCase,
            TapUsageReportFetchingUseCase usageReportUseCase) {
        try {
            HttpServer httpServer = HttpServer.create(new InetSocketAddress(port), 0);
            ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
            httpServer.setExecutor(executor);

            TapHttpDispatcher dispatcher = new TapHttpDispatcher(
                    createTapUseCase,
                    listTapsUseCase,
                    tapEventUseCase,
                    usageReportUseCase);

            httpServer.createContext("/", exchange -> handleExchange(exchange, dispatcher));
            int boundPort = httpServer.getAddress().getPort();
            return new JdkTapHttpServer(httpServer, executor, boundPort);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to initialize JDK HttpServer on port " + port, ex);
        }
    }

    private static void handleExchange(HttpExchange exchange, TapHttpDispatcher dispatcher) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().toString();
            String body;
            try (InputStream is = exchange.getRequestBody()) {
                body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }

            TapHttpDispatcher.HttpResponse response =
                    dispatcher.dispatch(new TapHttpDispatcher.HttpRequest(method, path, body));

            if (response.contentType() != null) {
                exchange.getResponseHeaders().set("Content-Type", response.contentType() + "; charset=UTF-8");
            }

            byte[] responseBytes = response.body() == null
                    ? new byte[0]
                    : response.body().getBytes(StandardCharsets.UTF_8);

            if (response.statusCode() == 204 || responseBytes.length == 0) {
                exchange.sendResponseHeaders(response.statusCode(), -1);
            } else {
                exchange.sendResponseHeaders(response.statusCode(), responseBytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(responseBytes);
                }
            }
        }
    }

    @Override
    public TapHttpServer start() {
        server.start();
        return this;
    }

    @Override
    public void stop() {
        server.stop(0);
        virtualExecutor.shutdownNow();
    }

    @Override
    public URI baseUri() {
        return URI.create("http://localhost:" + port);
    }

    @Override
    public int port() {
        return port;
    }
}
