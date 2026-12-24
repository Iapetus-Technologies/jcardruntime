// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import com.licel.jcardsim.base.Simulator;
import javacard.security.CryptoException;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import pro.javacard.engine.JavaCardVersion;
import pro.javacard.engine.Preview;
import pro.javacard.engine.globalplatform.GlobalPlatformProfile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** Checks symbolic Java Card references before instrumentation, independently for each card. */
public final class AppletApi {
    private static final ConcurrentHashMap<String, Set<String>> INDEX = new ConcurrentHashMap<>();
    private final JavaCardVersion target;
    private final Preview preview;
    private final Set<String> declared;
    private final Set<String> runtime;

    private final GlobalPlatformProfile profile;
    private final Set<String> gpDeclared;

    public AppletApi(JavaCardVersion target) {
        this(target, GlobalPlatformProfile.CURRENT);
    }

    public AppletApi(JavaCardVersion target, GlobalPlatformProfile profile) {
        this(target, profile, Preview.NONE);
    }

    public AppletApi(JavaCardVersion target, GlobalPlatformProfile profile, Preview preview) {
        preview.validate(target);
        this.preview = preview;
        this.profile = profile;
        gpDeclared = profile == GlobalPlatformProfile.CURRENT ? Set.of() : index("gp-" + profile);
        this.target = target;
        declared = index(switch (preview) {
            case NONE -> target.sdkVersion();
            case FINAL -> "preview-final";
            case ALL -> "preview";
        });
        runtime = index("runtime");
    }

    private static Set<String> index(String name) {
        return INDEX.computeIfAbsent(name, key -> {
            String path = "/META-INF/jcardruntime/" + key + ".api";
            var stream = AppletApi.class.getResourceAsStream(path);
            if (stream == null) {
                throw new IllegalStateException("Missing API index " + path + ". Run a clean Maven build.");
            }
            try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                return reader.lines().collect(Collectors.toUnmodifiableSet());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    // javac inlines primitive algorithm identifiers. Check their values again at the factory.
    public static void checkIdentifier(String owner, String family, byte value) {
        var target = Simulator.currentVersion();
        if (!index(target.sdkVersion()).contains(owner + "." + family + "=" + value)) {
            CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
        }
    }

    // Check executable dependencies bundled alongside the entry point, including exposed applets.
    public void verify(Class<?> applet) {
        String name = applet.getName().replace('.', '/');
        var root = applet.getResource("/" + name + ".class");
        if (root == null) {
            throw new IllegalArgumentException("Missing applet bytes for " + name);
        }
        String url = root.toExternalForm();
        String location = url.substring(0, url.length() - name.length() - ".class".length());
        var pending = new java.util.ArrayDeque<String>();
        var visited = new HashSet<String>();
        pending.add(name);
        while (!pending.isEmpty()) {
            String dependency = pending.removeFirst();
            if (!visited.add(dependency)) {
                continue;
            }
            String resource = dependency + ".class";
            var path = applet.getResource("/" + resource);
            // An applet may ship its helpers in a separate JAR. Follow resources on
            // its own class path, without walking into host libraries from the parent.
            if (path == null) {
                continue;
            }
            if (!path.toExternalForm().equals(location + resource)) {
                var own = applet.getClassLoader() instanceof java.net.URLClassLoader loader
                        ? loader.findResource(resource) : null;
                if (own == null || !path.toExternalForm().equals(own.toExternalForm())) {
                    continue;
                }
            }
            try (var stream = path.openStream()) {
                pending.addAll(verify(stream.readAllBytes()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    public Set<String> verify(byte[] bytes) {
        var reader = new ClassReader(bytes);
        var references = new HashSet<String>();
        if (reader.getSuperName() != null) {
            references.add(reader.getSuperName());
        }
        // A writer keeps ASM visiting method bodies, annotations, handles and descriptors.
        var checker = new Remapper(Opcodes.ASM9) {
            private void check(String owner, String member) {
                boolean gp = owner.startsWith("org/globalplatform/");
                if (gp && profile == GlobalPlatformProfile.CURRENT) {
                    return;
                }
                if (!gp && !owner.startsWith("javacard/") && !owner.startsWith("javacardx/")) {
                    if (!member.isEmpty() && !owner.startsWith("java/") && !owner.startsWith("[")) {
                        references.add(owner);
                    }
                    return;
                }
                String symbol = owner + member;
                boolean available = (gp ? gpDeclared : declared).contains(symbol);
                if (!available || !runtime.contains(symbol)) {
                    String selected = gp ? "GlobalPlatform " + profile : "Java Card " + target + ", preview=" + preview;
                    String reason = available ? "not implemented by this simulator" : "outside target API";
                    throw new IllegalArgumentException(reader.getClassName().replace('/', '.') + " references "
                            + symbol.replace('/', '.') + " (" + reason + ", " + selected + ")");
                }
            }

            @Override
            public String map(String name) {
                check(name, "");
                return name;
            }

            @Override
            public String mapMethodName(String owner, String name, String descriptor) {
                check(owner, "." + name + descriptor);
                return name;
            }

            @Override
            public String mapFieldName(String owner, String name, String descriptor) {
                check(owner, "." + name + ":" + descriptor);
                return name;
            }
        };
        reader.accept(new ClassRemapper(new ClassWriter(0), checker), ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return references;
    }
}
