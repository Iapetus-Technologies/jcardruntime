// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.smartcardio;

import com.licel.jcardsim.base.Simulator;

import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;

/** Smart Card I/O convenience API for in-process jCardSim tests. */
public class CardSimulator extends Simulator {
    public ResponseAPDU transmitCommand(CommandAPDU command) {
        return new ResponseAPDU(transmitCommand(command.getBytes()));
    }
}
