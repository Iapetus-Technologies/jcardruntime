// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.utils;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import pro.javacard.engine.JavaCardVersion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;

/** Generate declaration lists at build time. No reference JAR is needed on the applet runtime path. */
final class ApiIndex {
    private ApiIndex() { }

    static void generate(Path classes) throws IOException {
        var lib = classes.resolveSibling("sdk/lib");
        var output = Files.createDirectories(classes.resolve("META-INF/jcardruntime"));
        var runtime = new HashMap<String, ClassNode>();
        for (var version : JavaCardVersion.values()) {
            var api = new HashMap<String, ClassNode>();
            try (var jar = new JarFile(lib.resolve("api_classic-" + version.sdkVersion() + ".jar").toFile())) {
                for (var entry : java.util.Collections.list(jar.entries())) {
                    String path = entry.getName();
                    if (!path.endsWith(".class") || !(path.startsWith("javacard/") || path.startsWith("javacardx/"))) {
                        continue;
                    }
                    try (var stream = jar.getInputStream(entry)) {
                        read(new ClassReader(stream), api);
                    }
                    if (Files.exists(classes.resolve(path)) && !isStub(path)) {
                        read(new ClassReader(Files.readAllBytes(classes.resolve(path))), runtime);
                    }
                }
            }
            write(output.resolve(version.sdkVersion() + ".api"), api);
        }
        var legacy = new HashMap<String, ClassNode>();
        for (String name : new String[]{"api.jar", "contactless.jar"}) {
            try (var jar = new JarFile(classes.resolveSibling("imports").resolve(name).toFile())) {
                for (var entry : java.util.Collections.list(jar.entries())) {
                    if (entry.getName().startsWith("org/globalplatform/") && entry.getName().endsWith(".class")) {
                        try (var stream = jar.getInputStream(entry)) {
                            read(new ClassReader(stream), legacy);
                        }
                    }
                }
            }
        }
        write(output.resolve("gp-api-1.6.api"), legacy);
        var current = new HashMap<String, ClassNode>();
        try (var files = Files.walk(classes.resolve("org/globalplatform"))) {
            for (Path path : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                read(new ClassReader(Files.readAllBytes(path)), current);
            }
        }
        write(output.resolve("gp-api-1.8.api"), current);
        // These vendor method bodies return zero for all inputs until a proxy implements them.
        current.get("org/globalplatform/GPSystem").methods.removeIf(method ->
                method.name.equals("getCardInfo") || method.name.equals("getCardInfoLength"));
        var placeholders = Set.of("isCommunicationInterfaceEnabled", "getSecureElementType",
                "getHostDeviceUserInterfaceState", "launchHostDeviceApplication", "checkCommunicationInterfaceAccess");
        current.get("org/globalplatform/contactless/GPCLSystem").methods.removeIf(method -> placeholders.contains(method.name));
        runtime.putAll(current);
        write(output.resolve("runtime.api"), runtime);
    }

    // These SDK packages contain declarations only. Their generated exceptions are usable.
    private static boolean isStub(String path) {
        if (path.endsWith("Exception.class")) {
            return false;
        }
        return path.startsWith("javacard/framework/service/") || path.startsWith("javacardx/framework/")
                || path.startsWith("javacardx/biometry/") || path.startsWith("javacardx/biometry1toN/")
                || path.startsWith("javacardx/external/") || path.startsWith("javacardx/apdu/util/");
    }

    private static void read(ClassReader reader, Map<String, ClassNode> classes) {
        var node = new ClassNode();
        reader.accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        classes.put(node.name, node);
    }

    private static void write(Path destination, Map<String, ClassNode> classes) throws IOException {
        var symbols = new TreeSet<String>();
        for (var owner : classes.values()) {
            symbols.add(owner.name);
            members(owner.name, owner, classes, symbols);
        }
        Files.write(destination, symbols);
    }

    private static void members(String owner, ClassNode type, Map<String, ClassNode> classes, Set<String> symbols) {
        if (type == null) {
            return;
        }
        int visible = Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED;
        for (var method : type.methods) {
            if ((method.access & visible) != 0 && (!method.name.equals("<init>") || owner.equals(type.name))) {
                symbols.add(owner + "." + method.name + method.desc);
            }
        }
        for (var field : type.fields) {
            if ((field.access & visible) != 0) {
                symbols.add(owner + "." + field.name + ":" + field.desc);
                if (field.value instanceof Integer value) {
                    for (String prefix : new String[]{"ALG_", "TYPE_"}) {
                        if (field.name.startsWith(prefix)) {
                            symbols.add(owner + "." + prefix + "=" + value);
                            // Cipher.getInstance also dispatches the constants declared by AEADCipher.
                            if (owner.equals("javacardx/crypto/AEADCipher")) {
                                symbols.add("javacardx/crypto/Cipher." + prefix + "=" + value);
                            }
                        }
                    }
                }
            }
        }
        members(owner, classes.get(type.superName), classes, symbols);
        for (String parent : type.interfaces) {
            members(owner, classes.get(parent), classes, symbols);
        }
    }
}
