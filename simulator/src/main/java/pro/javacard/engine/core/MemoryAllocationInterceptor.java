// SPDX-FileCopyrightText: 2025 Martin Paljak <martin@martinpaljak.net>
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Utility class to intercept all "new byte[int]" calls and replace them with "Simulator.allocate(int)"
// Setting the legacy jcardruntime marker requires explicit opt-in.
public class MemoryAllocationInterceptor extends ClassVisitor {
    private static final Logger log = LoggerFactory.getLogger(MemoryAllocationInterceptor.class);

    private final boolean marker;

    public MemoryAllocationInterceptor(ClassVisitor classVisitor, boolean marker) {
        super(Opcodes.ASM9, classVisitor);
        this.marker = marker;
    }

    @Override
    public FieldVisitor visitField(int access, String name, String descriptor,
                                   String signature, Object value) {
        // Check if this is a "public static boolean jcardruntime" field
        if (marker && name.equals("jcardruntime") &&
                descriptor.equals("Z") &&
                (access & Opcodes.ACC_PUBLIC) != 0 &&
                (access & Opcodes.ACC_STATIC) != 0) {
            log.info("Setting magic jcardruntime field to true");
            // Force the value to true (represented as 1 for boolean)
            return super.visitField(access, name, descriptor, signature, 1);
        }
        return super.visitField(access, name, descriptor, signature, value);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String descriptor,
                                     String signature, String[] exceptions) {
        MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
        return new ByteArrayMethodVisitor(mv);
    }

    private static class ByteArrayMethodVisitor extends MethodVisitor {

        public ByteArrayMethodVisitor(MethodVisitor methodVisitor) {
            super(Opcodes.ASM9, methodVisitor);
        }

        private void checkSize(int width) {
            super.visitInsn(Opcodes.DUP);
            super.visitInsn(width);
            super.visitMethodInsn(Opcodes.INVOKESTATIC, BytecodeUtils.SIMULATOR, "__checkAllocation", "(II)V", false);
        }

        private void trackArray() {
            super.visitInsn(Opcodes.DUP);
            super.visitMethodInsn(Opcodes.INVOKESTATIC, BytecodeUtils.SIMULATOR, "__trackArray", "(Ljava/lang/Object;)V", false);
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            if (opcode == Opcodes.ANEWARRAY) {
                checkSize(Opcodes.ICONST_2);
                super.visitTypeInsn(opcode, type);
                trackArray();
                return;
            }
            super.visitTypeInsn(opcode, type);
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            if (opcode == Opcodes.NEWARRAY) {
                if (operand == Opcodes.T_INT) {
                    checkSize(Opcodes.ICONST_4);
                    super.visitIntInsn(opcode, operand);
                    trackArray();
                    return;
                }
                String method = null;
                String desc = null;
                if (operand == Opcodes.T_BYTE) {
                    method = "__allocate_bytes";
                    desc = "(I)[B";
                } else if (operand == Opcodes.T_BOOLEAN) {
                    method = "__allocate_booleans";
                    desc = "(I)[Z";
                } else if (operand == Opcodes.T_SHORT) {
                    method = "__allocate_shorts";
                    desc = "(I)[S";
                }

                if (method != null) {
                    log.trace("Intercepting new array {}", method);
                    super.visitMethodInsn(Opcodes.INVOKESTATIC, BytecodeUtils.SIMULATOR, method, desc, false);
                    return;
                }
            }
            super.visitIntInsn(opcode, operand);
        }
    }
}
