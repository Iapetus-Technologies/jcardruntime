// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import com.licel.jcardsim.utils.AIDUtil;
import pro.javacard.engine.JavaCardEngine;
import pro.javacard.engine.JavaCardVersion;
import java.util.HexFormat;

public class RuntimeClient {
    public static void main(String[] args) {
        var engine = new JavaCardEngine.Builder().withJavaCardVersion(JavaCardVersion.parse("3.2")).build();
        engine.installApplet(AIDUtil.create("F00102030405"), reference.Probe.class);
        var hex = HexFormat.of();
        try (var session = engine.connect("T=1", true)) {
            for (var command : args) {
                System.out.println("result=" + hex.formatHex(session.transceive(hex.parseHex(command))));
            }
        }
    }
}
