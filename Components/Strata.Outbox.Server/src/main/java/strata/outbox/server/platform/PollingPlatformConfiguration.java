//////////////////////////////////////////////////////////////////////////////
// PollingPlatformConfiguration.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.platform;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import strata.foundation.spring.inject.SingletonScoped;
import strata.outbox.core.repository.IOutboxEventRepository;
import strata.outbox.server.application.IOutboxWorker;
import strata.outbox.server.domain.IOutboxEventProcessor;
import strata.outbox.server.domain.IOutboxEventRouter;
import strata.outbox.server.domain.OutboxLanes;

@Configuration
@EnableTransactionManagement
@EnableAsync
public
class PollingPlatformConfiguration
    extends PlatformConfiguration
{
    @Bean
    @SingletonScoped
    public IOutboxWorker
    outboxWorker(
        OutboxLanes           lanes,
        IOutboxEventProcessor processor,
        IOutboxEventRouter    router)
    {
        return
            new CompositeOutboxWorker(
                router,
                lanes
                    .getLanes()
                    .stream()
                    .map(lane -> (IOutboxWorker)new PollingOutboxWorker(lane,processor,router))
                    .toList());
    }

    @Bean
    @SingletonScoped
    public IOutboxEventProcessor
    processor(IOutboxEventRepository repository,IOutboxEventRouter router)
    {
        return new OutboxEventProcessor(repository,router);
    }
}

//////////////////////////////////////////////////////////////////////////////
