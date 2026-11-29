//////////////////////////////////////////////////////////////////////////////
// OutboxLanes.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.domain;

import strata.foundation.core.configuration.IConfiguration;
import strata.server.core.notification.IEmailMessage;
import strata.server.core.notification.ITextMessage;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public
class OutboxLanes
{
    private final List<OutboxLane>   lanes;

    public static final String       NOTIFICATION = "notification";
    public static final String       DEFAULT      = "default";
    public static final Set<String>  NOTIFICATION_EVENT_TYPES =
        Set.of(
            IEmailMessage.class.getSimpleName(),
            ITextMessage.class.getSimpleName());

    public
    OutboxLanes(List<OutboxLane> lanes)
    {
        Set<String> names = new HashSet<>();

        if (lanes == null || lanes.isEmpty())
            throw new IllegalArgumentException("at least one outbox lane is required");

        for (OutboxLane lane : lanes)
            if (!names.add(lane.getName()))
                throw new IllegalArgumentException("duplicate outbox lane " + lane.getName());

        this.lanes = List.copyOf(lanes);
    }

    public static OutboxLanes
    createDefault()
    {
        return
            new OutboxLanes(
                List.of(
                    new OutboxLane(
                        NOTIFICATION,
                        OutboxLaneMode.INCLUDE,
                        NOTIFICATION_EVENT_TYPES,
                        2,
                        50,
                        Duration.ofMillis(500)),
                    new OutboxLane(
                        DEFAULT,
                        OutboxLaneMode.EXCLUDE,
                        NOTIFICATION_EVENT_TYPES,
                        4,
                        100,
                        Duration.ofMillis(1000))));
    }

    public static OutboxLanes
    createDefault(IConfiguration configuration)
    {
        return createDefault().configure(configuration);
    }

    public OutboxLanes
    configure(IConfiguration configuration)
    {
        return
            new OutboxLanes(
                lanes
                    .stream()
                    .map(lane -> lane.configure(configuration))
                    .toList());
    }

    public List<OutboxLane>
    getLanes()
    {
        return lanes;
    }

    public List<OutboxLane>
    findLanes(String eventType)
    {
        return
            lanes
                .stream()
                .filter(lane -> lane.accepts(eventType))
                .toList();
    }
}

//////////////////////////////////////////////////////////////////////////////
