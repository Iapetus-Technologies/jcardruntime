// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.Applet;
import pro.javacard.engine.JavaCardEngine;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Run against one upstream class directory per JVM to avoid identical sample class names. */
public class UpstreamAppletProbe {
    public static void main(String[] args) throws Exception {
        boolean marker = Boolean.parseBoolean(args[1]);
        int expectedSelect = Integer.parseInt(args[2], 16);
        var card = new JavaCardEngine.Builder().withSimulatorMarker(marker).build();
        var aid = AIDUtil.create("010203040506");
        var applet = Class.forName("com.licel.jcardsim.samples." + args[0]).asSubclass(Applet.class);
        card.installApplet(aid, applet);
        try (var session = card.connect()) {
            int sw = session.transmit(AIDUtil.select(aid)).getSW();
            System.out.printf("%s marker=%s SELECT=%04X%n", args[0], marker, sw);
            if (sw != expectedSelect) {
                throw new AssertionError("Unexpected selection status");
            }
            if (sw != 0x9000) {
                return;
            }
            byte[] input = {1, 2, 3};
            boolean hello = args[0].equals("HelloWorldApplet");
            var command = hello ? new CommandAPDU(0, 1, 0, 0, 256) : new CommandAPDU(0x80, 2, 0, 0, input, 3);
            var response = session.transmit(command);
            var expected = hello ? "Hello world !".getBytes(StandardCharsets.US_ASCII) : input;
            if (response.getSW() != 0x9000 || !Arrays.equals(response.getData(), expected)) {
                throw new AssertionError("Unexpected APDU response " + response);
            }
            System.out.println("Response data and status verified");
            if (!hello) {
                var digest = session.transmit(new CommandAPDU(0x80, 0, 0, 0, input, 20));
                var reference = java.security.MessageDigest.getInstance("SHA-1").digest(input);
                if (digest.getSW() != 0x9000 || !Arrays.equals(reference, digest.getData())) {
                    throw new AssertionError("Unexpected digest response " + digest);
                }
                System.out.println("Digest response verified");
            }
        }
    }
}
