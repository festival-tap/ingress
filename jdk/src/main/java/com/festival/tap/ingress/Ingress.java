package com.festival.tap.ingress;

import com.festival.tap.core.ports.in.TapCreationUseCase;
import com.festival.tap.core.ports.in.TapEventIngressUseCase;
import com.festival.tap.core.ports.in.TapListUseCase;
import com.festival.tap.core.ports.in.TapUsageReportFetchingUseCase;

import java.util.Objects;

/**
 * Fluent entry point for wiring Festival Tap inbound use cases into a swappable
 * ingress pipeline realization (such as {@link Jdk#httpServer(int)} or AWS Lambda).
 */
public final class Ingress {

    private Ingress() {
    }

    /**
     * Begins fluent configuration for the given {@link IngressPipeline} realization.
     *
     * @param pipeline the realization pipeline (must not be {@code null})
     * @param <P>      concrete pipeline type
     * @return a configured {@link UseCaseStage} for binding inbound ports
     */
    public static <P extends IngressPipeline> UseCaseStage<P> using(P pipeline) {
        Objects.requireNonNull(pipeline, "pipeline must not be null");
        return new UseCaseStage<>(pipeline);
    }

    /**
     * Fluent stage binding the four inbound use cases from {@code festival-tap/ports}.
     *
     * @param <P> concrete pipeline type
     */
    public static final class UseCaseStage<P extends IngressPipeline> {

        private final P pipeline;

        private UseCaseStage(P pipeline) {
            this.pipeline = pipeline;
        }

        /**
         * Binds the inbound use cases and delegates realization assembly to the pipeline.
         *
         * @param createTapUseCase   creates a new dispenser
         * @param listTapsUseCase    lists dispensers
         * @param tapEventUseCase    registers tap state events
         * @param usageReportUseCase fetches dispenser spending/usage reports
         * @param <R>              assembled target type
         * @return the built ingress target from the pipeline
         */
        public <R> R useCases(
                TapCreationUseCase createTapUseCase,
                TapListUseCase listTapsUseCase,
                TapEventIngressUseCase tapEventUseCase,
                TapUsageReportFetchingUseCase usageReportUseCase) {
            Objects.requireNonNull(createTapUseCase, "createTapUseCase must not be null");
            Objects.requireNonNull(listTapsUseCase, "listTapsUseCase must not be null");
            Objects.requireNonNull(tapEventUseCase, "tapEventUseCase must not be null");
            Objects.requireNonNull(usageReportUseCase, "usageReportUseCase must not be null");
            return pipeline.assemble(
                    createTapUseCase,
                    listTapsUseCase,
                    tapEventUseCase,
                    usageReportUseCase);
        }
    }
}
