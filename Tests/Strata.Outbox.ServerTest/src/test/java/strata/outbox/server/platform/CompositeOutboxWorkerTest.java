//////////////////////////////////////////////////////////////////////////////
// CompositeOutboxWorkerTest.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.platform;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import strata.outbox.core.receiver.ReceiveException;
import strata.outbox.server.application.IOutboxWorker;
import strata.outbox.server.domain.IOutboxEventProcessor;
import strata.outbox.server.domain.IOutboxEventRouter;
import strata.outbox.server.domain.OutboxLanes;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("CommitStage")
public
class CompositeOutboxWorkerTest
{
    private IOutboxEventRouter    router;
    private IOutboxWorker         first;
    private IOutboxWorker         second;
    private CompositeOutboxWorker subject;

    @BeforeEach
    public void
    setUp()
    {
        router  = mock(IOutboxEventRouter.class);
        first   = mock(IOutboxWorker.class);
        second  = mock(IOutboxWorker.class);
        subject = new CompositeOutboxWorker(router,List.of(first,second));
    }

    @Test
    public void
    testStartOpensRouterOnceThenStartsEveryLane()
    {
        subject.start();
        subject.start();

        InOrder inOrder = inOrder(router,first,second);

        inOrder.verify(router).open();
        inOrder.verify(first).start();
        inOrder.verify(second).start();
        verify(router,times(1)).open();
        assertTrue(subject.isWorking());
    }

    @Test
    public void
    testStopStopsEveryLaneThenClosesRouterOnce()
    {
        subject.start();
        subject.stop();
        subject.stop();

        InOrder inOrder = inOrder(router,first,second);

        inOrder.verify(first).stop();
        inOrder.verify(second).stop();
        inOrder.verify(router).close();
        verify(router,times(1)).close();
        assertFalse(subject.isWorking());
    }

    @Test
    public void
    testRouterOpenFailureStartsNoLane()
    {
        doThrow(new ReceiveException("no receivers")).when(router).open();

        subject.start();

        verifyNoInteractions(first,second);
        assertFalse(subject.isWorking());
    }

    @Test
    public void
    testPollingConfigurationBuildsOneWorkerPerLane()
    {
        IOutboxWorker worker =
            new PollingPlatformConfiguration()
                .outboxWorker(
                    OutboxLanes.createDefault(),
                    mock(IOutboxEventProcessor.class),
                    router);

        CompositeOutboxWorker composite = assertInstanceOf(CompositeOutboxWorker.class,worker);

        assertEquals(
            List.of(OutboxLanes.NOTIFICATION,OutboxLanes.DEFAULT),
            composite
                .getWorkers()
                .stream()
                .map(w -> ((PollingOutboxWorker)w).getLane().getName())
                .toList());
    }
}

//////////////////////////////////////////////////////////////////////////////
