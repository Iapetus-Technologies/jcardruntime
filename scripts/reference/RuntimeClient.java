// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import com.licel.jcardsim.utils.AIDUtil;
import pro.javacard.engine.JavaCardEngine;
import pro.javacard.engine.JavaCardVersion;
import java.util.HexFormat;

public class RuntimeClient {
    public static void main(String[] args) throws Exception {
        boolean pqc = args[0].equals("pqc");
        var engine = new JavaCardEngine.Builder().withJavaCardVersion(JavaCardVersion.parse(pqc ? "3.2" : args[0]))
                .withPreview(pqc ? pro.javacard.engine.Preview.ALL : pro.javacard.engine.Preview.NONE).build();
        engine.installApplet(AIDUtil.create("F00102030405"), reference.Probe.class);
        var hex = HexFormat.of();
        try (var session = engine.connect("T=1", true)) {
            if (pqc) {
                var reader = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
                String line;
                while ((line = reader.readLine()) != null) {
                    System.out.println(hex.formatHex(session.transceive(hex.parseHex(line))));
                }
                return;
            }
            for (var command : java.util.Arrays.copyOfRange(args, 1, args.length)) {
                System.out.println("result=" + hex.formatHex(session.transceive(hex.parseHex(command))));
            }
        }
    }
}
