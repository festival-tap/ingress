package com.festival.tap.ingress.aws;

import com.festival.tap.core.ports.in.TapCreationUseCase;
import com.festival.tap.core.ports.in.TapEventIngressUseCase;
import com.festival.tap.core.ports.in.TapListUseCase;
import com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase;
import com.festival.tap.ingress.IngressPipeline;
import com.festival.tap.ingress.aws.impl.ApiGatewayTapLambdaHandler;
import com.festival.tap.ingress.http.TapHttpDispatcher;

/**
 * AWS Lambda ingress technology entry point for API Gateway events.
 */
public final class AwsLambda {

    private AwsLambda() {
    }

    public static ApiGatewayPipeline apiGateway() {
        return new ApiGatewayPipeline();
    }

    public static final class ApiGatewayPipeline implements IngressPipeline {

        private ApiGatewayPipeline() {
        }

        @Override
        @SuppressWarnings("unchecked")
        public TapLambdaEndpoint assemble(
                TapCreationUseCase createTapUseCase,
                TapListUseCase listTapsUseCase,
                TapEventIngressUseCase tapEventUseCase,
                TapUsageReportFetchingUseCase usageReportUseCase) {
            TapHttpDispatcher dispatcher = new TapHttpDispatcher(
                    createTapUseCase,
                    listTapsUseCase,
                    tapEventUseCase,
                    usageReportUseCase);
            return (TapLambdaEndpoint) new ApiGatewayTapLambdaHandler(dispatcher);
        }
    }
}
