package com.festival.tap.ingress.aws.impl;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyRequestEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyResponseEvent;
import com.festival.tap.ingress.aws.TapLambdaEndpoint;
import com.festival.tap.ingress.http.TapHttpDispatcher;

import java.util.Map;
import java.util.Objects;

/**
 * Unexported API Gateway proxy adapter delegating to {@link TapHttpDispatcher}.
 */
public final class ApiGatewayTapLambdaHandler implements TapLambdaEndpoint {

    private final TapHttpDispatcher dispatcher;

    public ApiGatewayTapLambdaHandler(TapHttpDispatcher dispatcher) {
        this.dispatcher = Objects.requireNonNull(dispatcher, "dispatcher must not be null");
    }

    @Override
    public APIGatewayProxyResponseEvent handleRequest(APIGatewayProxyRequestEvent event, Context context) {
        String method = event == null ? "" : event.getHttpMethod();
        String path = event == null ? "" : event.getPath();
        String body = event == null ? "" : event.getBody();

        TapHttpDispatcher.HttpResponse response =
                dispatcher.dispatch(new TapHttpDispatcher.HttpRequest(method, path, body));

        APIGatewayProxyResponseEvent out = new APIGatewayProxyResponseEvent()
                .withStatusCode(response.statusCode())
                .withBody(response.body() == null ? "" : response.body());

        if (response.contentType() != null) {
            out.setHeaders(Map.of("Content-Type", response.contentType() + "; charset=UTF-8"));
        }
        return out;
    }
}
