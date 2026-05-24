package me.darragh.event.bus.asm;

import me.darragh.event.Event;
import me.darragh.event.bus.EventListener;
import org.jetbrains.annotations.NotNull;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.util.concurrent.atomic.AtomicInteger;

public class MasterSwitchGenerator implements Opcodes {
    private final AsmClassLoader classLoader;
    private final AtomicInteger switchIdCounter = new AtomicInteger(0);

    public MasterSwitchGenerator(AsmClassLoader classLoader) {
        this.classLoader = classLoader;
    }

    public <T extends Event> MasterInvoker generateMasterSwitch(EventListener<T>[][] listenersArray) {
        if (listenersArray.length == 0) {
            return new MasterInvoker() {
                @Override
                public void invoke(int id, @NotNull Event event) {
                    // no-op
                }
            };
        }

        String internalName = "me/darragh/event/bus/asm/MasterSwitch_" + this.switchIdCounter.getAndIncrement();
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(V17, ACC_PUBLIC | ACC_FINAL, internalName, null, Type.getInternalName(MasterInvoker.class), null);

        // generate strongly typed fields for every listener
        for (int i = 0; i < listenersArray.length; i++) {
            if (listenersArray[i] == null) continue;
            for (int j = 0; j < listenersArray[i].length; j++) {
                cw.visitField(ACC_PRIVATE | ACC_FINAL, "l_" + i + "_" + j,
                              Type.getDescriptor(listenersArray[i][j].getClass()), null, null).visitEnd();
            }
        }

        // constructor
        // pull all the listeners from the 2d array into the fields
        MethodVisitor mv = cw.visitMethod(ACC_PUBLIC, "<init>", "([[Lme/darragh/event/bus/EventListener;)V", null, null);
        mv.visitCode();
        mv.visitVarInsn(ALOAD, 0);
        mv.visitMethodInsn(INVOKESPECIAL, Type.getInternalName(MasterInvoker.class), "<init>", "()V", false);

        for (int i = 0; i < listenersArray.length; i++) {
            if (listenersArray[i] == null) continue;
            for (int j = 0; j < listenersArray[i].length; j++) {
                mv.visitVarInsn(ALOAD, 0);
                mv.visitVarInsn(ALOAD, 1);
                pushInt(mv, i);
                mv.visitInsn(AALOAD);
                pushInt(mv, j);
                mv.visitInsn(AALOAD);
                mv.visitTypeInsn(CHECKCAST, Type.getInternalName(listenersArray[i][j].getClass()));
                mv.visitFieldInsn(PUTFIELD, internalName, "l_" + i + "_" + j,
                                  Type.getDescriptor(listenersArray[i][j].getClass()));
            }
        }
        mv.visitInsn(RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        // generate the switch method
        // the JIT should be able to optimise this very well due to the monomorphic call sites and lack of try-catch
        // whereas the previous stuff I wrote generated megamorphic call sites which are much, much harder for it to optimise
        mv = cw.visitMethod(ACC_PUBLIC | ACC_FINAL, "invoke", "(ILme/darragh/event/Event;)V", null, null);
        mv.visitCode();

        // prepare labels for switch
        int maxId = listenersArray.length - 1;
        Label[] labels = new Label[maxId + 1];
        for (int i = 0; i <= maxId; i++) {
            labels[i] = new Label();
        }
        Label defaultLabel = new Label();

        // load id + switch
        mv.visitVarInsn(ILOAD, 1);
        mv.visitTableSwitchInsn(0, maxId, defaultLabel, labels);

        // build case blocks
        for (int i = 0; i <= maxId; i++) {
            mv.visitLabel(labels[i]);
            if (listenersArray[i] != null) {
                for (int j = 0; j < listenersArray[i].length; j++) {
                    EventListener<T> listener = listenersArray[i][j];
                    String description = Type.getDescriptor(listener.getClass()),
                            internal = Type.getInternalName(listener.getClass());

                    mv.visitVarInsn(ALOAD, 0);
                    mv.visitFieldInsn(GETFIELD, internalName, "l_" + i + "_" + j, description);
                    mv.visitVarInsn(ALOAD, 2);

                    mv.visitMethodInsn(INVOKEVIRTUAL, internal, "invoke", "(Lme/darragh/event/Event;)V", false);
                }
            }
            mv.visitInsn(RETURN);
        }

        // fallback
        mv.visitLabel(defaultLabel);
        mv.visitInsn(RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        cw.visitEnd();

        try {
            Class<?> cls = this.classLoader.define(internalName.replace('/', '.'), cw.toByteArray());
            return (MasterInvoker) cls.getConstructor(EventListener[][].class).newInstance((Object) listenersArray);
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate master switch invoker", e);
        }
    }

    private static void pushInt(MethodVisitor mv, int value) {
        switch (value) {
            case -1 -> mv.visitInsn(ICONST_M1);
            case 0 -> mv.visitInsn(ICONST_0);
            case 1 -> mv.visitInsn(ICONST_1);
            case 2 -> mv.visitInsn(ICONST_2);
            case 3 -> mv.visitInsn(ICONST_3);
            case 4 -> mv.visitInsn(ICONST_4);
            case 5 -> mv.visitInsn(ICONST_5);
            default -> {
                if (value >= Byte.MIN_VALUE  && value <= Byte.MAX_VALUE)  mv.visitIntInsn(BIPUSH, value);
                else if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) mv.visitIntInsn(SIPUSH, value);
                else mv.visitLdcInsn(value);
            }
        }
    }
}
