//////////////////////////////////////////////////////////////////////////////
// OutboxLanesTest.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.domain;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import strata.foundation.core.configuration.IConfiguration;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("CommitStage")
public
class OutboxLanesTest
{
    private Map<String,String> properties;
    private IConfiguration     configuration;

    @BeforeEach
    public void
    setUp()
    {
        properties    = new HashMap<>();
        configuration = mock(IConfiguration.class);
        when(configuration.getProperty(anyString(),anyString()))
            .thenAnswer(
                invocation ->
                    properties.getOrDefault(
                        invocation.getArgument(0),
                        invocation.getArgument(1)));
    }

    @Test
    public void
    testDefaultLanes()
    {
        OutboxLanes lanes        = OutboxLanes.createDefault(configuration);
        OutboxLane  notification = lanes.getLanes().get(0);
        OutboxLane  other        = lanes.getLanes().get(1);

        assertEquals(2,lanes.getLanes().size());
        assertEquals(OutboxLanes.NOTIFICATION,notification.getName());
        assertEquals(OutboxLaneMode.INCLUDE,notification.getMode());
        assertEquals(Set.of("IEmailMessage","ITextMessage"),notification.getEventTypes());
        assertEquals(2,notification.getThreads());
        assertEquals(50,notification.getBatchSize());
        assertEquals(Duration.ofMillis(500),notification.getPollInterval());

        assertEquals(OutboxLanes.DEFAULT,other.getName());
        assertEquals(OutboxLaneMode.EXCLUDE,other.getMode());
        assertEquals(Set.of("IEmailMessage","ITextMessage"),other.getEventTypes());
        assertEquals(4,other.getThreads());
        assertEquals(100,other.getBatchSize());
        assertEquals(Duration.ofMillis(1000),other.getPollInterval());
    }

    @Test
    public void
    testEveryTypeFallsIntoExactlyOneLane()
    {
        OutboxLanes lanes = OutboxLanes.createDefault(configuration);

        for (String type : List.of("IEmailMessage","ITextMessage","SessionEvent","UserEvent",""))
            assertEquals(1,lanes.findLanes(type).size(),type);

        assertEquals(OutboxLanes.NOTIFICATION,lanes.findLanes("IEmailMessage").get(0).getName());
        assertEquals(OutboxLanes.NOTIFICATION,lanes.findLanes("ITextMessage").get(0).getName());
        assertEquals(OutboxLanes.DEFAULT,lanes.findLanes("SessionEvent").get(0).getName());
    }

    @Test
    public void
    testOverridesFromProperties()
    {
        properties.put("strata.outbox.lanes.notification.threads","3");
        properties.put("strata.outbox.lanes.notification.batch-size","20");
        properties.put("strata.outbox.lanes.notification.poll-interval-ms","250");
        properties.put("strata.outbox.lanes.default.threads"," 8 ");

        OutboxLanes lanes        = OutboxLanes.createDefault(configuration);
        OutboxLane  notification = lanes.getLanes().get(0);
        OutboxLane  other        = lanes.getLanes().get(1);

        assertEquals(3,notification.getThreads());
        assertEquals(20,notification.getBatchSize());
        assertEquals(Duration.ofMillis(250),notification.getPollInterval());
        assertEquals(Set.of("IEmailMessage","ITextMessage"),notification.getEventTypes());
        assertEquals(8,other.getThreads());
        assertEquals(100,other.getBatchSize());
        assertEquals(Duration.ofMillis(1000),other.getPollInterval());
    }

    @Test
    public void
    testInvalidOverridesAreRejected()
    {
        properties.put("strata.outbox.lanes.default.batch-size","many");
        assertThrows(
            IllegalArgumentException.class,
            () -> OutboxLanes.createDefault(configuration));

        properties.put("strata.outbox.lanes.default.batch-size","10");
        properties.put("strata.outbox.lanes.default.threads","0");
        assertThrows(
            IllegalArgumentException.class,
            () -> OutboxLanes.createDefault(configuration));
    }

    @Test
    public void
    testDuplicateLaneNamesAreRejected()
    {
        OutboxLane lane =
            new OutboxLane("a",OutboxLaneMode.EXCLUDE,Set.of(),1,1,Duration.ofSeconds(1));

        assertThrows(
            IllegalArgumentException.class,
            () -> new OutboxLanes(List.of(lane,lane)));
    }
}

//////////////////////////////////////////////////////////////////////////////
