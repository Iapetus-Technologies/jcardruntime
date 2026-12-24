// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import java.io.*;
import java.security.*;
import java.security.spec.EncodedKeySpec;
import java.util.*;
import javax.crypto.KEM;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;

/** JDK 25 verifier. The simulator runs in a separate JVM or native process. */
public class Pilot {
    interface Link {
        byte[] transmit(byte[] command) throws Exception;
    }
    private final Link link;
    private final int kem, dsa, publicLength, cipherLength, verifyLength, signatureLength;
    private final SecureRandom random = new SecureRandom();

    Pilot(Link link, String[] args, int start) {
        this(link, Integer.parseInt(args[start]), Integer.parseInt(args[start + 1]), Integer.parseInt(args[start + 2]),
                Integer.parseInt(args[start + 3]), Integer.parseInt(args[start + 4]), Integer.parseInt(args[start + 5]));
    }

    Pilot(Link link, int kem, int dsa, int publicLength, int cipherLength, int verifyLength, int signatureLength) {
        this.link = link;
        this.kem = kem;
        this.dsa = dsa;
        this.publicLength = publicLength;
        this.cipherLength = cipherLength;
        this.verifyLength = verifyLength;
        this.signatureLength = signatureLength;
    }

    byte[] exchange(CommandAPDU apdu) throws Exception {
        var response = new ResponseAPDU(link.transmit(apdu.getBytes()));
        if (response.getSW() != 0x9000) {
            throw new AssertionError("INS " + apdu.getINS() + " status " + Integer.toHexString(response.getSW()));
        }
        return response.getData();
    }

    byte[] result(int ins, int size) throws Exception {
        exchange(new CommandAPDU(0x80, ins, 0, 0));
        var out = new ByteArrayOutputStream();
        for (int i = 0; i < size; i += 200) {
            int n = Math.min(200, size - i);
            byte[] data = exchange(new CommandAPDU(0x80, 1, i >> 8, i & 255, n));
            if (data.length != n) throw new AssertionError("Incomplete response");
            out.write(data);
        }
        return out.toByteArray();
    }

    void upload(byte[] data) throws Exception {
        for (int i = 0; i < data.length; i += 200) {
            exchange(new CommandAPDU(0x80, 2, i >> 8, i & 255, data, i, Math.min(200, data.length - i)));
        }
    }

    static PublicKey key(String name, byte[] raw) throws Exception {
        return KeyFactory.getInstance(name).generatePublic(new EncodedKeySpec(raw) {
            public String getFormat() { return "RAW"; }
        });
    }

    void confirm(byte[] publicKey) throws Exception {
        var pair = KEM.getInstance("ML-KEM-" + kem).newEncapsulator(key("ML-KEM-" + kem, publicKey)).encapsulate();
        upload(pair.encapsulation());
        byte[] secret = pair.key().getEncoded();
        try {
            if (!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(secret), result(4, 32))) {
                throw new AssertionError("ML-KEM confirmation failed");
            }
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    void run() throws Exception {
        exchange(new CommandAPDU(HexFormat.of().parseHex("00a4040006f0010203040500")));
        confirm(result(3, publicLength));
        var generator = KeyPairGenerator.getInstance("ML-KEM-" + kem);
        var pair = generator.generateKeyPair();
        byte[] encoded = pair.getPublic().getEncoded();
        byte[] raw = Arrays.copyOfRange(encoded, encoded.length - publicLength, encoded.length);
        if (!pair.getPublic().equals(key("ML-KEM-" + kem, raw))) throw new AssertionError("Public key encoding");
        upload(raw);
        byte[] response = result(9, cipherLength + 32);
        var receiver = KEM.getInstance("ML-KEM-" + kem).newDecapsulator(pair.getPrivate());
        byte[] secret = receiver.decapsulate(Arrays.copyOf(response, cipherLength)).getEncoded();
        try {
            if (!MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(secret),
                    Arrays.copyOfRange(response, cipherLength, response.length))) {
                throw new AssertionError("JDK decapsulation confirmation failed");
            }
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
        if (kem == 768) checkSeed();
        checkSignature();
        if (!Arrays.equals(result(8, 6), new byte[]{(byte) (kem >> 8), 0, 0, (byte) dsa, (byte) (kem >> 8), 0})) {
            throw new AssertionError("Wrong key sizes");
        }
        System.out.println("PQC verified");
    }

    private void checkSeed() throws Exception {
        // NIST ACVP ML-KEM-keyGen-FIPS203 public test case 26. Input d || z and SHA-256 of ek.
        var hex = HexFormat.of();
        byte[] seed = hex.parseHex("662F991D44C84D2580DD89393968EC2DDD33B905195C3596EC5293CD714F78CB"
                + "C843F5583D31B7593C28859DA3A127764D124352B6A7CC5B87D74FFC22894E05");
        byte[] expected = hex.parseHex("1d36fae0368a910719b0a7f18524d0c4d4bad9f531a6b83d1b61ad2c37e1b165");
        try {
            upload(seed);
            byte[] derived = result(7, 1184);
            if (!Arrays.equals(expected, MessageDigest.getInstance("SHA-256").digest(derived))) {
                throw new AssertionError("ML-KEM public encoding disagrees with ACVP case 26");
            }
            confirm(derived);
            upload(seed);
            if (!Arrays.equals(derived, result(7, 1184))) throw new AssertionError("Seed expansion changed");
        } finally {
            Arrays.fill(seed, (byte) 0);
        }
    }

    private void checkSignature() throws Exception {
        var verifier = Signature.getInstance("ML-DSA-" + dsa);
        verifier.initVerify(key("ML-DSA-" + dsa, result(5, verifyLength)));
        byte[] message = new byte[801];
        random.nextBytes(message);
        upload(message);
        byte[] signature = result(6, signatureLength);
        verifier.update(message);
        if (!verifier.verify(signature)) throw new AssertionError("ML-DSA verification failed");
        message[0] ^= 1;
        verifier.update(message);
        if (verifier.verify(signature)) throw new AssertionError("Wrong message accepted");
    }

    public static void main(String[] args) throws Exception {
        var process = new ProcessBuilder(Arrays.copyOfRange(args, 6, args.length)).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (var reader = process.inputReader(); var writer = process.outputWriter()) {
            var hex = HexFormat.of();
            new Pilot(command -> {
                writer.write(hex.formatHex(command));
                writer.newLine();
                writer.flush();
                return hex.parseHex(reader.readLine());
            }, args, 0).run();
        } finally {
            process.destroyForcibly();
            process.waitFor();
        }
    }
}
