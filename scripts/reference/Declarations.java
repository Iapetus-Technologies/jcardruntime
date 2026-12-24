// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

/** Read class files as data. Never load vendor classes into the host JVM. */
public class Declarations {
    private static final int VISIBLE = Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED;

    public static void main(String[] args) throws Exception {
        for (int index = 0; index < args.length; index++) {
            try (var jar = new JarFile(args[index])) {
                for (var file : java.util.Collections.list(jar.entries())) {
                    String path = file.getName();
                    if (!path.endsWith(".class") || !path.startsWith("javacard/") && !path.startsWith("javacardx/")) continue;
                    var type = new ClassNode();
                    try (var input = jar.getInputStream(file)) {
                        new ClassReader(input).accept(type, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    }
                    String prefix = index + "\t" + type.name;
                    System.out.println(prefix + "\t" + type.access + " " + type.superName + " " + type.interfaces + " " + type.signature);
                    for (var field : type.fields) {
                        if ((field.access & VISIBLE) != 0) {
                            System.out.println(prefix + "." + field.name + ":" + field.desc + "\t" +
                                    field.access + " " + field.value + " " + field.signature);
                        }
                    }
                    for (var method : type.methods) {
                        if ((method.access & VISIBLE) != 0) {
                            System.out.println(prefix + "." + method.name + method.desc + "\t" +
                                    (method.access & ~Opcodes.ACC_NATIVE) + " " + method.exceptions + " " + method.signature);
                        }
                    }
                }
            }
        }
    }
}
