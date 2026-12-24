// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.AdviceAdapter;

// Redirect primitive array operations for views and journal persistent writes.
final class TransactionInterceptor extends ClassVisitor {
    TransactionInterceptor(ClassVisitor next) {
        super(Opcodes.ASM9, next);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
        var delegate = super.visitMethod(access, name, descriptor, signature, exceptions);
        return new AdviceAdapter(Opcodes.ASM9, delegate, access, name, descriptor) {
            private boolean initialized;

            @Override
            protected void onMethodEnter() {
                // Constructors may write synthetic fields before super() with an uninitialized receiver.
                initialized = true;
            }

            @Override
            public void visitFieldInsn(int opcode, String owner, String field, String desc) {
                if (initialized && (opcode == PUTFIELD || opcode == PUTSTATIC) && Type.getType(desc).getSize() == 1) {
                    if (desc.startsWith("L") || desc.startsWith("[")) {
                        checkReference();
                    }
                    if (opcode == PUTFIELD) {
                        // receiver, value -> receiver, value, receiver
                        mv.visitInsn(DUP2);
                        mv.visitInsn(POP);
                    } else {
                        mv.visitInsn(ACONST_NULL);
                    }
                    mv.visitLdcInsn(Type.getObjectType(owner));
                    mv.visitLdcInsn(field);
                    mv.visitMethodInsn(INVOKESTATIC, BytecodeUtils.SIMULATOR, "__beforeField",
                            "(Ljava/lang/Object;Ljava/lang/Class;Ljava/lang/String;)V", false);
                }
                super.visitFieldInsn(opcode, owner, field, desc);
            }

            private void checkReference() {
                mv.visitInsn(DUP);
                mv.visitMethodInsn(INVOKESTATIC, BytecodeUtils.SIMULATOR, "__checkReference", "(Ljava/lang/Object;)V", false);
            }

            private static final String VIEWS = "com/licel/jcardsim/base/ArrayViews";

            @Override
            public void visitTypeInsn(int opcode, String type) {
                if (opcode == CHECKCAST || opcode == INSTANCEOF) {
                    mv.visitInsn(DUP);
                    mv.visitMethodInsn(INVOKESTATIC, VIEWS, "checkContext", "(Ljava/lang/Object;)V", false);
                }
                super.visitTypeInsn(opcode, type);
            }

            @Override
            public void visitInsn(int opcode) {
                if (opcode == BALOAD || opcode == BASTORE || opcode == SALOAD || opcode == SASTORE
                        || opcode == IALOAD || opcode == IASTORE) {
                    if (opcode == BALOAD || opcode == SALOAD || opcode == IALOAD) {
                        super.visitMethodInsn(INVOKESTATIC, VIEWS, "load", "(Ljava/lang/Object;I)I", false);
                    } else {
                        super.visitMethodInsn(INVOKESTATIC, VIEWS, "store", "(Ljava/lang/Object;II)V", false);
                    }
                    return;
                }
                if (opcode == AASTORE) {
                    checkReference();
                }
                if (opcode == AALOAD || opcode == ARRAYLENGTH) {
                    if (opcode == ARRAYLENGTH) {
                        mv.visitInsn(DUP);
                    } else {
                        mv.visitInsn(DUP2);
                        mv.visitInsn(POP);
                    }
                    mv.visitMethodInsn(INVOKESTATIC, VIEWS, "checkLength", "(Ljava/lang/Object;)V", false);
                }
                if (opcode == AASTORE) {
                    // Move the single-slot value below the array and index, then restore the order.
                    mv.visitInsn(DUP_X2);
                    mv.visitInsn(POP);
                    mv.visitInsn(DUP2);
                    mv.visitInsn(ICONST_1);
                    mv.visitMethodInsn(INVOKESTATIC, BytecodeUtils.SIMULATOR, "__beforeArray", "(Ljava/lang/Object;II)V", false);
                    mv.visitInsn(DUP2_X1);
                    mv.visitInsn(POP2);
                }
                super.visitInsn(opcode);
            }
        };
    }
}
