//////////////////////////////////////////////////////////////////////////////
// PollingOutboxWorkerTest.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.platform;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import strata.outbox.core.repository.OutboxEvent;
import strata.outbox.server.domain.IOutboxEventProcessor;
import strata.outbox.server.domain.IOutboxEventRouter;
import strata.outbox.server.domain.OutboxLane;
import strata.outbox.server.domain.OutboxLaneMode;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("CommitStage")
public
class PollingOutboxWorkerTest
{
    private static final long       TIMEOUT_MS = 5000;

    private IOutboxEventProcessor   processor;
    private IOutboxEventRouter      router;
    private List<PollingOutboxWorker> workers;

    @BeforeEach
    public void
    setUp()
    {
        processor = mock(IOutboxEventProcessor.class);
        router    = mock(IOutboxEventRouter.class);
        workers   = new ArrayList<>();
        when(processor.checkOut(any(OutboxEvent.class)))
            .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @AfterEach
    public void
    tearDown()
    {
        workers.forEach(PollingOutboxWorker::stop);
    }

    @Test
    public void
    testStartAndStop()
    {
        PollingOutboxWorker worker = createWorker(createLane("lane",OutboxLaneMode.EXCLUDE,1));

        when(processor.getPending(worker.getLane())).thenReturn(List.of());
        assertFalse(worker.isWorking());
        worker.start();
        assertTrue(worker.isWorking());
        verify(processor,timeout(TIMEOUT_MS)).getPending(worker.getLane());
        worker.stop();
        assertFalse(worker.isWorking());
        verifyNoInteractions(router);
    }

    @Test
    public void
    testSlowDefaultLaneDoesNotDelayNotificationLane()
        throws Exception
    {
        OutboxLane     notification = createLane("notification",OutboxLaneMode.INCLUDE,2);
        OutboxLane     other        = createLane("default",OutboxLaneMode.EXCLUDE,1);
        OutboxEvent    slow         = createEvent("s1","SessionEvent");
        OutboxEvent    email        = createEvent("e1","IEmailMessage");
        CountDownLatch blocker      = new CountDownLatch(1);
        CountDownLatch emailRouted  = new CountDownLatch(1);

        when(processor.getPending(other)).thenReturn(List.of(slow),List.of());
        when(processor.getPending(notification)).thenReturn(List.of(email),List.of());
        doAnswer(
            invocation ->
            {
                OutboxEvent event = invocation.getArgument(0);

                if (event == slow)
                    await(blocker);
                else
                    emailRouted.countDown();

                return null;
            })
            .when(router)
            .route(any(OutboxEvent.class));

        PollingOutboxWorker otherWorker        = createWorker(other);
        PollingOutboxWorker notificationWorker = createWorker(notification);

        otherWorker.start();
        verify(router,timeout(TIMEOUT_MS)).route(slow);
        notificationWorker.start();

        assertTrue(emailRouted.await(TIMEOUT_MS,TimeUnit.MILLISECONDS));
        verify(processor,timeout(TIMEOUT_MS)).complete(email);
        verify(processor,never()).complete(slow);

        blocker.countDown();
        verify(processor,timeout(TIMEOUT_MS)).complete(slow);
    }

    @Test
    public void
    testLanesNeverUseTheProcessorConcurrently()
    {
        OutboxLane        notification = createLane("notification",OutboxLaneMode.INCLUDE,2);
        OutboxLane        other        = createLane("default",OutboxLaneMode.EXCLUDE,2);
        List<OutboxEvent> emails       = new ArrayList<>();
        List<OutboxEvent> events       = new ArrayList<>();
        AtomicInteger     active       = new AtomicInteger();
        AtomicInteger     maximum      = new AtomicInteger();

        for (int i = 0;i < 5;i++)
        {
            emails.add(createEvent("e" + i,"IEmailMessage"));
            events.add(createEvent("s" + i,"SessionEvent"));
        }

        when(processor.getPending(notification)).thenReturn(emails,List.of());
        when(processor.getPending(other)).thenReturn(events,List.of());
        when(processor.checkOut(any(OutboxEvent.class)))
            .thenAnswer(
                invocation ->
                {
                    occupy(active,maximum);
                    return invocation.getArgument(0);
                });
        doAnswer(
            invocation ->
            {
                occupy(active,maximum);
                return null;
            })
            .when(processor)
            .complete(any(OutboxEvent.class));

        createWorker(notification).start();
        createWorker(other).start();

        verify(processor,timeout(TIMEOUT_MS).times(10)).complete(any(OutboxEvent.class));
        assertEquals(1,maximum.get());
    }

    @Test
    public void
    testDifferentSourceIdsRouteConcurrently()
    {
        OutboxLane    lane    = createLane("lane",OutboxLaneMode.EXCLUDE,2);
        OutboxEvent   first   = createEvent("s1","SessionEvent");
        OutboxEvent   second  = createEvent("s2","SessionEvent");
        CyclicBarrier barrier = new CyclicBarrier(2);

        when(processor.getPending(lane)).thenReturn(List.of(first,second),List.of());
        doAnswer(
            invocation ->
            {
                barrier.await(TIMEOUT_MS,TimeUnit.MILLISECONDS);
                return null;
            })
            .when(router)
            .route(any(OutboxEvent.class));

        createWorker(lane).start();

        verify(processor,timeout(TIMEOUT_MS)).complete(first);
        verify(processor,timeout(TIMEOUT_MS)).complete(second);
        verify(processor,never()).fail(any(OutboxEvent.class));
    }

    @Test
    public void
    testSameSourceIdKeepsOrderAndStopsAtFirstFailure()
    {
        OutboxLane  lane   = createLane("lane",OutboxLaneMode.EXCLUDE,4);
        OutboxEvent first  = createEvent("s1","SessionEvent");
        OutboxEvent second = createEvent("s1","SessionEvent");
        OutboxEvent third  = createEvent("s1","SessionEvent");
        OutboxEvent fourth = createEvent("s1","SessionEvent");
        OutboxEvent other  = createEvent("s2","SessionEvent");

        when(processor.getPending(lane))
            .thenReturn(List.of(first,other,second,third,fourth),List.of());
        doThrow(new IllegalStateException("unreachable"))
            .when(router)
            .route(second);

        createWorker(lane).start();

        verify(processor,timeout(TIMEOUT_MS)).release(fourth);
        verify(processor,timeout(TIMEOUT_MS)).complete(other);

        InOrder inOrder = inOrder(router);

        inOrder.verify(router).route(first);
        inOrder.verify(router).route(second);
        verify(router,never()).route(third);
        verify(router,never()).route(fourth);

        verify(processor).complete(first);
        verify(processor).fail(second);
        verify(processor).release(third);
        verify(processor).release(fourth);
        verify(processor,never()).fail(first);
        verify(processor,never()).complete(second);
        verify(processor,never()).fail(third);
        verify(processor,never()).complete(third);
    }

    @Test
    public void
    testSameSourceIdIsRoutedInCreatedOrder()
    {
        OutboxLane        lane   = createLane("lane",OutboxLaneMode.EXCLUDE,4);
        List<OutboxEvent> events = new ArrayList<>();
        List<OutboxEvent> routed = new CopyOnWriteArrayList<>();

        for (int i = 0;i < 10;i++)
            events.add(createEvent("s1","SessionEvent"));

        when(processor.getPending(lane)).thenReturn(List.copyOf(events),List.of());
        doAnswer(
            invocation ->
            {
                routed.add(invocation.getArgument(0));
                return null;
            })
            .when(router)
            .route(any(OutboxEvent.class));

        createWorker(lane).start();

        verify(processor,timeout(TIMEOUT_MS)).complete(events.get(9));
        assertEquals(events,routed);
        verify(processor,times(10)).complete(any(OutboxEvent.class));
    }

    @Test
    public void
    testExpiredEventsAreExpiredWithoutRouting()
    {
        OutboxLane  lane    = createLane("lane",OutboxLaneMode.EXCLUDE,2);
        OutboxEvent expired =
            createEvent("s1","IEmailMessage").setExpires(Instant.now().minusSeconds(1));
        OutboxEvent live    =
            createEvent("s2","IEmailMessage").setExpires(Instant.now().plusSeconds(300));

        when(processor.getPending(lane)).thenReturn(List.of(expired,live),List.of());

        createWorker(lane).start();

        verify(processor,timeout(TIMEOUT_MS)).complete(live);
        verify(processor).expire(expired);
        verify(router,never()).route(expired);
        verify(processor,never()).complete(expired);
        verify(processor,never()).expire(live);
    }

    @Test
    public void
    testOutcomesAreRecordedOnThePollerThread()
    {
        OutboxLane   lane          = createLane("mylane",OutboxLaneMode.EXCLUDE,2);
        OutboxEvent  succeeds      = createEvent("s1","SessionEvent");
        OutboxEvent  fails         = createEvent("s2","SessionEvent");
        OutboxEvent  skipped       = createEvent("s2","SessionEvent");
        List<String> dbThreads     = Collections.synchronizedList(new ArrayList<>());
        List<String> routerThreads = Collections.synchronizedList(new ArrayList<>());

        when(processor.getPending(lane))
            .thenAnswer(
                invocation ->
                {
                    dbThreads.add(Thread.currentThread().getName());
                    return dbThreads.size() == 1 ? List.of(succeeds,fails,skipped) : List.of();
                });
        doAnswer(
            invocation ->
            {
                routerThreads.add(Thread.currentThread().getName());

                if (invocation.getArgument(0) == fails)
                    throw new IllegalStateException("unreachable");

                return null;
            })
            .when(router)
            .route(any(OutboxEvent.class));
        doAnswer(recordThread(dbThreads)).when(processor).complete(any(OutboxEvent.class));
        doAnswer(recordThread(dbThreads)).when(processor).fail(any(OutboxEvent.class));
        doAnswer(recordThread(dbThreads)).when(processor).release(any(OutboxEvent.class));

        createWorker(lane).start();

        verify(processor,timeout(TIMEOUT_MS)).release(skipped);
        verify(processor,timeout(TIMEOUT_MS)).complete(succeeds);
        verify(processor,timeout(TIMEOUT_MS)).fail(fails);

        assertFalse(routerThreads.isEmpty());
        assertTrue(routerThreads.stream().allMatch(name -> name.startsWith("outbox-mylane-router-")));
        assertTrue(dbThreads.size() >= 4);
        assertTrue(dbThreads.stream().allMatch(name -> name.equals("outbox-mylane-poller")));
    }

    @Test
    public void
    testCheckOutFailureSkipsTheEvent()
    {
        OutboxLane  lane    = createLane("lane",OutboxLaneMode.EXCLUDE,1);
        OutboxEvent taken   = createEvent("s1","SessionEvent");
        OutboxEvent missing = createEvent("s2","SessionEvent");

        when(processor.getPending(lane)).thenReturn(List.of(missing,taken),List.of());
        when(processor.checkOut(missing)).thenThrow(new IllegalStateException("version conflict"));

        createWorker(lane).start();

        verify(processor,timeout(TIMEOUT_MS)).complete(taken);
        verify(router,never()).route(missing);
        verify(processor,never()).release(missing);
    }

    private OutboxLane
    createLane(String name,OutboxLaneMode mode,int threads)
    {
        return
            new OutboxLane(
                name,
                mode,
                Set.of("IEmailMessage"),
                threads,
                10,
                Duration.ofHours(1));
    }

    private PollingOutboxWorker
    createWorker(OutboxLane lane)
    {
        PollingOutboxWorker worker = new PollingOutboxWorker(lane,processor,router);

        workers.add(worker);
        return worker;
    }

    private OutboxEvent
    createEvent(String sourceId,String eventType)
    {
        return
            new OutboxEvent()
                .setId(UUID.randomUUID())
                .setSourceId(sourceId)
                .setSourceType(eventType)
                .setEventType(eventType)
                .setEventPayload("{}");
    }

    private org.mockito.stubbing.Answer<Void>
    recordThread(List<String> threads)
    {
        return
            invocation ->
            {
                threads.add(Thread.currentThread().getName());
                return null;
            };
    }

    private void
    occupy(AtomicInteger active,AtomicInteger maximum)
        throws InterruptedException
    {
        maximum.accumulateAndGet(active.incrementAndGet(),Math::max);
        Thread.sleep(20);
        active.decrementAndGet();
    }

    private void
    await(CountDownLatch latch)
    {
        try
        {
            latch.await(TIMEOUT_MS * 2,TimeUnit.MILLISECONDS);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }
}

//////////////////////////////////////////////////////////////////////////////
