//////////////////////////////////////////////////////////////////////////////
// OutboxLane.java
//////////////////////////////////////////////////////////////////////////////

package strata.outbox.server.domain;

import strata.foundation.core.configuration.IConfiguration;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;

public
class OutboxLane
{
    private final String         name;
    private final OutboxLaneMode mode;
    private final Set<String>    eventTypes;
    private final int            threads;
    private final int            batchSize;
    private final Duration       pollInterval;

    public static final String   PROPERTY_PREFIX = "strata.outbox.lanes.";

    public
    OutboxLane(
        String         name,
        OutboxLaneMode mode,
        Set<String>    eventTypes,
        int            threads,
        int            batchSize,
        Duration       pollInterval)
    {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("lane name must not be blank");

        if (threads < 1)
            throw new IllegalArgumentException("lane " + name + ": threads must be at least 1");

        if (batchSize < 1)
            throw new IllegalArgumentException("lane " + name + ": batch size must be at least 1");

        if (pollInterval == null || pollInterval.isNegative() || pollInterval.isZero())
            throw new IllegalArgumentException("lane " + name + ": poll interval must be positive");

        this.name         = name;
        this.mode         = Objects.requireNonNull(mode);
        this.eventTypes   = Set.copyOf(eventTypes);
        this.threads      = threads;
        this.batchSize    = batchSize;
        this.pollInterval = pollInterval;
    }

    public String
    getName()
    {
        return name;
    }

    public OutboxLaneMode
    getMode()
    {
        return mode;
    }

    public Set<String>
    getEventTypes()
    {
        return eventTypes;
    }

    public int
    getThreads()
    {
        return threads;
    }

    public int
    getBatchSize()
    {
        return batchSize;
    }

    public Duration
    getPollInterval()
    {
        return pollInterval;
    }

    public boolean
    isInclude()
    {
        return mode == OutboxLaneMode.INCLUDE;
    }

    public boolean
    accepts(String eventType)
    {
        return eventTypes.contains(eventType) == isInclude();
    }

    public OutboxLane
    configure(IConfiguration configuration)
    {
        return
            new OutboxLane(
                name,
                mode,
                eventTypes,
                getInt(configuration,"threads",threads),
                getInt(configuration,"batch-size",batchSize),
                Duration.ofMillis(
                    getLong(configuration,"poll-interval-ms",pollInterval.toMillis())));
    }

    @Override
    public String
    toString()
    {
        return
            "OutboxLane[" + name + "," + mode + "," + eventTypes +
            ",threads=" + threads + ",batchSize=" + batchSize +
            ",pollInterval=" + pollInterval + "]";
    }

    private int
    getInt(IConfiguration configuration,String setting,int defaultValue)
    {
        return Math.toIntExact(getLong(configuration,setting,defaultValue));
    }

    private long
    getLong(IConfiguration configuration,String setting,long defaultValue)
    {
        String key   = PROPERTY_PREFIX + name + "." + setting;
        String value = configuration.getProperty(key,Long.toString(defaultValue));

        try
        {
            return Long.parseLong(value.trim());
        }
        catch (NumberFormatException e)
        {
            throw new IllegalArgumentException(key + " must be a whole number: " + value,e);
        }
    }
}

//////////////////////////////////////////////////////////////////////////////
