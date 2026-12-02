package com.festival.tap.ingress;

import java.net.URI;

/**
 * Lifecycle handle for an embedded HTTP ingress server.
 */
public interface TapHttpServer extends AutoCloseable {

    /**
     * Starts listening for incoming HTTP requests if not already started.
     *
     * @return this server instance for fluent chaining
     */
    TapHttpServer start();

    /**
     * Stops the server immediately.
     */
    void stop();

    /**
     * Returns the base URI (including resolved port when bound to {@code 0}),
     * e.g. {@code http://localhost:54321}.
     *
     * @return base server URI
     */
    URI baseUri();

    /**
     * Returns the bound TCP port.
     *
     * @return bound port number
     */
    int port();

    @Override
    default void close() {
        stop();
    }
}
