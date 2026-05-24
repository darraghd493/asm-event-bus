package me.darragh.event.bus.asm.cache;

import me.darragh.event.bus.EventListener;
import me.darragh.event.bus.Listener;
import me.darragh.event.bus.asm.AsmListenerGenerator;
import me.darragh.event.helper.DispatcherHelper;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Arrays;

/**
 * A simple data class to cache the results of ASM generation for a given class.
 *
 * @author darraghd493
 * @since 0.0.1
 */
public class CachedAsmData {
    @SuppressWarnings("rawtypes")
    public final Constructor<? extends EventListener>[] listenerConstructors;
    public final Field[] fields;

    public CachedAsmData(@NotNull Class<?> clazz, @NotNull AsmListenerGenerator generator) {
        this.listenerConstructors = Arrays.stream(clazz.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Listener.class))
                .peek(m -> DispatcherHelper.validateModifiers(m.getName(), m.getModifiers(), false))
                .map(generator::generateListenerClass)
                .toArray(Constructor[]::new);

        this.fields = Arrays.stream(clazz.getDeclaredFields())
                .filter(f -> EventListener.class.isAssignableFrom(f.getType()) && f.isAnnotationPresent(Listener.class))
                .peek(f -> {
                    DispatcherHelper.validateModifiers(f.getName(), f.getModifiers(), true);
                    if (!f.canAccess(null)) f.setAccessible(true);
                })
                .toArray(Field[]::new);
    }
}
