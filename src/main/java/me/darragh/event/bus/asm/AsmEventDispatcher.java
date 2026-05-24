package me.darragh.event.bus.asm;

import lombok.extern.slf4j.Slf4j;
import me.darragh.event.Event;
import me.darragh.event.bus.EventDispatcher;
import me.darragh.event.bus.EventListener;
import me.darragh.event.bus.asm.cache.CachedAsmData;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.Opcodes;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MutableCallSite;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * An {@link EventDispatcher} implementation backed by ASM bytecode generation for high performance.
 *
 * @author darraghd493
 * @since 0.0.1
 */
@Slf4j
public class AsmEventDispatcher<T extends Event> implements EventDispatcher<T>, Opcodes {
    // TODO: Additional optimisations
    // I'm not getting the same ~8m ops/sec as my origin implementation, however the code was quite poorly written.
    // There is definitely room for improvement with this version.

    //region Value Computes
    private final ClassValue<Integer> eventIds = new ClassValue<>() {
        private final AtomicInteger idCounter = new AtomicInteger(0);
        @Override
        protected Integer computeValue(@NotNull Class<?> type) {
            return this.idCounter.getAndIncrement();
        }
    };

    private final ClassValue<CachedAsmData> clasSCache = new ClassValue<>() {
        @Override
        protected CachedAsmData computeValue(@NotNull Class<?> type) {
            return new CachedAsmData(type, listenerGenerator);
        }
    };
    //endregion

    private volatile EventListener<T>[][] listeners = new EventListener[0][]; // used for bookkeeping

    private final MutableCallSite masterInvokerCallSite;
    private final MethodHandle masterInvokerGetter;

    public AsmEventDispatcher() {
        MasterInvoker noOp = new MasterInvoker() {
            @Override
            public void invoke(int id, @NotNull Event event) {
                // no-op
            }
        };
        this.masterInvokerCallSite = new MutableCallSite(MethodHandles.constant(MasterInvoker.class, noOp));
        this.masterInvokerGetter = this.masterInvokerCallSite.dynamicInvoker();
    }

    private final AsmClassLoader classLoader = new AsmClassLoader(this.getClass().getClassLoader());
    private final AsmListenerGenerator listenerGenerator = new AsmListenerGenerator(this.classLoader);
    private final MasterSwitchGenerator masterSwitchGenerator = new MasterSwitchGenerator(this.classLoader);

    @Override
    public void registerObject(Object instance) {
        CachedAsmData cachedData = clasSCache.get(instance.getClass());

        //noinspection rawtypes
        for (Constructor<? extends EventListener> constructor : cachedData.listenerConstructors) {
            try {
                EventListener<T> listener = constructor.newInstance(instance);
                this.addListenerToArray(listener);
            } catch (Exception e) {
                log.error("Failed to instantiate ASM listener for {}", instance.getClass(), e);
            }
        }

        for (Field field : cachedData.fields) {
            try {
                EventListener<T> listener = (EventListener<T>) field.get(instance);
                if (listener != null) {
                    this.addListenerToArray(listener);
                }
            } catch (IllegalAccessException e) {
                log.error("Unable to access field: {}", field.getName(), e);
            }
        }
    }

    @Override
    public void registerListener(EventListener<? extends T> listener) {
        this.addListenerToArray(listener);
    }

    @Override
    public synchronized void unregisterObject(Object instance) {
        for (int i = 0; i < this.listeners.length; i++) {
            EventListener<T>[] arr = this.listeners[i];
            if (arr != null) {
                EventListener<T>[] newArr = Arrays.stream(arr)
                        .filter(l -> {
                            //noinspection rawtypes
                            if (l instanceof AsmGeneratedListener asmListener) {
                                return asmListener.getInstance() != instance;
                            }
                            return true;
                        })
                        .toArray(EventListener[]::new);

                this.listeners[i] = newArr.length == 0 ? null : newArr;
            }
        }
        updateMasterInvoker();
    }

    @Override
    public synchronized void unregisterListener(EventListener<? extends T> listener) {
        int id = this.eventIds.get(listener.getEventType());
        if (id < this.listeners.length) {
            EventListener<T>[] arr = this.listeners[id];
            if (arr != null) {
                EventListener<T>[] newArr = Arrays.stream(arr)
                        .filter(l -> !l.equals(listener))
                        .toArray(EventListener[]::new);

                this.listeners[id] = newArr.length == 0 ? null : newArr;
            }
        }
        updateMasterInvoker();
    }

    @Override
    public void invoke(T event) {
        int id = this.eventIds.get(event.getClass());
        try {
            ((MasterInvoker) this.masterInvokerGetter.invokeExact()).invoke(id, event);
        } catch (Throwable t) {
            if (t instanceof RuntimeException) throw (RuntimeException) t;
            if (t instanceof Error) throw (Error) t;
            throw new RuntimeException("Exception in master invoker", t);
        }
    }

    @Override
    public <U extends T> boolean testFor(Class<U> eventClass) {
        int id = this.eventIds.get(eventClass);
        // the chain might not be built yet
        // so we need to check the listeners
        return id < this.listeners.length && this.listeners[id] != null;
    }

    private synchronized void addListenerToArray(@NotNull EventListener<? extends T> listener) {
        int id = this.eventIds.get(listener.getEventType());
        if (id >= this.listeners.length) {
            int newSize = Math.max(this.listeners.length * 2, id + 1);
            this.listeners = Arrays.copyOf(this.listeners, newSize);
        }

        EventListener<T>[] arr = this.listeners[id], newArr;

        if (arr == null) {
            newArr = new EventListener[1];
            newArr[0] = (EventListener<T>) listener;
        } else {
            newArr = Arrays.copyOf(arr, arr.length + 1);
            newArr[arr.length] = (EventListener<T>) listener;
            Arrays.sort(newArr, Comparator.comparingInt(l -> l.getPriority().value()));
        }

        this.listeners[id] = newArr;
        updateMasterInvoker();
    }

    private void updateMasterInvoker() {
        MasterInvoker newInvoker = this.masterSwitchGenerator.generateMasterSwitch(this.listeners);
        this.masterInvokerCallSite.setTarget(MethodHandles.constant(MasterInvoker.class, newInvoker));
        MutableCallSite.syncAll(new MutableCallSite[]{this.masterInvokerCallSite});
    }
}