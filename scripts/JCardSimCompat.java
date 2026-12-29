// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import static org.objectweb.asm.Opcodes.ACC_SYNTHETIC;

/** Build an opt-in test JAR. Both JVM descriptors link, but javac sees only the byte[] overload. */
public class JCardSimCompat {
    public static void main(String[] args) throws Exception {
        var source = Path.of("tool/target/jcardruntime.jar");
        var output = source.resolveSibling("jcardruntime-jcardsim.jar");
        var temp = Files.createTempFile(source.getParent(), "compat-", ".jar");
        try {
            Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING);
            try (var zip = FileSystems.newFileSystem(temp)) {
                var path = zip.getPath("/com/licel/jcardsim/utils/AIDUtil.class");
                var type = new ClassNode();
                new ClassReader(Files.readAllBytes(path)).accept(type, 0);
                var argument = "(Ljavacard/framework/AID;)";
                var original = type.methods.stream().filter(m -> m.name.equals("select")
                        && m.desc.equals(argument + "Lapdu4j/core/CommandAPDU;")).findFirst().orElseThrow();
                original.access |= ACC_SYNTHETIC;
                var bytes = type.methods.stream().filter(m -> m.name.equals("selectBytes")
                        && m.desc.equals(argument + "[B")).findFirst().orElseThrow();
                var writer = new ClassWriter(0);
                // Add an alias without changing the bytecode of either existing method.
                var alias = new MethodNode(bytes.access, "select", bytes.desc, null, null);
                bytes.accept(alias);
                type.methods.add(alias);
                type.accept(writer);
                Files.write(path, writer.toByteArray());
            }
            Files.move(temp, output, StandardCopyOption.REPLACE_EXISTING);
            System.out.println(output);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
