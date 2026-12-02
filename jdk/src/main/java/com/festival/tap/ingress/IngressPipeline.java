package com.festival.tap.ingress;

import com.festival.tap.core.ports.in.TapCreationUseCase;
import com.festival.tap.core.ports.in.TapEventIngressUseCase;
import com.festival.tap.core.ports.in.TapListUseCase;
import com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase;

/**
 * SPI contract implemented by ingress technology realizations (pure JDK HTTP
 * server, AWS Lambda / API Gateway, etc.) so {@link Ingress#using(IngressPipeline)} can
 * bind inbound ports uniformly.
 */
public interface IngressPipeline {

    /**
     * Assembles a transport-specific ingress handle wired to the four inbound ports.
     *
     * @param createTapUseCase   inbound creation use case
     * @param listTapsUseCase    inbound list use case
     * @param tapEventUseCase    inbound state-event use case
     * @param usageReportUseCase inbound usage-report use case
     * @param <R>                assembled target type
     * @return assembled ingress target
     */
    <R> R assemble(
            TapCreationUseCase createTapUseCase,
            TapListUseCase listTapsUseCase,
            TapEventIngressUseCase tapEventUseCase,
            TapUsageReportFetchingUseCase usageReportUseCase);
}
