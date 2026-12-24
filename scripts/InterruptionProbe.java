// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import apdu4j.core.BIBOException;
import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.base.SimulatorSession;
import com.licel.jcardsim.utils.AIDUtil;
import fixture.SessionProbe;
import javacard.framework.APDUException;
import pro.javacard.engine.JavaCardEngine;

import java.util.Arrays;

public class InterruptionProbe {
    public static void main(String[] args) {
        var card = JavaCardEngine.create();
        var aid = AIDUtil.create("010203040506");
        card.installApplet(aid, SessionProbe.class);
        var data = new byte[600];
        Arrays.fill(data, (byte) 0x5A);
        var echo = new CommandAPDU(0x80, 2, 0, 0, data, data.length);
        try (var session = (SimulatorSession) card.connect("T=1", true)) {
            if (session.transmit(AIDUtil.select(aid)).getSW() != 0x9000) throw new AssertionError("Select failed");
            try {
                session.transceive(echo.getBytes(), SimulatorSession.Interruption.T1_ABORT_SEND, 1);
                throw new AssertionError("Expected reader abort");
            } catch (BIBOException e) {
                if (!(e.getCause() instanceof APDUException error) || error.getReason() != APDUException.T1_IFD_ABORT) throw e;
            }
            var retry = session.transmit(echo);
            if (retry.getSW() != 0x9000 || !Arrays.equals(data, retry.getData())) throw new AssertionError("Retry failed");
        }
        System.out.println("Packaged interrupted transfer and retry passed");
    }
}
