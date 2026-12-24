// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.framework.time;

import com.licel.jcardsim.base.Simulator;

public final class SysTime {
    private SysTime() {}

    public static void uptime(TimeDuration output) {
        output.update(((Simulator) Simulator.current()).uptimeMicros());
    }
}
