//////////////////////////////////////////////////////////////////////////////
// OutboxEventProcessorTestConfiguration.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.platform;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;
import strata.outbox.core.repository.IOutboxEventRepository;
import strata.outbox.core.repository.OutboxEvent;
import strata.outbox.server.domain.IOutboxEventProcessor;
import strata.outbox.server.domain.IOutboxEventRouter;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Configuration
@EnableTransactionManagement(proxyTargetClass = true)
public
class OutboxEventProcessorTestConfiguration
{
    @Bean
    public PlatformTransactionManager
    transactionManager()
    {
        PlatformTransactionManager manager = mock(PlatformTransactionManager.class);

        when(manager.getTransaction(any(TransactionDefinition.class)))
            .thenAnswer(invocation -> new SimpleTransactionStatus());
        return manager;
    }

    @Bean
    public IOutboxEventRepository
    repository()
    {
        IOutboxEventRepository repository = mock(IOutboxEventRepository.class);

        when(repository.save(any(OutboxEvent.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
        return repository;
    }

    @Bean
    public IOutboxEventRouter
    router()
    {
        return mock(IOutboxEventRouter.class);
    }

    @Bean
    public IOutboxEventProcessor
    processor(IOutboxEventRepository repository,IOutboxEventRouter router)
    {
        return new OutboxEventProcessor(repository,router);
    }
}

//////////////////////////////////////////////////////////////////////////////
