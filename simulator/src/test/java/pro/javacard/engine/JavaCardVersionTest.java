// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine;

import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.*;
import javacard.security.CryptoException;
import org.testng.annotations.Test;

import javax.tools.ToolProvider;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Random;

import static org.testng.Assert.*;
import static pro.javacard.engine.JavaCardVersion.*;

public class JavaCardVersionTest {
    private static final AID AID = AIDUtil.create("01020304050607");

    // Compile with exactly one vendor API, never the simulator or the test class path.
    private static URLClassLoader compile(JavaCardVersion version, String body) throws Exception {
        return compile(Path.of("target/sdk/lib/api_classic-" + version.sdkVersion() + ".jar"), body);
    }

    private static URLClassLoader compile(Path api, String body) throws Exception {
        return compile(api, body, "");
    }

    private static URLClassLoader compile(Path api, String body, String extra) throws Exception {
        Path dir = Files.createTempDirectory(Path.of("target"), "jc-fixture-");
        Path java = dir.resolve("Probe.java");
        Files.writeString(java, """
                package fixture;
                import javacard.framework.*;
                import javacard.security.*;
                import javacardx.apdu.ExtendedLength;
                public class Probe extends Applet implements ExtendedLength {
                    public static boolean jcardruntime;
                    private byte[] data = new byte[5200];
                    private byte[] counter = JCSystem.makeTransientByteArray((short)1, JCSystem.CLEAR_ON_RESET);
                    public static void install(byte[] b, short off, byte len) { new Probe().register(); }
                    public void process(APDU apdu) {
                        if (selectingApplet()) return;
                        byte[] buf = apdu.getBuffer();
                        %s
                    }
                }
                """.formatted(body).replace("import javacardx.apdu.ExtendedLength;",
                        "import javacardx.apdu.ExtendedLength;" + (api.endsWith("preview.jar")
                                ? "import javacardx.security.pqc.*; import javacardx.crypto.kem.KEM;" : "")) + extra + (body.contains("Helper.read") ? """
                class Helper {
                    static byte read(APDU apdu) { return apdu.getLogicalChannelEncoding(); }
                }
                """ : ""));
        assertEquals(ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-proc:none", "-classpath", api.toString(), "-d", dir.toString(), java.toString()), 0);
        return new URLClassLoader(new URL[]{dir.toUri().toURL()}, JavaCardVersionTest.class.getClassLoader());
    }

    private static JavaCardEngine card(JavaCardVersion target, ClassLoader loader) {
        return new JavaCardEngine.Builder().withClassLoader(loader).withJavaCardVersion(target).build();
    }

    private static Class<? extends Applet> probe(ClassLoader loader) throws Exception {
        return loader.loadClass("fixture.Probe").asSubclass(Applet.class);
    }

    @Test
    public void versionAndApiBoundaries() throws Exception {
        assertEquals(JavaCardEngine.create().javaCardVersion(), JC_3_0_5);
        expectThrows(IllegalArgumentException.class, () -> JavaCardVersion.parse("3.2-preview"));
        for (var version : values()) {
            assertEquals(JavaCardVersion.parse(version.toString()), version);
            assertEquals(JavaCardVersion.parse(version.sdkVersion()), version);
            String feature = switch (version) {
                case JC_3_0_4 -> "buf[2] = (byte)new UserException().getReason();";
                case JC_3_0_5 -> "buf[2] = (byte)(SensitiveArrays.isIntegritySensitiveArraysSupported() ? 1 : 0);";
                case JC_3_1 -> """
                        Key key = KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
                        buf[2] = (byte)(KeyBuilder.getMemoryType(key) == JCSystem.MEMORY_TYPE_PERSISTENT ? 0 : 1);
                        """;
                case JC_3_2 -> """
                        short[] words = new short[2];
                        JCSystem.getAvailableMemory(words, (short)0, JCSystem.MEMORY_TYPE_PERSISTENT);
                        JCSystem.getAvailableMemory(buf, (short)3, JCSystem.MEMORY_TYPE_PERSISTENT);
                        buf[2] = (byte)(apdu.getLogicalChannelEncoding() == APDU.LC_ENCODING_NO
                            && MessageDigest.isIntermediateMessageDigestSupported(MessageDigest.ALG_SHA_256)
                            && Util.getShort(buf, (short)3) == words[0] && Util.getShort(buf, (short)5) == words[1] ? 0 : 1);
                        """;
            };
            try (var loader = compile(version, feature + """
                    Util.setShort(buf, (short)0, JCSystem.getVersion());
                    apdu.setOutgoingAndSend((short)0, (short)3);
                    """)) {
                var applet = probe(loader);
                for (var target : values()) {
                    var engine = card(target, loader);
                    if (target.compareTo(version) < 0) {
                        var failure = expectThrows(IllegalArgumentException.class, () -> engine.installApplet(AID, applet));
                        assertTrue(failure.getMessage().contains("outside target API"), failure.getMessage());
                        expectThrows(IllegalArgumentException.class, () -> engine.installExposedApplet(AID, applet));
                        continue;
                    }
                    engine.installApplet(AID, applet);
                    try (var session = engine.connect()) {
                        assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                        var result = session.transmit(new CommandAPDU(0x80, 1, 0, 0, 3));
                        assertEquals(result.getSW(), 0x9000);
                        assertEquals(result.getData(), new byte[]{3, (byte) target.versionWord(), 0});
                    }
                }
            }
        }
    }

    @Test
    public void previewBoundaries() throws Exception {
        String factory = "javacardx.security.pqc.PQCKeyFactory.buildKey((short)1282, (short)0);";
        String inlined = """
                try {
                    Signature.getInstance((byte)0, (byte)21, (byte)0, false);
                } catch (CryptoException e) {
                    if (e.getReason() == CryptoException.NO_SUCH_ALGORITHM) ISOException.throwIt((short)0x6A81);
                    throw e;
                }
                """;
        try (var symbolic = compile(Path.of("target/imports/preview.jar"), factory);
             var numeric = compile(JC_3_0_5, inlined)) {
            for (var target : values()) {
                for (var preview : Preview.values()) {
                    var builder = new JavaCardEngine.Builder().withJavaCardVersion(target).withPreview(preview);
                    if (target != JC_3_2 && preview != Preview.NONE) {
                        expectThrows(IllegalArgumentException.class, builder::build);
                        continue;
                    }
                    var card = builder.withClassLoader(symbolic).build();
                    var applet = probe(symbolic);
                    if (preview != Preview.ALL) {
                        var error = expectThrows(IllegalArgumentException.class, () -> card.installApplet(AID, applet));
                        assertTrue(error.getMessage().contains("outside target API"), error.getMessage());
                    } else {
                        runProbe(card, symbolic, 0x9000);
                    }
                    runProbe(builder.withClassLoader(numeric).build(), numeric, preview == Preview.ALL ? 0x9000 : 0x6A81);
                }
            }
        }
    }

    private static void runProbe(JavaCardEngine card, ClassLoader loader, int status) throws Exception {
        card.installApplet(AID, probe(loader));
        try (var session = card.connect()) {
            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
            assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0)).getSW(), status);
        }
    }

    @Test
    public void seedAndExternalMu() throws Exception {
        try (var loader = compile(Path.of("target/imports/preview.jar"), """
                short alg = NamedParameterSpec.ML_DSA_65;
                short zero = 0;
                PublicKey pub = (PublicKey) javacardx.security.pqc.PQCKeyFactory.buildKey(alg, zero);
                PrivateKey seed = (PrivateKey) javacardx.security.pqc.PQCKeyFactory.buildKey(alg,
                    (short)(KeyBuilder.ATTR_PRIVATE | javacardx.security.pqc.PQCKeyFactory.ATTR_SEED));
                javacardx.security.pqc.PQCKeyFactory.generateKeyPair(pub, seed);
                Signature sign = Signature.getInstance((byte)0, Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU_EXPAND_SEED,
                    (byte)0, false);
                sign.init(seed, Signature.MODE_SIGN);
                short size = sign.sign(data, zero, (short)64, data, (short)64);
                seed.clearKey();
                try { sign.sign(data, zero, (short)64, data, (short)64); ISOException.throwIt((short)0x6F01); }
                catch (CryptoException e) { if (e.getReason() != CryptoException.UNINITIALIZED_KEY) throw e; }
                Signature verify = Signature.getInstance((byte)0, Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU, (byte)0, false);
                verify.init(pub, Signature.MODE_VERIFY);
                if (size != 3309 || !verify.verify(data, zero, (short)64, data, (short)64, size)) ISOException.throwIt((short)0x6F02);
                data[0]++;
                if (verify.verify(data, zero, (short)64, data, (short)64, size)) ISOException.throwIt((short)0x6F03);
                try { verify.verify(data, zero, (short)63, data, (short)64, size); ISOException.throwIt((short)0x6F04); }
                catch (CryptoException e) { if (e.getReason() != CryptoException.ILLEGAL_VALUE) throw e; }
                """)) {
            runProbe(new JavaCardEngine.Builder().withJavaCardVersion(JC_3_2).withPreview(Preview.ALL)
                    .withClassLoader(loader).build(), loader, 0x9000);
        }
    }

    private static void previewProbe(String body) throws Exception {
        try (var loader = compile(Path.of("target/imports/preview.jar"), body)) {
            runProbe(new JavaCardEngine.Builder().withJavaCardVersion(JC_3_2).withPreview(Preview.ALL)
                    .withClassLoader(loader).build(), loader, 0x9000);
        }
    }

    @Test
    public void previewKeys() throws Exception {
        previewProbe("""
                short z = 0;
                for (short name : new short[]{1281,1282,1283,1793,1794,1795}) {
                    PublicKey pub = (PublicKey) PQCKeyFactory.buildKey(name,z);
                    PrivateKey seed = (PrivateKey) PQCKeyFactory.buildKey(name,(short)0xc000);
                    PrivateKey priv = (PrivateKey) PQCKeyFactory.buildKey(name,KeyBuilder.ATTR_PRIVATE);
                    if (priv.isInitialized()) ISOException.throwIt((short)0x6f01);
                    new KeyPair(pub,seed).genKeyPair();
                    PQCKeyFactory.generateKeyPair(seed,null,priv);
                    for (Key key : new Key[]{pub,seed,priv}) {
                        EncodableKey enc = (EncodableKey) key;
                        short n = enc.getEncodingLength();
                        if (enc.getEncoded(data,(short)3) != n+3) ISOException.throwIt((short)0x6f02);
                        JCSystem.beginTransaction();
                        key.clearKey();
                        JCSystem.abortTransaction();
                        if (!key.isInitialized()) ISOException.throwIt((short)0x6f03);
                        key.clearKey();
                        JCSystem.beginTransaction();
                        enc.setEncoded(data,(short)3,n);
                        JCSystem.abortTransaction();
                        if (key.isInitialized()) ISOException.throwIt((short)0x6f04);
                        enc.setEncoded(data,(short)3,n);
                        try { enc.setEncoded(data,z,(short)(n-1)); ISOException.throwIt((short)0x6f05); }
                        catch (CryptoException e) { if (e.getReason()!=CryptoException.ILLEGAL_VALUE) throw e; }
                    }
                    short n = ((EncodableKey)pub).getEncoded(data,z);
                    if (priv instanceof MLKEMPrivateKey) {
                        if (((MLKEMPrivateKey)seed).getPublicKey(data,n)!=2*n
                            || Util.arrayCompare(data,z,data,n,n)!=0) ISOException.throwIt((short)0x6f06);
                    }
                    JCSystem.beginTransaction();
                    new KeyPair(pub,priv).genKeyPair();
                    JCSystem.abortTransaction();
                    ((EncodableKey)pub).getEncoded(data,n);
                    if (Util.arrayCompare(data,z,data,n,n)!=0) ISOException.throwIt((short)0x6f07);
                    PQCKeyFactory.generateKeyPair(pub,priv);
                    ((EncodableKey)pub).getEncoded(data,n);
                    if (Util.arrayCompare(data,z,data,n,n)==0) ISOException.throwIt((short)0x6f08);
                    pub.clearKey(); seed.clearKey(); priv.clearKey();
                    Util.arrayFillNonAtomic(data,z,(short)data.length,(byte)0);
                }
                """);
    }

    @Test
    public void previewKem() throws Exception {
        previewProbe("""
                short z = 0;
                for (short name = 1281; name <= 1283; name++) {
                    NamedParameterSpec spec = NamedParameterSpec.getInstance(name);
                    PublicKey pub = (PublicKey) PQCKeyFactory.buildKey(name,z);
                    PrivateKey seed = (PrivateKey) PQCKeyFactory.buildKey(name,(short)0xc000);
                    PrivateKey priv = (PrivateKey) PQCKeyFactory.buildKey(name,KeyBuilder.ATTR_PRIVATE);
                    PQCKeyFactory.generateKeyPair(pub,seed);
                    PQCKeyFactory.generateKeyPair(seed,pub,priv);
                    KEM both = KEM.getInstance(KEM.ALG_ML_KEM,spec,(short)0x1003);
                    KEM.Encapsulator send = (KEM.Encapsulator) both;
                    KEM.Decapsulator receive = (KEM.Decapsulator) both;
                    KEM plain = KEM.getInstance(KEM.ALG_ML_KEM,spec,KEM.MODE_DECAPSULATION);
                    if (plain instanceof KEM.Encapsulator ||
                        KEM.getInstance(KEM.ALG_ML_KEM,spec,KEM.MODE_ENCAPSULATION) instanceof KEM.Decapsulator)
                        ISOException.throwIt((short)0x6f11);
                    short ct = send.encapsulate(pub,data,(short)100,data,z);
                    if (ct!=send.cipherTextSize() || receive.sharedSecretSize()!=32 ||
                        receive.decapsulate(seed,data,(short)100,data,(short)32)!=32 ||
                        Util.arrayCompare(data,z,data,(short)32,(short)32)!=0) ISOException.throwIt((short)0x6f12);
                    try { ((KEM.Decapsulator)plain).decapsulate(seed,data,(short)100,data,z); ISOException.throwIt((short)0x6f13); }
                    catch (CryptoException e) { if (e.getReason()!=CryptoException.ILLEGAL_VALUE) throw e; }
                    data[100] ^= 1;
                    receive.decapsulate(priv,data,(short)100,data,(short)32);
                    if (Util.arrayCompare(data,z,data,(short)32,(short)32)==0) ISOException.throwIt((short)0x6f14);
                    try { receive.decapsulate(priv,data,(short)(data.length-ct+1),data,z); ISOException.throwIt((short)0x6f15); }
                    catch (ArrayIndexOutOfBoundsException expected) {}
                    short n = ((EncodableKey)pub).getEncoded(data,(short)2000);
                    GenericSecretKey g = (GenericSecretKey)KeyBuilder.buildKey(KeyBuilder.TYPE_GENERIC_SECRET,(short)128,false);
                    AESKey a = (AESKey)KeyBuilder.buildKey(KeyBuilder.TYPE_AES,(short)128,false);
                    send.encapsulate(data,(short)2000,(short)(n-2000),data,(short)100,g,(short)4,(short)20);
                    if (receive.decapsulate(priv,data,(short)100,a,(short)4,(short)20)!=16) ISOException.throwIt((short)0x6f16);
                    g.getKey(data,z); a.getKey(data,(short)16);
                    if (Util.arrayCompare(data,z,data,(short)16,(short)16)!=0) ISOException.throwIt((short)0x6f17);
                    try { send.encapsulate(data,z,(short)8,data,z,data,z); ISOException.throwIt((short)0x6f18); }
                    catch (CryptoException e) { if (e.getReason()!=CryptoException.ILLEGAL_VALUE) throw e; }
                    try { KEM.getInstance(KEM.ALG_ML_KEM,spec,(short)0x1001); ISOException.throwIt((short)0x6f19); }
                    catch (CryptoException e) { if (e.getReason()!=CryptoException.ILLEGAL_VALUE) throw e; }
                    g.clearKey(); a.clearKey(); seed.clearKey(); priv.clearKey();
                    Util.arrayFillNonAtomic(data,z,(short)data.length,(byte)0);
                }
                """);
    }

    @Test
    public void previewSignatures() throws Exception {
        previewProbe("""
                short z = 0, pos = 300, len = 64;
                for (short name = 1793; name <= 1795; name++) {
                    PublicKey pub = (PublicKey) PQCKeyFactory.buildKey(name,z);
                    PrivateKey seed = (PrivateKey) PQCKeyFactory.buildKey(name,(short)0xc000);
                    PrivateKey priv = (PrivateKey) PQCKeyFactory.buildKey(name,KeyBuilder.ATTR_PRIVATE);
                    PQCKeyFactory.generateKeyPair(pub,seed);
                    PQCKeyFactory.generateKeyPair(seed,pub,priv);
                    for (byte alg=21;alg<=24;alg++) {
                        Signature sig = Signature.getInstance((byte)0,alg,(byte)0,false);
                        PrivateKey k = alg>=23 ? seed : priv;
                        boolean mu = alg==22 || alg==24;
                        if (mu) {
                            sig.init(k,Signature.MODE_SIGN);
                            try { sig.update(data,z,len); ISOException.throwIt((short)0x6f21); }
                            catch (CryptoException e) { if (e.getReason()!=CryptoException.ILLEGAL_USE) throw e; }
                        } else {
                            sig.init(k,Signature.MODE_SIGN,data,z,(short)255);
                            sig.update(data,z,len);
                        }
                        short size = sig.sign(data,z,len,data,pos);
                        if (size!=sig.getLength()) ISOException.throwIt((short)0x6f22);
                        if (mu) sig.init(pub,Signature.MODE_VERIFY);
                        else sig.init(pub,Signature.MODE_VERIFY,data,z,(short)255);
                        short n = mu ? len : (short)128;
                        if (!sig.verify(data,z,n,data,pos,size)) ISOException.throwIt((short)0x6f23);
                        data[pos] ^= 1;
                        if (sig.verify(data,z,n,data,pos,size)) ISOException.throwIt((short)0x6f24);
                        Signature.OneShot one = Signature.OneShot.open((byte)0,alg,(byte)0);
                        one.init(k,Signature.MODE_SIGN);
                        size = one.sign(data,z,len,data,pos);
                        one.init(pub,Signature.MODE_VERIFY);
                        if (!one.verify(data,z,len,data,pos,size)) ISOException.throwIt((short)0x6f25);
                        one.close();
                        try { one.getLength(); ISOException.throwIt((short)0x6f26); }
                        catch (CryptoException e) { if (e.getReason()!=CryptoException.ILLEGAL_USE) throw e; }
                    }
                    seed.clearKey(); priv.clearKey();
                }
                """);
    }

    @Test
    public void dhKem() throws Exception {
        previewProbe("""
                short z = 0;
                short[] ids = {4099,4100,4101,259,516};
                short[] bits = {256,384,521,255,448};
                short[] lengths = {65,97,133,32,56};
                short[] secrets = {32,48,64,32,64};
                for (short i=0;i<5;i++) {
                    NamedParameterSpec spec = NamedParameterSpec.getInstance(ids[i]);
                    KEM both;
                    try {
                        both = KEM.getInstance(KEM.ALG_DHKEM,spec,(short)3);
                    } catch (CryptoException e) {
                        if (EXPECT_DH || e.getReason()!=CryptoException.NO_SUCH_ALGORITHM) throw e;
                        continue;
                    }
                    if (!EXPECT_DH) ISOException.throwIt((short)0x6f30);
                    KeyPair pair;
                    if (i<3) pair = new KeyPair(KeyPair.ALG_EC_FP,bits[i]);
                    else pair = new KeyPair((PublicKey)KeyBuilder.buildXECKey(spec,KeyBuilder.ATTR_PUBLIC,false),
                            (PrivateKey)KeyBuilder.buildXECKey(spec,KeyBuilder.ATTR_PRIVATE,false));
                    pair.genKeyPair();
                    KEM.Encapsulator send = (KEM.Encapsulator)both;
                    KEM.Decapsulator receive = (KEM.Decapsulator)both;
                    short n = send.encapsulate(pair.getPublic(),data,(short)200,data,z);
                    if (n!=lengths[i] || send.sharedSecretSize()!=secrets[i] ||
                            receive.decapsulate(pair.getPrivate(),data,(short)200,data,(short)80)!=secrets[i] ||
                            Util.arrayCompare(data,z,data,(short)80,secrets[i])!=0)
                        ISOException.throwIt((short)(0x6f31+i));
                    if (i<3) ((ECPublicKey)pair.getPublic()).getW(data,(short)400);
                    else ((XECKey)pair.getPublic()).getEncoded(data,(short)400);
                    send.encapsulate(data,(short)400,n,data,(short)200,data,z);
                    receive.decapsulate(pair.getPrivate(),data,(short)200,data,(short)80);
                    if (Util.arrayCompare(data,z,data,(short)80,secrets[i])!=0) ISOException.throwIt((short)0x6f36);
                    pair.getPrivate().clearKey();
                    Util.arrayFillNonAtomic(data,z,(short)data.length,(byte)0);
                }
                """.replace("EXPECT_DH", Boolean.toString(Runtime.version().feature() >= 21)));
    }

    @Test
    public void finalPreviewAlgorithms() throws Exception {
        try (var loader = compile(Path.of("target/imports/preview-final.jar"), """
                try {
                    javacardx.security.bdh.BDHKeyAgreement bdh = (javacardx.security.bdh.BDHKeyAgreement)
                        KeyAgreement.getInstance(KeyAgreement.ALG_EC_BDH_SECP256R1,false);
                    ISOException.throwIt((short)0x6f41);
                } catch (CryptoException e) { if (e.getReason()!=CryptoException.NO_SUCH_ALGORITHM) throw e; }
                for (byte alg : new byte[]{Signature.SIG_CIPHER_ECSDSA,Signature.SIG_CIPHER_ECSDSA_OPTIMIZED}) {
                    try { Signature.getInstance(MessageDigest.ALG_SHA_256,alg,(byte)0,false); ISOException.throwIt((short)0x6f42); }
                    catch (CryptoException e) { if (e.getReason()!=CryptoException.NO_SUCH_ALGORITHM) throw e; }
                }
                """)) {
            for (var target : values()) {
                var engine = card(target, loader);
                var applet = probe(loader);
                expectThrows(IllegalArgumentException.class, () -> engine.installApplet(AID, applet));
            }
            for (var preview : new Preview[]{Preview.FINAL, Preview.ALL}) {
                runProbe(new JavaCardEngine.Builder().withJavaCardVersion(JC_3_2).withPreview(preview)
                        .withClassLoader(loader).build(), loader, 0x9000);
            }
        }
    }

    @Test
    public void previewKeyLifetime() throws Exception {
        try (var loader = compile(Path.of("target/imports/preview.jar"), """
                if (Keys.values == null) Keys.setup();
                if (buf[1]==2) {
                    JCSystem.beginTransaction();
                    Keys.values[0].clearKey();
                    ISOException.throwIt((short)0x6f50);
                }
                for (short i=0;i<3;i++) {
                    if (KeyBuilder.getMemoryType(Keys.values[i])!=i) ISOException.throwIt((short)0x6f51);
                    buf[i] = (byte)(Keys.values[i].isInitialized() ? 1 : 0);
                }
                apdu.setOutgoingAndSend((short)0,(short)3);
                """, """
                class Keys {
                    static Key[] values;
                    static void setup() {
                        values = new Key[3];
                        for (byte i=0;i<3;i++) {
                            short name = NamedParameterSpec.ML_KEM_512;
                            values[i] = PQCKeyFactory.buildKey(name,(short)(0xc000 | i));
                            PQCKeyFactory.generateKeyPair((PublicKey)PQCKeyFactory.buildKey(name,i),(PrivateKey)values[i]);
                        }
                    }
                }
                """)) {
            var engine = new JavaCardEngine.Builder().withJavaCardVersion(JC_3_2).withPreview(Preview.ALL)
                    .withClassLoader(loader).build();
            engine.installApplet(AID, probe(loader));
            var read = new CommandAPDU(0x80, 1, 0, 0, 3);
            try (var session = engine.connect("T=1", true)) {
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(read).getData(), new byte[]{1,1,1});
                assertEquals(session.transmit(new CommandAPDU(0x80, 2, 0, 0)).getSW(), 0x6f50);
                assertEquals(session.transmit(read).getData(), new byte[]{1,1,1});
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(read).getData(), new byte[]{1,1,0});
            }
            try (var session = engine.connect()) {
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(read).getData(), new byte[]{1,0,0});
            }
        }
    }

    @Test
    public void byteViews() throws Exception {
        try (var loader = compile(JC_3_1, """
                short zero = 0, one = 1, two = 2, three = 3;
                byte[] a = (byte[])JCSystem.makeArrayView(data, one, three, three, null);
                byte[] b = JCSystem.makeByteArrayView(data, two, three, three, null);
                if (a.length != 3 || !JCSystem.isArrayView(a) || JCSystem.isArrayView(data)) ISOException.throwIt((short)0x6F01);
                a[0] = 7;
                Util.setShort(a, one, (short)0x0809);
                Util.arrayCopy(a, zero, b, zero, three);
                if (data[1] != 7 || a[1] != 7 || b[1] != 8 || b[2] != 9) ISOException.throwIt((short)0x6F02);
                JCSystem.beginTransaction();
                b[0] = 1;
                Util.arrayCopy(b, zero, a, zero, three);
                JCSystem.abortTransaction();
                if (Util.getShort(a, zero) != 0x0707 || b[1] != 8) ISOException.throwIt((short)0x6F03);
                byte[] read = JCSystem.makeByteArrayView(b, one, one, one, null);
                byte[] write = JCSystem.makeByteArrayView(a, zero, one, two, null);
                Util.arrayCopyNonAtomic(read, zero, write, zero, one);
                if (data[1] != 8) ISOException.throwIt((short)0x6F04);
                try { read[0] = 1; ISOException.throwIt((short)0x6F05); } catch (SecurityException expected) {}
                try { data = a; ISOException.throwIt((short)0x6F06); } catch (SecurityException expected) {}
                try { data[0] = write[0]; ISOException.throwIt((short)0x6F07); } catch (SecurityException expected) {}
                try { a[3] = 1; ISOException.throwIt((short)0x6F08); } catch (ArrayIndexOutOfBoundsException expected) {}
                try { JCSystem.makeArrayView(read, zero, one, three, null); ISOException.throwIt((short)0x6F09); }
                catch (SecurityException expected) {}
                """)) {
            runProbe(card(JC_3_1, loader), loader, 0x9000);
        }
    }

    private static void stable(JavaCardVersion first, String source) throws Exception {
        try (var loader = compile(first, source)) {
            var type = probe(loader);
            var previous = values()[first.ordinal() - 1];
            var failure = expectThrows(IllegalArgumentException.class, () -> card(previous, loader).installApplet(AID, type));
            assertTrue(failure.getMessage().contains("outside target API"), failure.getMessage());
            runProbe(card(first, loader), loader, 0x9000);
            if (first == JC_3_1) {
                runProbe(card(JC_3_2, loader), loader, 0x9000);
            }
        }
    }

    @Test
    public void primitiveViewsAndBuffers() throws Exception {
        stable(JC_3_1, """
                short z = 0, one = 1, two = 2, rw = 3;
                short[] words = new short[4];
                short[] view = JCSystem.makeShortArrayView(words, one, two, rw, null);
                JCSystem.getAvailableMemory(view, z, JCSystem.MEMORY_TYPE_TRANSIENT_RESET);
                if (words[2] != view[1]) ISOException.throwIt((short)0x6F01);
                view[1] = 333;
                int[] ints = javacardx.framework.util.intx.JCint.makeTransientIntArray(two, JCSystem.CLEAR_ON_RESET);
                int[] slice = javacardx.framework.util.intx.JCint.makeIntArrayView(ints,one,one,rw,null);
                slice[0] = 1234567;
                if (ints[1] != 1234567 || JCSystem.getAttributes(slice) != rw) ISOException.throwIt((short)0x6F0A);
                try { JCSystem.getAttributes(ints); ISOException.throwIt((short)0x6F0B); }
                catch (SystemException e) { if (e.getReason() != SystemException.ILLEGAL_VALUE) throw e; }
                boolean[] bits = JCSystem.makeTransientBooleanArray(two, JCSystem.CLEAR_ON_RESET);
                boolean[] flags = JCSystem.makeBooleanArrayView(bits, one, one, two, null);
                flags[0] = true;
                if (words[2] != 333 || !bits[1] || JCSystem.isTransient(flags) != JCSystem.CLEAR_ON_RESET) ISOException.throwIt((short)0x6F02);
                try { bits[0] = flags[0]; ISOException.throwIt((short)0x6F03); } catch (SecurityException expected) {}
                javacardx.framework.nio.ByteBuffer b = javacardx.framework.nio.ByteBuffer.wrap(data, 3, 6);
                b.order(javacardx.framework.nio.ByteOrder.LITTLE_ENDIAN).putInt(0x12345678);
                if (b.position() != 7 || b.limit() != 9 || data[3] != 0x78) ISOException.throwIt((short)0x6F04);
                b.slice().putShort((short)0x1234);
                if (data[7] != 0x12 || b.getShort() != 0x3412) ISOException.throwIt((short)0x6F05);
                try { b.get(); ISOException.throwIt((short)0x6F06); } catch (javacardx.framework.nio.BufferUnderflowException expected) {}
                try { b.put((byte)1); ISOException.throwIt((short)0x6F07); } catch (javacardx.framework.nio.BufferOverflowException expected) {}
                try { b.asReadOnlyBuffer().put(0,(byte)1); ISOException.throwIt((short)0x6F08); } catch (javacardx.framework.nio.ReadOnlyBufferException expected) {}
                JCSystem.beginTransaction();
                b.putInt(3, 0);
                JCSystem.abortTransaction();
                if (b.getInt(3) != 0x12345678) ISOException.throwIt((short)0x6F09);
                """);
    }

    @Test
    public void counterAndTime() throws Exception {
        stable(JC_3_1, """
                short z = 0, one = 1;
                for (short size = 1; size <= 8; size++) {
                    javacardx.security.util.MonotonicCounter c = javacardx.security.util.MonotonicCounter.getInstance(size, JCSystem.MEMORY_TYPE_PERSISTENT);
                    JCSystem.beginTransaction();
                    c.incrementBy(one);
                    JCSystem.abortTransaction();
                    if (c.get(data, one) != 1 + size || data[size] != 1) ISOException.throwIt((short)0x6F01);
                    Util.arrayFillNonAtomic(data,z,size,(byte)-1);
                    c.setValue(data,z,size);
                    try { c.incrementBy(one); ISOException.throwIt((short)0x6F02); } catch (ArithmeticException expected) {}
                    if (!c.equalsMax()) ISOException.throwIt((short)0x6F03);
                }
                javacardx.framework.time.TimeDuration time = javacardx.framework.time.TimeDuration.getInstance(
                    JCSystem.MEMORY_TYPE_PERSISTENT, (short)-1, javacardx.framework.time.TimeDuration.SECONDS);
                time.plus((short)50, javacardx.framework.time.TimeDuration.MILLIS);
                if (time.toBytes(data,one,(short)2,javacardx.framework.time.TimeDuration.MILLIS) != 3
                    || Util.getShort(data,one) != -950) ISOException.throwIt((short)0x6F04);
                Util.arrayFillNonAtomic(data,z,(short)8,(byte)-1);
                data[0] = 127;
                time.set(data,z,(short)8,javacardx.framework.time.TimeDuration.MICROS);
                try { time.plus(one,javacardx.framework.time.TimeDuration.MICROS); ISOException.throwIt((short)0x6F05); }
                catch (ArithmeticException expected) {}
                if (time.isNegative()) ISOException.throwIt((short)0x6F06);
                """);
    }

    @Test
    public void resourcesAndUptime() throws Exception {
        try (var loader = compile(JC_3_1, """
                try {
                    Resources r = Resources.getResources();
                    byte[] v = r.getView((short)7, (short)1, (short)2);
                    if (v.length != 2 || v[0] != 22 || r.getSize((short)7) != 3) ISOException.throwIt((short)0x6F01);
                    try { v[0] = 0; ISOException.throwIt((short)0x6F02); } catch (SecurityException expected) {}
                    try { r.getView((short)7,(short)2,(short)2); ISOException.throwIt((short)0x6F03); } catch (java.io.IOException expected) {}
                    try { r.getSize((short)6); ISOException.throwIt((short)0x6F04); } catch (java.io.IOException expected) {}
                } catch (java.io.IOException e) { ISOException.throwIt((short)0x6F05); }
                javacardx.framework.time.TimeDuration t = javacardx.framework.time.TimeDuration.getInstance(JCSystem.MEMORY_TYPE_TRANSIENT_RESET);
                javacardx.framework.time.SysTime.uptime(t);
                t.toBytes(buf,(short)0,(short)2,javacardx.framework.time.TimeDuration.MICROS);
                apdu.setOutgoingAndSend((short)0,(short)2);
                """)) {
            var dir = Path.of(loader.getURLs()[0].toURI()).resolve("fixture/javacard-resources");
            Files.write(Files.createDirectories(dir).resolve("7.bin"), new byte[]{11, 22, 33});
            var now = new java.util.concurrent.atomic.AtomicLong();
            var engine = new JavaCardEngine.Builder().withClassLoader(loader).withJavaCardVersion(JC_3_1)
                    .withNanoClock(now::get).build();
            engine.installApplet(AID, probe(loader));
            for (int us : new int[]{123, 4}) {
                now.addAndGet(us * 1000L);
                try (var session = engine.connect("T=1", true)) {
                    assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                    var result = session.transmit(new CommandAPDU(0x80, 1, 0, 0, 2));
                    assertEquals(result.getSW(), 0x9000, Integer.toHexString(result.getSW()) + " us " + us);
                    assertEquals(result.getData(), new byte[]{0, (byte) us});
                }
            }
            assertEquals(((com.licel.jcardsim.base.Simulator) engine).resourceBytes(), 3);
        }
    }

    @Test
    public void secretAndDigest() throws Exception {
        stable(JC_3_1, """
                GenericSecretKey key = (GenericSecretKey)KeyBuilder.buildKey(KeyBuilder.TYPE_GENERIC_SECRET,(short)128,false);
                data[0] = 33;
                key.setKey(data,(short)0,(short)1);
                if (key.getKey(data,(short)1) != 1 || data[1] != 33) ISOException.throwIt((short)0x6F01);
                key.clearKey();
                if (key.isInitialized()) ISOException.throwIt((short)0x6F02);
                """);
        stable(JC_3_2, """
                RandomData.getInstance(RandomData.ALG_SECURE_RANDOM,true).nextBytes(data,(short)0,(short)4);
                MessageDigest md = MessageDigest.getInstance(MessageDigest.ALG_SHA_256,false);
                md.update(data,(short)0,(short)3);
                if (md.doIntermediateMessageDigest(data,(short)4) != 32) ISOException.throwIt((short)0x6F01);
                md.doFinal(data,(short)3,(short)1,data,(short)36);
                md.doFinal(data,(short)0,(short)4,data,(short)68);
                md.doFinal(data,(short)0,(short)3,data,(short)100);
                InitializedMessageDigest.OneShot once = InitializedMessageDigest.OneShot.open(MessageDigest.ALG_SHA_256);
                try {
                    once.doFinal(data,(short)0,(short)3,data,(short)140);
                    if (Util.arrayCompare(data,(short)4,data,(short)140,(short)32) != 0) ISOException.throwIt((short)0x6F04);
                    try { once.doIntermediateMessageDigest(data,(short)140); ISOException.throwIt((short)0x6F03); }
                    catch (CryptoException e) { if (e.getReason() != CryptoException.ILLEGAL_USE) throw e; }
                } finally { once.close(); }
                if (Util.arrayCompare(data,(short)36,data,(short)68,(short)32) != 0 ||
                    Util.arrayCompare(data,(short)4,data,(short)100,(short)32) != 0) ISOException.throwIt((short)0x6F02);
                """);
    }

    public static class Channels extends Applet implements MultiSelectable {
        private final byte[] transientState = JCSystem.makeTransientByteArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
        private byte calls;

        public static void install(byte[] bytes, short off, byte len) {
            new Channels().register();
        }

        @Override
        public boolean select(boolean alreadyActive) {
            calls = (byte) (alreadyActive ? 2 : 3);
            return true;
        }

        @Override
        public void deselect(boolean stillActive) {
            calls = (byte) (stillActive ? 4 : 5);
        }

        @Override
        public void deselect() {
            calls = 6;
        }

        @Override
        public void process(APDU apdu) {
            if (selectingApplet()) {
                return;
            }
            byte[] b = apdu.getBuffer();
            b[0] = APDU.getCLAChannel();
            b[1] = JCSystem.getAssignedChannel();
            b[2] = apdu.getLogicalChannelEncoding();
            b[3] = calls;
            b[4] = ++transientState[0];
            apdu.setOutgoingAndSend((short) 0, (short) 5);
        }
    }

    @Test
    public void channels() {
        for (int count : new int[]{4, 20}) {
            var engine = new JavaCardEngine.Builder().withJavaCardVersion(JC_3_2).withLogicalChannels(count).build();
            var other = AIDUtil.create("01020304050701");
            engine.installApplet(AID, Channels.class);
            engine.installApplet(other, Channels.class);
            byte last = (byte) (count - 1);
            byte cla = (byte) (count == 4 ? 3 : 0x4F);
            byte encoding = (byte) (count == 4 ? 1 : 2);
            try (var session = engine.connect("T=1", true)) {
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(new CommandAPDU(0, 0x70, 0, 0, 1)).getData(), new byte[]{1});
                assertEquals(session.transmit(new CommandAPDU(0, 0x70, 0, last)).getSW(), 0x9000);
                assertEquals(session.transmit(new CommandAPDU(cla, 0xA4, 4, 0, AIDUtil.bytes(AID))).getSW(), 0x9000);
                assertEquals(session.transmit(new CommandAPDU(cla, 1, 0, 0, 5)).getData(), new byte[]{last, last, encoding, 2, 1});
                assertEquals(session.transmit(new CommandAPDU(0, 0x70, 0x80, last)).getSW(), 0x9000);
                assertEquals(session.transmit(new CommandAPDU(cla, 1, 0, 0, 5)).getSW(), 0x6881);
                assertEquals(session.transmit(new CommandAPDU(0, 1, 0, 0, 5)).getData(), new byte[]{0, 0, encoding, 4, 2});
                assertEquals(session.transmit(AIDUtil.select(other)).getSW(), 0x9000);
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(new CommandAPDU(0, 1, 0, 0, 5)).getData(), new byte[]{0, 0, encoding, 6, 1});
            }
            try (var session = engine.connect()) {
                assertEquals(session.transmit(new CommandAPDU(1, 1, 0, 0, 5)).getSW(), 0x6881);
            }
        }
    }

    @Test
    public void curveKeys() throws Exception {
        stable(JC_3_1, """
                short[] names = { NamedParameterSpec.X25519, NamedParameterSpec.X448, NamedParameterSpec.ED25519, NamedParameterSpec.ED448 };
                for (short i = 0; i < 4; i++) {
                    NamedParameterSpec spec = NamedParameterSpec.getInstance(names[i]);
                    PublicKey pub = (PublicKey)KeyBuilder.buildXECKey(spec, KeyBuilder.ATTR_PUBLIC, false);
                    PrivateKey priv = (PrivateKey)KeyBuilder.buildXECKey(spec, KeyBuilder.ATTR_PRIVATE, false);
                    new KeyPair(pub,priv).genKeyPair();
                    if (i < 2) {
                        PublicKey b = (PublicKey)KeyBuilder.buildXECKey(spec, KeyBuilder.ATTR_PUBLIC, false);
                        PrivateKey s = (PrivateKey)KeyBuilder.buildXECKey(spec, KeyBuilder.ATTR_PRIVATE, false);
                        new KeyPair(b,s).genKeyPair();
                        KeyAgreement a = KeyAgreement.getInstance(KeyAgreement.ALG_XDH,false);
                        short n = ((XECKey)b).getEncoded(data,(short)0);
                        a.init(priv);
                        a.generateSecret(data,(short)0,n,data,(short)100);
                        ((XECKey)pub).getEncoded(data,(short)0);
                        a.init(s);
                        a.generateSecret(data,(short)0,n,data,(short)200);
                        if (Util.arrayCompare(data,(short)100,data,(short)200,n) != 0) ISOException.throwIt((short)0x6F01);
                    } else {
                        for (byte which = Signature.SIG_CIPHER_EDDSA; which <= Signature.SIG_CIPHER_EDDSAPH; which++) {
                            Signature sig = Signature.getInstance((byte)0,which,(byte)0,false);
                            sig.init(priv,Signature.MODE_SIGN);
                            short n = sig.sign(data,(short)0,(short)3,data,(short)10);
                            sig.init(pub,Signature.MODE_VERIFY);
                            if (!sig.verify(data,(short)0,(short)3,data,(short)10,n)) ISOException.throwIt((short)0x6F02);
                            data[1]++;
                            if (sig.verify(data,(short)0,(short)3,data,(short)10,n)) ISOException.throwIt((short)0x6F03);
                        }
                    }
                }
                """);
    }

    @Test
    public void hkdf() throws Exception {
        String params = """
                class Params implements javacardx.security.derivation.KDFHmacSpec {
                    public byte getAlgorithm() { return Signature.ALG_HMAC_SHA_256; }
                    public byte[] getSecret() {
                        byte[] ikm = new byte[22];
                        Util.arrayFillNonAtomic(ikm,(short)0,(short)22,(byte)11);
                        return ikm;
                    }
                    public byte[] getInfo() { return new byte[]{-16,-15,-14,-13,-12,-11,-10,-9,-8,-7}; }
                    public byte[] getSalt() { return new byte[]{0,1,2,3,4,5,6,7,8,9,10,11,12}; }
                    public short getOutputLength() { return 42; }
                }
                """;
        try (var loader = compile(Path.of("target/sdk/lib/api_classic-3.1.0.jar"), """
                javacardx.security.derivation.DerivationFunction.OneShot k =
                    javacardx.security.derivation.DerivationFunction.OneShot.open((byte)9);
                k.init(new Params());
                k.nextBytes(buf,(short)0,(short)13);
                k.lastBytes(buf,(short)13,(short)29);
                try { k.nextBytes(buf,(short)0,(short)1); ISOException.throwIt((short)0x6F01); }
                catch (CryptoException expected) { if (expected.getReason() != CryptoException.INVALID_INIT) throw expected; }
                k.close();
                apdu.setOutgoingAndSend((short)0,(short)42);
                """, params)) {
            var engine = card(JC_3_1, loader);
            engine.installApplet(AID, probe(loader));
            try (var session = engine.connect()) {
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                var result = session.transmit(new CommandAPDU(0x80, 1, 0, 0, 42));
                // RFC 5869 appendix A.1
                assertEquals(java.util.HexFormat.of().formatHex(result.getData()),
                        "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865");
            }
        }
    }

    @Test
    public void expandLabel() throws Exception {
        try (var loader = compile(Path.of("target/sdk/lib/api_classic-3.2.0.jar"), """
                javacardx.security.derivation.DerivationFunction k =
                    javacardx.security.derivation.DerivationFunction.getInstance((short)10, false);
                k.init(new Label());
                k.lastBytes(buf,(short)0,(short)16);
                apdu.setOutgoingAndSend((short)0,(short)16);
                """, """
                class Label implements javacardx.security.derivation.TLSKDFExpandLabelSpec {
                    public byte getAlgorithm() { return Signature.ALG_HMAC_SHA_256; }
                    public byte[] getSecret() { return new byte[32]; }
                    public byte[] getLabel() { return new byte[]{107,101,121}; }
                    public short getLabelPrefix() { return LABEL_PREFIX_TLS13; }
                    public byte[] getContext() { return new byte[0]; }
                    public short getOutputLength() { return 16; }
                }
                """)) {
            var type = probe(loader);
            expectThrows(IllegalArgumentException.class, () -> card(JC_3_1, loader).installApplet(AID, type));
            var engine = card(JC_3_2, loader);
            engine.installApplet(AID, type);
            try (var session = engine.connect()) {
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                var result = session.transmit(new CommandAPDU(0x80, 1, 0, 0, 16));
                // OpenSSL HKDF expand-only, SHA-256, 32 zero bytes, info 001009746c733133206b657900.
                assertEquals(java.util.HexFormat.of().formatHex(result.getData()), "cbee7571c611039ca327a2e879dfcd45");
            }
        }
        try (var loader = compile(JC_3_2, """
                try {
                    if (Signature.getInstance((byte)0,Signature.SIG_CIPHER_EDDSA_ED25519,(byte)0,false).getCipherAlgorithm() != 15)
                        ISOException.throwIt((short)0x6F01);
                } catch (CryptoException e) {
                    if (e.getReason() == CryptoException.NO_SUCH_ALGORITHM) ISOException.throwIt((short)0x6A81);
                    throw e;
                }
                """)) {
            runProbe(card(JC_3_1, loader), loader, 0x6A81);
            runProbe(card(JC_3_2, loader), loader, 0x9000);
        }
    }

    @Test
    public void certificateFields() throws Exception {
        try (var loader = compile(Path.of("target/sdk/lib/api_classic-3.1.0.jar"), """
                try {
                    byte[] bytes = Resources.getResources().getView((short)1);
                    javacardx.security.cert.CertificateParser parser = javacardx.security.cert.CertificateParser.getInstance((short)1);
                    Handler h = new Handler();
                    javacardx.security.cert.X509Certificate certificate = (javacardx.security.cert.X509Certificate)
                        parser.buildCert(bytes,(short)0,(short)bytes.length,h);
                    if (!h.serial || !h.extensions || certificate.getField((short)2)[0] != 2 ||
                        certificate.getField((short)64) != null) ISOException.throwIt((short)0x6F01);
                    try { parser.parseCert(bytes,(short)0,(short)(bytes.length-1),null); ISOException.throwIt((short)0x6F02); }
                    catch (javacardx.security.cert.CertificateException e) {
                        if (e.getReason() != javacardx.security.cert.CertificateException.INVALID_ENCODING) throw e;
                    }
                    try { certificate.getField((short)3); ISOException.throwIt((short)0x6F03); }
                    catch (javacardx.security.cert.CertificateException e) {
                        if (e.getReason() != javacardx.security.cert.CertificateException.INVALID_PARAM) throw e;
                    }
                } catch (java.io.IOException e) { ISOException.throwIt((short)0x6F04); }
                """, """
                class Handler implements javacardx.security.cert.X509Certificate.FieldHandler,
                        javacardx.security.cert.X509Certificate.ExtensionHandler {
                    boolean serial;
                    boolean extensions;
                    public boolean onField(short id, byte[] field) {
                        if (id == 2 && field[0] == 2) {
                            try { field[0] = 0; } catch (SecurityException expected) { serial = true; }
                        }
                        return id == 2;
                    }
                    public boolean onExtension(byte[] oid, boolean critical, byte[] value) {
                        extensions = oid[0] == 6 && value[0] == 4;
                        return false;
                    }
                }
                """)) {
            var trust = javax.net.ssl.TrustManagerFactory.getInstance(javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
            trust.init((java.security.KeyStore) null);
            var issuers = ((javax.net.ssl.X509TrustManager) trust.getTrustManagers()[0]).getAcceptedIssuers();
            var cert = java.util.Arrays.stream(issuers).filter(c -> c.getBasicConstraints() >= 0 && c.getVersion() == 3)
                    .findFirst().orElseThrow();
            var dir = Path.of(loader.getURLs()[0].toURI()).resolve("fixture/javacard-resources");
            Files.write(Files.createDirectories(dir).resolve("1.bin"), cert.getEncoded());
            runProbe(card(JC_3_1, loader), loader, 0x9000);
        }
    }

    @Test
    public void seededCurvePair() throws Exception {
        try (var loader = compile(Path.of("target/sdk/lib/api_classic-3.1.0.jar"), """
                NamedParameterSpec spec = NamedParameterSpec.getInstance(NamedParameterSpec.X25519);
                PublicKey pub = (PublicKey)KeyBuilder.buildXECKey(spec, KeyBuilder.ATTR_PUBLIC, false);
                PrivateKey priv = (PrivateKey)KeyBuilder.buildXECKey(spec, KeyBuilder.ATTR_PRIVATE, false);
                KeyPair pair = new KeyPair(pub, priv);
                Seed seed = new Seed();
                pair.genKeyPair(seed);
                ((XECKey)pub).getEncoded(data, (short)0);
                pair.genKeyPair(seed);
                ((XECKey)pub).getEncoded(data, (short)32);
                if (Util.arrayCompare(data, (short)0, data, (short)32, (short)32) != 0) ISOException.throwIt((short)0x6F01);
                seed.suffix[0]++;
                pair.genKeyPair(seed);
                ((XECKey)pub).getEncoded(data, (short)32);
                if (Util.arrayCompare(data, (short)0, data, (short)32, (short)32) == 0) ISOException.throwIt((short)0x6F02);
                """, """
                class Seed implements javacardx.security.derivation.KDFCounterModeSpec {
                    final HMACKey key = (HMACKey)KeyBuilder.buildKey(KeyBuilder.TYPE_HMAC,(short)256,false);
                    final byte[] suffix = new byte[1];
                    Seed() { key.setKey(new byte[32],(short)0,(short)32); }
                    public byte getAlgorithm() { return Signature.ALG_HMAC_SHA_256; }
                    public SecretKey getSecret() { return key; }
                    public byte[] getInputDataBeforeCounter() { return null; }
                    public byte[] getInputDataAfterCounter() { return suffix; }
                    public short getOutputLength() { return 32; }
                    public short getCounterLength() { return 4; }
                }
                """)) {
            runProbe(card(JC_3_1, loader), loader, 0x9000);
        }
    }

    @Test
    public void extendedRsaParameters() throws Exception {
        try (var loader = compile(JC_3_2, """
                short z = 0;
                javacardx.crypto.Cipher cipher;
                try {
                    cipher = javacardx.crypto.Cipher.getInstance(javacardx.crypto.Cipher.CIPHER_RSA,
                        javacardx.crypto.Cipher.PAD_PKCS1_OAEP_EXT_PARAMETERS, false);
                } catch (CryptoException e) {
                    if (e.getReason() == CryptoException.NO_SUCH_ALGORITHM) ISOException.throwIt((short)0x6A81);
                    throw e;
                }
                KeyPair pair = new KeyPair(KeyPair.ALG_RSA_CRT, (short)1024);
                pair.genKeyPair();
                byte[] oaep = {MessageDigest.ALG_SHA_256, MessageDigest.ALG_SHA};
                data[0] = 42;
                cipher.init(pair.getPublic(), javacardx.crypto.Cipher.MODE_ENCRYPT, oaep, z, (short)2);
                short n = cipher.doFinal(data,z,(short)1,data,(short)100);
                cipher.init(pair.getPrivate(), javacardx.crypto.Cipher.MODE_DECRYPT, oaep, z, (short)2);
                if (cipher.doFinal(data,(short)100,n,data,(short)1) != 1 || data[1] != 42) ISOException.throwIt((short)0x6F01);
                Signature sig = Signature.getInstance(MessageDigest.ALG_SHA_256, Signature.SIG_CIPHER_RSA,
                    javacardx.crypto.Cipher.PAD_PKCS1_PSS_EXT_PARAMETERS, false);
                byte[] pss = {0,16,MessageDigest.ALG_SHA};
                sig.init(pair.getPrivate(),Signature.MODE_SIGN,pss,z,(short)3);
                n = sig.sign(data,z,(short)2,data,(short)100);
                sig.init(pair.getPublic(),Signature.MODE_VERIFY,pss,z,(short)3);
                if (!sig.verify(data,z,(short)2,data,(short)100,n)) ISOException.throwIt((short)0x6F02);
                sig.init(pair.getPublic(),Signature.MODE_VERIFY);
                if (sig.verify(data,z,(short)2,data,(short)100,n)) ISOException.throwIt((short)0x6F03);
                """)) {
            runProbe(card(JC_3_1, loader), loader, 0x6A81);
            runProbe(card(JC_3_2, loader), loader, 0x9000);
        }
    }

    @Test
    public void counterLifetime() throws Exception {
        try (var loader = compile(Path.of("target/sdk/lib/api_classic-3.1.0.jar"), """
                if (Lifetime.saved == null) Lifetime.init();
                for (short i=0; i<3; i++) {
                    Lifetime.saved[i].incrementBy((short)1);
                    Lifetime.saved[i].get(buf,i);
                }
                apdu.setOutgoingAndSend((short)0,(short)3);
                """, """
                class Lifetime {
                    static javacardx.security.util.MonotonicCounter[] saved;
                    static void init() {
                        saved = new javacardx.security.util.MonotonicCounter[3];
                        for (byte i=0; i<3; i++)
                            saved[i] = javacardx.security.util.MonotonicCounter.getInstance((short)1,i);
                    }
                }
                """)) {
            var engine = card(JC_3_1, loader);
            engine.installApplet(AID, probe(loader));
            var read = new CommandAPDU(0x80, 1, 0, 0, 3);
            try (var session = engine.connect("T=1", true)) {
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(read).getData(), new byte[]{1, 1, 1});
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(read).getData(), new byte[]{2, 2, 1});
            }
            try (var session = engine.connect()) {
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(read).getData(), new byte[]{3, 1, 1});
            }
        }
    }

    @Test
    public void packagedResources() throws Exception {
        try (var compiled = compile(JC_3_1, """
                try {
                    byte[] resource = Resources.getResources().getView((short)5);
                    apdu.setOutgoing();
                    apdu.setOutgoingLength((short)resource.length);
                    apdu.sendBytesLong(resource,(short)0,(short)resource.length);
                } catch (java.io.IOException e) { ISOException.throwIt((short)0x6A88); }
                """)) {
            var root = Path.of(compiled.getURLs()[0].toURI());
            var archive = root.resolve("applet.jar");
            try (var jar = new java.util.jar.JarOutputStream(Files.newOutputStream(archive))) {
                jar.putNextEntry(new java.util.jar.JarEntry("fixture/Probe.class"));
                Files.copy(root.resolve("fixture/Probe.class"), jar);
                jar.closeEntry();
                jar.putNextEntry(new java.util.jar.JarEntry("fixture/javacard-resources/5.bin"));
                jar.write(new byte[]{4, 2});
                jar.closeEntry();
            }
            try (var loader = new URLClassLoader(new URL[]{archive.toUri().toURL()}, getClass().getClassLoader())) {
                var applet = probe(loader);
                expectThrows(IllegalArgumentException.class, () -> card(JC_3_0_5, loader).installApplet(AID, applet));
                var engine = card(JC_3_2, loader);
                engine.installApplet(AID, applet);
                try (var session = engine.connect()) {
                    assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                    assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0, 2)).getData(), new byte[]{4, 2});
                }
            }
            try (var loader = new URLClassLoader(new URL[]{root.toUri().toURL(), archive.toUri().toURL()},
                    getClass().getClassLoader())) {
                runProbe(card(JC_3_1, loader), loader, 0x6A88);
            }
        }
    }

    @Test
    public void declaredButUnavailable() throws Exception {
        try (var loader = compile(JC_3_1, "javacardx.framework.event.EventRegistry.getEventRegistry(null);")) {
            var applet = probe(loader);
            var error = expectThrows(IllegalArgumentException.class, () -> card(JC_3_1, loader).installApplet(AID, applet));
            assertTrue(error.getMessage().contains("not implemented"), error.getMessage());
        }
    }

    @Test
    public void helperReferencesCheckedBeforeInstall() throws Exception {
        try (var loader = compile(JC_3_2, "Helper.read(apdu);")) {
            var applet = probe(loader);
            var error = expectThrows(IllegalArgumentException.class, () -> card(JC_3_0_5, loader).installApplet(AID, applet));
            assertTrue(error.getMessage().contains("fixture.Helper"), error.getMessage());
            assertTrue(error.getMessage().contains("getLogicalChannelEncoding"), error.getMessage());
        }
    }

    @Test
    public void separateHelperJar() throws Exception {
        try (var original = compile(JC_3_2, "Helper.read(apdu);")) {
            var classes = Path.of(original.getURLs()[0].toURI());
            var file = classes.resolve("fixture/Helper.class");
            var jar = classes.resolve("dependency.jar");
            try (var out = new java.util.jar.JarOutputStream(Files.newOutputStream(jar))) {
                out.putNextEntry(new java.util.jar.JarEntry("fixture/Helper.class"));
                Files.copy(file, out);
                out.closeEntry();
            }
            Files.delete(file);
            try (var loader = new URLClassLoader(new URL[]{classes.toUri().toURL(), jar.toUri().toURL()},
                    original.getParent())) {
                var failure = expectThrows(IllegalArgumentException.class,
                        () -> card(JC_3_1, loader).installApplet(AID, probe(loader)));
                assertTrue(failure.getMessage().contains("fixture.Helper"));
                card(JC_3_2, loader).installApplet(AID, probe(loader));
            }
        }
    }

    @Test
    public void inlinedAlgorithmOnIndependentCards() throws Exception {
        try (var loader = compile(JC_3_0_5, """
                try {
                    MessageDigest.getInstance(MessageDigest.ALG_SHA3_256, false);
                    buf[0] = 0;
                } catch (CryptoException e) { buf[0] = (byte)e.getReason(); }
                apdu.setOutgoingAndSend((short)0, (short)1);
                """)) {
            var older = card(JC_3_0_4, loader);
            var newer = card(JC_3_0_5, loader);
            for (var engine : new JavaCardEngine[]{older, newer}) {
                engine.installApplet(AID, probe(loader));
            }
            var barrier = new java.util.concurrent.CyclicBarrier(2);
            var workers = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                var results = new ArrayList<java.util.concurrent.Future<Void>>();
                for (var engine : new JavaCardEngine[]{older, newer}) {
                    results.add(workers.submit(() -> {
                        try (var session = engine.connect()) {
                            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                            barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
                            for (int i = 0; i < 8; i++) {
                                assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0, 1)).getData(),
                                        new byte[]{(byte) (engine == older ? CryptoException.NO_SUCH_ALGORITHM : 0)});
                            }
                        }
                        return null;
                    }));
                }
                for (var result : results) {
                    result.get(20, java.util.concurrent.TimeUnit.SECONDS);
                }
            } finally {
                workers.shutdownNow();
            }
        }
    }

    @Test
    public void apduWorkspaceAndBlockDelivery() throws Exception {
        var path = Files.createTempFile(Path.of("target"), "apdu-", ".properties");
        Files.writeString(path, "id=large\napduBufferSize=4096\nt1InBlockSize=64\ncoalesceT1Receives=true\n");
        var profile = pro.javacard.engine.globalplatform.CardProfile.load(path);
        var builder = new JavaCardEngine.Builder();
        for (int size : new int[]{260, 32768}) {
            expectThrows(IllegalArgumentException.class, () -> new JavaCardEngine.Builder().withApduBufferSize(size).build());
        }
        for (int size : new int[]{0, 255}) {
            expectThrows(IllegalArgumentException.class, () -> new JavaCardEngine.Builder().withT1InBlockSize(size).build());
        }
        try (var loader = compile(JC_3_0_5, """
                short first = apdu.setIncomingAndReceive();
                short pos = 0;
                short off = apdu.getOffsetCdata();
                for (short n = first; n > 0; n = apdu.receiveBytes(off)) {
                    pos = Util.arrayCopyNonAtomic(buf, off, data, pos, n);
                }
                if (buf[1] == 1) {
                    Util.setShort(buf, (short)0, (short)buf.length);
                    Util.setShort(buf, (short)2, APDU.getInBlockSize());
                    Util.setShort(buf, (short)4, first);
                    apdu.setOutgoingAndSend((short)0, (short)6);
                } else {
                    apdu.setOutgoing();
                    apdu.setOutgoingLength(pos);
                    apdu.sendBytesLong(data, (short)0, pos);
                }
                """)) {
            builder.withClassLoader(loader);
            var standard = builder.build();
            var large = builder.withApduBufferSize(4096).build();
            var joined = builder.withCardProfile(profile).build();
            var split = builder.withT1InBlockSize(1).withCoalescedT1Receives(false).build();
            var maximum = builder.withApduBufferSize(32767).withCoalescedT1Receives(true).build();
            record Expected(JavaCardEngine card, int size, int block, int firstRead) {}
            for (var expected : java.util.List.of(
                    new Expected(standard, 261, 254, 254),
                    new Expected(large, 4096, 254, 254),
                    new Expected(joined, 4096, 64, 3321),
                    new Expected(split, 4096, 1, 1),
                    new Expected(maximum, 32767, 1, 3321))) {
                var card = expected.card();
                card.installApplet(AID, probe(loader));
                for (String protocol : new String[]{"T=1", "T=0"}) {
                    try (var session = card.connect(protocol, true)) {
                        assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                        int size = expected.size();
                        int block = protocol.equals("T=0") ? 1 : expected.block();
                        int first = protocol.equals("T=0") ? Math.min(3321, size - 7) : expected.firstRead();
                        var result = session.transmit(new CommandAPDU(0x80, 1, 0, 0, new byte[3321], 6));
                        assertEquals(result.getData(), java.nio.ByteBuffer.allocate(6).putShort((short) size)
                                .putShort((short) block).putShort((short) first).array());
                        byte[] payload = new byte[5120];
                        new Random(42).nextBytes(payload);
                        assertEquals(session.transmit(new CommandAPDU(0x80, 2, 0, 0, payload, payload.length)).getData(), payload);
                    }
                }
            }
        }
    }

    @Test
    public void transferAndReset() throws Exception {
        try (var loader = compile(JC_3_0_4, """
                if (buf[1] == 1) {
                    buf[0] = ++counter[0];
                    apdu.setOutgoingAndSend((short)0, (short)1);
                    return;
                }
                short count = apdu.setIncomingAndReceive(), pos = 0;
                short offset = apdu.getOffsetCdata();
                while (count > 0) {
                    pos = Util.arrayCopyNonAtomic(buf, offset, data, pos, count);
                    count = apdu.receiveBytes(offset);
                }
                apdu.setOutgoing();
                apdu.setOutgoingLength(pos);
                apdu.sendBytesLong(data, (short)0, pos);
                """)) {
            var engine = card(JC_3_0_4, loader);
            engine.installApplet(AID, probe(loader));
            for (int run = 0; run < 2; run++) {
                try (var session = engine.connect("T=1", true)) {
                    assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                    for (byte value = 1; value <= 2; value++) {
                        assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0, 1)).getData(), new byte[]{value});
                    }
                    var tooLarge = new CommandAPDU(0x80, 2, 0, 0, new byte[32768], 1);
                    assertEquals(session.transmit(tooLarge).getSW(), 0x6700);
                    for (int n : new int[]{1, 255, 256, 262, 5120}) {
                        byte[] payload = new byte[n];
                        new Random(n).nextBytes(payload);
                        var result = session.transmit(new CommandAPDU(0x80, 2, 0, 0, payload, n));
                        assertEquals(result.getSW(), 0x9000);
                        assertEquals(result.getData(), payload);
                    }
                }
            }
        }
    }

    @Test
    public void eventDiagnosticsAndMarker() throws Exception {
        try (var loader = compile(JC_3_0_4, """
                if (buf[1] == 1) ISOException.throwIt((short)0x6a80);
                buf[0] = (byte) (jcardruntime ? 1 : 0);
                apdu.setOutgoingAndSend((short)0, (short)1);
                """)) {
            for (boolean marker : new boolean[]{false, true}) {
                var events = new ArrayList<CardEvent>();
                var engine = new JavaCardEngine.Builder().withClassLoader(loader)
                        .withSimulatorMarker(marker).observeCommands(events::add).build();
                engine.installApplet(AID, probe(loader));
                try (var session = engine.connect()) {
                    assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                    assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0)).getSW(), 0x6a80);
                    assertEquals(session.transmit(new CommandAPDU(0x80, 2, 0, 0, 1)).getData(),
                            new byte[]{(byte) (marker ? 1 : 0)});
                }
                assertEquals(events.size(), 3);
                var failure = events.get(1);
                assertEquals(failure.command(), 2);
                assertEquals(failure.statusWord(), 0x6a80);
                assertEquals(failure.reason().intValue(), 0x6a80);
                assertTrue(failure.source().contains("fixture.Probe.process"));
                assertTrue(failure.installedAids().contains(AID.toString()));
                assertNull(events.get(2).exceptionType());
            }
        }
    }

    public static class PausedApplet extends Applet {
        public static void install(byte[] b, short off, byte len) {
            new PausedApplet().register();
        }

        @Override
        public void process(APDU apdu) {
            if (!selectingApplet()) {
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    ISOException.throwIt(ISO7816.SW_UNKNOWN);
                }
            }
        }
    }

    @Test
    public void idleTimeoutExcludesRunningCommand() {
        var engine = JavaCardEngine.create();
        engine.installApplet(AID, PausedApplet.class);
        try (var session = engine.connectFor(Duration.ofMillis(150), "T=1", true)) {
            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
            assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0)).getSW(), 0x9000);
            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
        }
    }
}
