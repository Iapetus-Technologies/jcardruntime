// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import com.licel.jcardsim.utils.AIDUtil;
import pro.javacard.engine.*;
import apdu4j.core.CommandAPDU;
import apdu4j.core.ResponseAPDU;
import java.nio.file.*;
import java.util.*;

public class MeasureClient {
    private static void check(ResponseAPDU response) {
        if (response.getSW() != 0x9000) throw new AssertionError(Integer.toHexString(response.getSW()));
    }

    public static void main(String[] args) throws Exception {
        var card = new JavaCardEngine.Builder().withJavaCardVersion(JavaCardVersion.JC_3_2).withPreview(Preview.ALL).build();
        var aid = AIDUtil.create("F00102030405");
        card.installApplet(aid, reference.Measure.class);
        try (var session = card.connect()) {
            check(session.transmit(AIDUtil.select(aid)));
            int name = Integer.parseInt(args[0]);
            byte seed = Byte.parseByte(args[1]);
            check(session.transmit(new CommandAPDU(128, 1, name >> 8, name & 255, new byte[]{seed})));
            var command = new CommandAPDU(128, 2, 0, 0);
            for (int i = 0; i < 10; i++) check(session.transmit(command));
            long[] samples = new long[31];
            for (int i = 0; i < samples.length; i++) {
                long start = System.nanoTime();
                check(session.transmit(command));
                samples[i] = System.nanoTime() - start;
            }
            check(session.transmit(new CommandAPDU(128, 3, 0, 0)));
            Arrays.sort(samples);
            var peak = Files.readAllLines(Path.of("/proc/self/status")).stream()
                    .filter(l -> l.startsWith("VmHWM:")).findFirst().orElseThrow();
            System.out.printf(Locale.ROOT, "%d %d %.3f ms %s%n", name, seed, samples[15] / 1e6, peak);
        }
    }
}
