package com.festival.tap.ingress.aws;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyRequestEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyResponseEvent;

/**
 * AWS Lambda handler contract for API Gateway proxy requests.
 */
@FunctionalInterface
public interface TapLambdaEndpoint {

    APIGatewayProxyResponseEvent handleRequest(APIGatewayProxyRequestEvent event, Context context);
}
