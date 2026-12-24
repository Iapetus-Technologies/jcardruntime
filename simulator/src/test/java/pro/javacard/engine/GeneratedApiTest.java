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
            "javacard/framework/JCSystem.getAttributes(Ljava/lang/Object;)S",
            "javacardx/framework/util/intx/JCint.makeIntArrayView([ISSSLjavacard/framework/Shareable;)[I",
            "javacard/framework/JCSystem.makeShortArrayView([SSSSLjavacard/framework/Shareable;)[S",
            "javacard/framework/JCSystem.makeBooleanArrayView([ZSSSLjavacard/framework/Shareable;)[Z",
            "javacard/framework/JCSystem.makeByteArrayView([BSSSLjavacard/framework/Shareable;)[B",
            "javacard/framework/JCSystem.makeArrayView(Ljava/lang/Object;SSSLjavacard/framework/Shareable;)Ljava/lang/Object;",
            "javacard/framework/JCSystem.isArrayView(Ljava/lang/Object;)Z",
            "javacard/security/KeyPair.genKeyPair(Ljavacard/security/AlgorithmParameterSpec;)V",
            "javacard/security/KeyBuilder.buildXECKey(Ljavacard/security/NamedParameterSpec;SZ)Ljavacard/security/Key;",
            "javacard/security/InitializedMessageDigest$OneShot.doIntermediateMessageDigest([BS)S",
            "javacard/security/MessageDigest.doIntermediateMessageDigest([BS)S",
            "javacard/security/MessageDigest$OneShot.doIntermediateMessageDigest([BS)S",
            "javacard/security/RandomData.getInstance(BZ)Ljavacard/security/RandomData;",
            "javacard/framework/AID.hashCode()I",
            "javacard/framework/AID.toString()Ljava/lang/String;",
            "javacard/security/KeyBuilder.getMemoryType(Ljavacard/security/Key;)B",
            "javacard/security/MessageDigest.isIntermediateMessageDigestSupported(B)Z",
            "javacard/framework/JCSystem.getAvailableMemory([BSB)V",
            "javacard/framework/APDU.getLogicalChannelEncoding()B");

    private static final Set<String> EXTRA_FIELDS = Set.of(
            "javacardx/crypto/Cipher.PAD_PKCS1_PSS_EXT_PARAMETERS", "javacardx/crypto/Cipher.PAD_PKCS1_OAEP_EXT_PARAMETERS",
            "javacard/framework/ISO7816.SW_AUTHENTICATION_METHOD_BLOCKED",
            "javacard/framework/APDU.LC_ENCODING_NO", "javacard/framework/APDU.LC_ENCODING_TYPE_4",
            "javacard/framework/APDU.LC_ENCODING_TYPE_4_TYPE_16",
            "javacard/framework/JCSystem.ATTR_READABLE_VIEW", "javacard/framework/JCSystem.ATTR_WRITABLE_VIEW",
            "javacard/security/KeyBuilder.ATTR_PRIVATE", "javacard/security/KeyBuilder.ATTR_PUBLIC",
            "javacard/security/KeyAgreement.ALG_EC_BDH_SECP256R1",
            "javacard/security/Signature.SIG_CIPHER_ECSDSA", "javacard/security/Signature.SIG_CIPHER_ECSDSA_OPTIMIZED",
            "javacard/security/Signature.SIG_CIPHER_EDDSA",
            "javacard/security/Signature.SIG_CIPHER_EDDSAPH",
            "javacard/security/Signature.SIG_CIPHER_EDDSA_ED25519",
            "javacard/security/Signature.SIG_CIPHER_EDDSA_ED448",
            "javacard/security/Signature.SIG_CIPHER_EDDSAPH_ED25519",
            "javacard/security/Signature.SIG_CIPHER_EDDSAPH_ED448",
            "javacard/security/KeyBuilder.TYPE_XEC", "javacard/security/KeyAgreement.ALG_XDH",
            "javacard/security/KeyBuilder.TYPE_GENERIC_SECRET", "javacard/security/KeyBuilder.ALG_TYPE_GENERIC_SECRET",
            "javacard/security/KeyBuilder.TYPE_ML_KEM", "javacard/security/KeyBuilder.TYPE_ML_DSA",
            "javacard/security/Signature.SIG_CIPHER_ML_DSA", "javacard/security/Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU",
            "javacard/security/Signature.SIG_CIPHER_ML_DSA_EXPAND_SEED",
            "javacard/security/Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED");

    @Test
    public void previewSurface() throws IOException {
        try (var api = new JarFile("target/imports/preview.jar")) {
            for (String type : Set.of("framework/JCSystem", "security/KeyBuilder", "security/Signature",
                    "security/KeyAgreement", "x/security/bdh/BDHKeyAgreement", "security/AlgorithmParameterSpec", "security/NamedParameterSpec", "x/crypto/kem/KEM",
                    "x/crypto/kem/KEM$Decapsulator", "x/crypto/kem/KEM$Encapsulator", "x/security/pqc/PQCKeyFactory",
                    "x/security/pqc/EncodableKey", "x/security/pqc/MLKEMPrivateKey", "x/security/pqc/MLKEMPublicKey",
                    "x/security/pqc/MLDSAPrivateKey", "x/security/pqc/MLDSAPublicKey")) {
                String name = (type.startsWith("x/") ? "javacard" : "javacard/") + type + ".class";
                try (var input = api.getInputStream(api.getJarEntry(name))) {
                    var expected = declarations(new ClassReader(input), false);
                    var host = new ClassReader(Files.readAllBytes(Path.of("target/runtime-classes", name)));
                    var actual = declarations(host, false);
                    if (Set.of("framework/JCSystem", "security/KeyBuilder", "security/Signature", "security/KeyAgreement").contains(type)) {
                        actual.removeAll(declarations(host, true));
                    }
                    actual.removeAll(expected);
                    assertEquals(actual, Set.of(), name + " " + actual);
                }
            }
        }
    }

    private static Set<String> declarations(ClassReader reader, boolean transformed) {
        var node = new ClassNode();
        reader.accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        var result = new TreeSet<String>();
        result.add(node.name + " " + node.access + " " + node.superName + " " + node.interfaces);
        for (var field : node.fields) {
            if (transformed && EXTRA_FIELDS.contains(node.name + "." + field.name)) {
                continue;
            }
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
    public void stableTargetIndexes() throws IOException {
        var output = Path.of("target/runtime-classes/META-INF/jcardruntime");
        for (var version : JavaCardVersion.values()) {
            String target = version.sdkVersion();
            var index = Set.copyOf(Files.readAllLines(output.resolve(target + ".api")));
            var expected = new TreeSet<String>();
            try (var jar = new JarFile("target/sdk/lib/api_classic-" + target + ".jar")) {
                for (var entry : Collections.list(jar.entries())) {
                    String path = entry.getName();
                    if (!path.endsWith(".class") || !path.startsWith("javacard")) {
                        continue;
                    }
                    try (var input = jar.getInputStream(entry)) {
                        expected.add(new ClassReader(input).getClassName());
                    }
                }
            }
            var actual = new TreeSet<String>();
            for (String symbol : index) {
                if (!symbol.contains(".")) {
                    actual.add(symbol);
                }
            }
            assertEquals(actual, expected, target);
        }
    }

    @Test
    public void memoryQueryExceptions() throws IOException {
        try (var jar = new JarFile("target/sdk/lib/api_classic-3.2.0.jar");
             var input = jar.getInputStream(jar.getJarEntry("javacard/framework/JCSystem.class"))) {
            String name = "javacard/framework/JCSystem.getAvailableMemory([BSB)V ";
            var reference = declarations(new ClassReader(input), false).stream()
                    .filter(symbol -> symbol.startsWith(name)).findFirst().orElseThrow();
            var host = Files.readAllBytes(Path.of("target/runtime-classes/javacard/framework/JCSystem.class"));
            assertEquals(declarations(new ClassReader(host), false).stream()
                    .filter(symbol -> symbol.startsWith(name)).findFirst().orElseThrow(), reference);
        }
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
                    var actual = new ClassReader(Files.readAllBytes(Path.of("target/runtime-classes", name)));
                    assertEquals(declarations(actual, true), declarations(new ClassReader(input), false), name);
                }
            }
        }
    }
}
