//////////////////////////////////////////////////////////////////////////////
// OutboxEventProcessorTest.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.platform;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import strata.outbox.core.repository.IOutboxEventRepository;
import strata.outbox.core.repository.OutboxEvent;
import strata.outbox.core.repository.OutboxEventStatus;
import strata.outbox.server.domain.IOutboxEventProcessor;
import strata.outbox.server.domain.IOutboxEventRouter;
import strata.outbox.server.domain.OutboxLane;
import strata.outbox.server.domain.OutboxLaneMode;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("CommitStage")
public
class OutboxEventProcessorTest
{
    private AnnotationConfigApplicationContext context;
    private PlatformTransactionManager         transactionManager;
    private IOutboxEventRepository             repository;
    private IOutboxEventRouter                 router;
    private IOutboxEventProcessor              subject;

    @BeforeEach
    public void
    setUp()
    {
        context            =
            new AnnotationConfigApplicationContext(OutboxEventProcessorTestConfiguration.class);
        transactionManager = context.getBean(PlatformTransactionManager.class);
        repository         = context.getBean(IOutboxEventRepository.class);
        router             = context.getBean(IOutboxEventRouter.class);
        subject            = context.getBean(IOutboxEventProcessor.class);
    }

    @AfterEach
    public void
    tearDown()
    {
        context.close();
    }

    @Test
    public void
    testProcessorIsTransactionalProxy()
    {
        assertTrue(AopUtils.isAopProxy(subject));
    }

    @Test
    public void
    testEveryOperationRunsInItsOwnTransaction()
    {
        OutboxLane lane =
            new OutboxLane(
                "notification",
                OutboxLaneMode.INCLUDE,
                Set.of("IEmailMessage"),
                2,
                50,
                Duration.ofMillis(500));

        when(repository.findPending(Set.of("IEmailMessage"),true,50)).thenReturn(List.of());

        subject.getPending(lane);
        subject.checkOut(createEvent());
        subject.complete(createEvent());
        subject.fail(createEvent());
        subject.release(createEvent());
        subject.expire(createEvent());

        verify(repository).findPending(Set.of("IEmailMessage"),true,50);
        verify(transactionManager,times(6)).getTransaction(any(TransactionDefinition.class));
        verify(transactionManager,times(6)).commit(any(TransactionStatus.class));
        verify(transactionManager,never()).rollback(any(TransactionStatus.class));
    }

    @Test
    public void
    testFailureRollsBack()
    {
        when(repository.save(any(OutboxEvent.class))).thenThrow(new IllegalStateException("database down"));

        assertThrows(IllegalStateException.class,() -> subject.checkOut(createEvent()));

        verify(transactionManager).getTransaction(any(TransactionDefinition.class));
        verify(transactionManager).rollback(any(TransactionStatus.class));
        verify(transactionManager,never()).commit(any(TransactionStatus.class));
    }

    @Test
    public void
    testCheckOutMarksWorking()
    {
        OutboxEvent actual = subject.checkOut(createEvent());

        assertEquals(OutboxEventStatus.WORKING,actual.getStatus());
    }

    @Test
    public void
    testCompleteDeletes()
    {
        OutboxEvent event = createEvent();

        subject.complete(event);

        verify(repository).delete(event);
        verifyNoInteractions(router);
    }

    @Test
    public void
    testExpireDeletesWithoutRouting()
    {
        OutboxEvent event = createEvent();

        subject.expire(event);

        verify(repository).delete(event);
        verify(repository,never()).save(any(OutboxEvent.class));
        verifyNoInteractions(router);
    }

    @Test
    public void
    testFailCountsAnAttempt()
    {
        OutboxEvent event = createEvent().setStatus(OutboxEventStatus.WORKING);

        subject.fail(event);

        verify(repository).save(event);
        assertEquals(OutboxEventStatus.PENDING,event.getStatus());
        assertEquals(2,event.getAttempt());
    }

    @Test
    public void
    testFailAtMaxAttemptsMarksFailed()
    {
        OutboxEvent event =
            createEvent()
                .setStatus(OutboxEventStatus.WORKING)
                .setAttempt(OutboxEventProcessor.MAX_ATTEMPTS);

        subject.fail(event);

        verify(repository).save(event);
        assertEquals(OutboxEventStatus.FAILED,event.getStatus());
        assertEquals(OutboxEventProcessor.MAX_ATTEMPTS,event.getAttempt());
    }

    @Test
    public void
    testFailBelowMaxAttemptsStaysPending()
    {
        OutboxEvent event =
            createEvent()
                .setStatus(OutboxEventStatus.WORKING)
                .setAttempt(OutboxEventProcessor.MAX_ATTEMPTS - 1);

        subject.fail(event);

        assertEquals(OutboxEventStatus.PENDING,event.getStatus());
        assertEquals(OutboxEventProcessor.MAX_ATTEMPTS,event.getAttempt());
    }

    @Test
    public void
    testReleaseDoesNotCountAnAttempt()
    {
        OutboxEvent event = createEvent().setStatus(OutboxEventStatus.WORKING);

        subject.release(event);

        verify(repository).save(event);
        assertEquals(OutboxEventStatus.PENDING,event.getStatus());
        assertEquals(1,event.getAttempt());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void
    testProcessEventRoutesAndDeletes()
    {
        OutboxEvent event = createEvent();

        subject.processEvent(event);

        verify(router).route(event);
        verify(repository).delete(event);
        verify(transactionManager).commit(any(TransactionStatus.class));
    }

    @Test
    @SuppressWarnings("deprecation")
    public void
    testProcessEventFailureCountsAnAttempt()
    {
        OutboxEvent event = createEvent();

        doThrow(new IllegalStateException("unreachable")).when(router).route(event);

        subject.processEvent(event);

        verify(repository,never()).delete(event);
        verify(repository).save(event);
        assertEquals(OutboxEventStatus.PENDING,event.getStatus());
        assertEquals(2,event.getAttempt());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void
    testProcessEventPastMaxAttemptsIsNotRouted()
    {
        OutboxEvent event = createEvent().setAttempt(OutboxEventProcessor.MAX_ATTEMPTS + 1);

        subject.processEvent(event);

        verifyNoInteractions(router);
        assertEquals(OutboxEventStatus.FAILED,event.getStatus());
    }

    private OutboxEvent
    createEvent()
    {
        return
            new OutboxEvent()
                .setId(UUID.randomUUID())
                .setSourceId(UUID.randomUUID().toString())
                .setSourceType("IEmailMessage")
                .setEventType("IEmailMessage")
                .setEventPayload("{}");
    }
}

//////////////////////////////////////////////////////////////////////////////
