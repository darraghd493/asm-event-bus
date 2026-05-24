package me.darragh.event.bus.asm;

import me.darragh.event.Event;
import org.jetbrains.annotations.NotNull;

/**
 * Represents the master invoker that dispatches events to the correct listeners based on their assigned IDs (it's really just a large switch - lol).
 *
 * @author darraghd493
 * @since 0.0.1
 */
public abstract class MasterInvoker {
    public abstract void invoke(int id, @NotNull Event event);
}
