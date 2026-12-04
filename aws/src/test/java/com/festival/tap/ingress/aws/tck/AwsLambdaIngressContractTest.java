package com.festival.tap.ingress.aws.tck;

import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyRequestEvent;
import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyResponseEvent;
import com.festival.tap.ingress.Ingress;
import com.festival.tap.ingress.aws.AwsLambda;
import com.festival.tap.ingress.aws.TapLambdaEndpoint;
import com.festival.tap.ingress.aws.contract.IngressContractTest;
import com.festival.tap.ingress.aws.contract.IngressContractTest.WireResponse;

/**
 * AWS Lambda / API Gateway proxy realization of {@link IngressContractTest}.
 */
class AwsLambdaIngressContractTest extends IngressContractTest {

    private TapLambdaEndpoint lambdaEndpoint;

    @Override
    protected void resetRealization() {
        lambdaEndpoint = Ingress.using(AwsLambda.apiGateway())
                .useCases(
                        fixture.creationUseCase(),
                        fixture.listUseCase(),
                        fixture.eventIngressUseCase(),
                        fixture.usageReportUseCase()
                );
    }

    @Override
    protected WireResponse sendRequest(String method, String path, String body) {
        APIGatewayProxyRequestEvent event = new APIGatewayProxyRequestEvent()
                .withHttpMethod(method)
                .withPath(path)
                .withBody(body);

        APIGatewayProxyResponseEvent response = lambdaEndpoint.handleRequest(event, null);
        int status = response.getStatusCode() == null ? 500 : response.getStatusCode();
        String responseBody = response.getBody() == null ? "" : response.getBody();
        return new WireResponse(status, responseBody);
    }
}
