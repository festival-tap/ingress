package com.festival.tap.ingress.aws.contract;

import com.festival.tap.ingress.Ingress;
import com.festival.tap.ingress.Jdk;
import com.festival.tap.ingress.TapHttpServer;
import org.junit.jupiter.api.AfterEach;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * Pure-JDK HTTP server realization of {@link IngressContractTest}.
 */
class JdkIngressContractTest extends IngressContractTest {

    private final HttpClient httpClient = HttpClient.newHttpClient();
    private TapHttpServer server;

    @Override
    protected void resetRealization() {
        if (server != null) {
            server.stop();
            server = null;
        }
        TapHttpServer started = Ingress.using(Jdk.httpServer(0))
                .useCases(
                        fixture.creationUseCase(),
                        fixture.listUseCase(),
                        fixture.eventIngressUseCase(),
                        fixture.usageReportUseCase()
                );
        this.server = started.start();
    }

    @AfterEach
    void tearDownServer() {
        if (server != null) {
            server.stop();
            server = null;
        }
    }

    @Override
    protected WireResponse sendRequest(String method, String path, String body) {
        HttpRequest.BodyPublisher publisher = body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(server.baseUri() + path))
                .method(method, publisher)
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            return new WireResponse(response.statusCode(), response.body());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Interrupted during HTTP contract request", e);
        }
    }
}
