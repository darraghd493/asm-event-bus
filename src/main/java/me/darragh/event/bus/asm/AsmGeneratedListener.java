package me.darragh.event.bus.asm;

import me.darragh.event.Event;
import me.darragh.event.bus.EventListener;
import org.jetbrains.annotations.NotNull;

/**
 * @author darraghd493
 * @since 0.0.1
 */
public interface AsmGeneratedListener<T extends Event> extends EventListener<T> {
    @NotNull Object getInstance();
}
