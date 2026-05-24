package me.darragh.event.bus.asm;

import me.darragh.event.bus.EventListener;
import me.darragh.event.bus.Listener;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Handles the generation of listener classes for methods annotated with {@link Listener}.
 *
 * @author darraghd493
 * @since 1.0.0
 */
public class AsmListenerGenerator implements Opcodes {
    private final AsmClassLoader classLoader;
    private final AtomicInteger classIdCounter = new AtomicInteger(0);

    public AsmListenerGenerator(@NotNull AsmClassLoader classLoader) {
        this.classLoader = classLoader;
    }

    @SuppressWarnings("rawtypes")
    public Constructor<? extends EventListener> generateListenerClass(@NotNull Method method) {
        Listener annotation = method.getAnnotation(Listener.class);
        Class<?> eventType = method.getParameterTypes()[0],
                targetType = method.getDeclaringClass();

        String generatedName = Type.getInternalName(targetType) + "$AsmListener_" + classIdCounter.getAndIncrement();
        String targetInternalName = Type.getInternalName(targetType),
                eventInternalName = Type.getInternalName(eventType);

        String targetDescription = "L" + targetInternalName + ";",
                eventDescription = "L" + eventInternalName + ";";

        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);

        // public final class GeneratedListener implements AsmGeneratedListener {
        // ...
        cw.visit(V17, ACC_PUBLIC | ACC_FINAL, generatedName, null, "java/lang/Object",
                new String[]{Type.getInternalName(AsmGeneratedListener.class)});

        cw.visitField(ACC_PRIVATE | ACC_FINAL, "instance", targetDescription, null, null).visitEnd();

        // constructor
        MethodVisitor mv = cw.visitMethod(ACC_PUBLIC, "<init>", "(" + targetDescription + ")V", null, null);
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitVarInsn(ALOAD, 0);
        mv.visitVarInsn(ALOAD, 1);
        mv.visitFieldInsn(PUTFIELD, generatedName, "instance", targetDescription);
        mv.visitInsn(RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // invoke
        // typed field load, no try-catch
        mv = cw.visitMethod(ACC_PUBLIC | ACC_FINAL, "invoke", "(Lme/darragh/event/Event;)V", null, null);
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, generatedName, "instance", targetDescription);
        mv.visitVarInsn(ALOAD, 1);
        mv.visitTypeInsn(CHECKCAST, eventInternalName);

        int invokeOpcode = targetType.isInterface() ? INVOKEINTERFACE : INVOKEVIRTUAL;
        mv.visitMethodInsn(invokeOpcode, targetInternalName, method.getName(),
                "(" + eventDescription + ")V", targetType.isInterface());

        mv.visitInsn(RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // getPriority
        mv = cw.visitMethod(ACC_PUBLIC | ACC_FINAL, "getPriority", "()Lme/darragh/event/bus/EventPriority;", null, null);
        mv.visitCode();
        mv.visitFieldInsn(GETSTATIC, "me/darragh/event/bus/EventPriority",
                annotation.priority().name(), "Lme/darragh/event/bus/EventPriority;");
        mv.visitInsn(ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // getEventType
        mv = cw.visitMethod(ACC_PUBLIC | ACC_FINAL, "getEventType", "()Ljava/lang/Class;", null, null);
        mv.visitCode();
        mv.visitLdcInsn(Type.getType(eventType));
        mv.visitInsn(ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // getInstance
        mv = cw.visitMethod(ACC_PUBLIC | ACC_FINAL, "getInstance", "()Ljava/lang/Object;", null, null);
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitFieldInsn(GETFIELD, generatedName, "instance", targetDescription);
        mv.visitInsn(ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        cw.visitEnd();

        try {
            Class<?> generatedClass = classLoader.define(generatedName.replace('/', '.'), cw.toByteArray());
            return generatedClass.asSubclass(EventListener.class).getConstructor(targetType);
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate ASM class for method " + method.getName(), e);
        }
    }
}
