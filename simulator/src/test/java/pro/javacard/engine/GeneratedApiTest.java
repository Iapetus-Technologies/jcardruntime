// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;

import static org.testng.Assert.assertEquals;

/** Compare the transformed host API to the baseline before packaging. */
public class GeneratedApiTest {
    private static final int VISIBLE = Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED;
    private static final Set<String> EXTENSIONS = Set.of(
            "javacard/framework/AID.hashCode()I",
            "javacard/framework/AID.toString()Ljava/lang/String;",
            "javacard/security/KeyBuilder.getMemoryType(Ljavacard/security/Key;)B",
            "javacard/security/MessageDigest.isIntermediateMessageDigestSupported(B)Z",
            "javacard/framework/JCSystem.getAvailableMemory([BSB)V",
            "javacard/framework/APDU.getLogicalChannelEncoding()B");

    private static Set<String> declarations(ClassReader reader, boolean transformed) {
        var node = new ClassNode();
        reader.accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        var result = new TreeSet<String>();
        result.add(node.name + " " + node.access + " " + node.superName + " " + node.interfaces);
        for (var field : node.fields) {
            if ((field.access & VISIBLE) != 0) {
                result.add(field.name + ":" + field.desc + " " + field.access + " " + field.value);
            }
        }
        for (var method : node.methods) {
            String name = node.name + "." + method.name + method.desc;
            if ((method.access & VISIBLE) != 0 && !(transformed && EXTENSIONS.contains(name))) {
                result.add(name + " " + (method.access & ~Opcodes.ACC_NATIVE) + " " + method.exceptions);
            }
        }
        return result;
    }

    @Test
    public void classic305() throws IOException {
        try (var api = new JarFile("target/sdk/lib/api_classic-3.0.5.jar")) {
            for (var entry : Collections.list(api.entries())) {
                String name = entry.getName();
                if (!name.endsWith(".class") || !(name.startsWith("javacard/") || name.startsWith("javacardx/"))) {
                    continue;
                }
                try (var input = api.getInputStream(entry)) {
                    var actual = new ClassReader(Files.readAllBytes(Path.of("target/classes", name)));
                    assertEquals(declarations(actual, true), declarations(new ClassReader(input), false), name);
                }
            }
        }
    }
}
