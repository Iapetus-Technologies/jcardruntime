// SPDX-FileCopyrightText: 2025 Martin Paljak <martin@martinpaljak.net>
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import apdu4j.core.BIBO;
import javacard.framework.APDU;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.*;

// Session object lifetime guards the held lock for the simulator
// XXX: opportunistic locking requires timed release.
public final class SimulatorSession implements BIBO {
    private static final Logger log = LoggerFactory.getLogger(SimulatorSession.class);

    // I like my threads with nice names.
    static ThreadFactory namedThreadFactory = r -> {
        Thread t = new Thread(r, "IdleWatchdog");
        t.setDaemon(true); // not blocking shutdown
        return t;
    };
    private static final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(namedThreadFactory);
    private final long idleMillis;
    private boolean closed = false;
    private Runnable closeListener;

    /** Observe closure once, including when the idle watchdog resets this session. */
    public synchronized void onClose(Runnable listener) {
        Objects.requireNonNull(listener);
        if (closeListener != null) {
            throw new IllegalStateException("Close listener already registered");
        }
        closeListener = listener;
        if (closed) {
            listener.run();
        }
    }
    private ScheduledFuture<?> timeoutTask;
    private long generation;

    // The useful fields
    private final Simulator simulator;
    private final String protocol;
    private final byte protocol_byte;
    private final boolean resetOnClose;
    final Thread owner;

    SimulatorSession(Simulator simulator, String protocol, Duration timeout, boolean resetOnClose) {
        this(simulator, protocol, timeout, resetOnClose, true);
    }

    SimulatorSession(Simulator simulator, String protocol, Duration timeout, boolean resetOnClose, boolean waitForCard) {
        this.simulator = simulator;
        this.owner = Thread.currentThread();
        this.protocol = protocol;
        this.resetOnClose = resetOnClose;
        // Before the lock, so an unusable protocol leaves nothing to release
        protocol_byte = getProtocolByte(protocol);
        log.trace("Acquiring lock ...");
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("Negative idle timeout");
        }
        idleMillis = timeout.toMillis();
        if (waitForCard) {
            simulator.lock.acquireUninterruptibly();
        } else if (!simulator.lock.tryAcquire()) {
            throw new IllegalStateException("Close the active card session before using the direct simulator API");
        }
        if (idleMillis > 0) {
            scheduleTimeout();
        }
        log.trace("Locked");
    }

    private synchronized void scheduleTimeout() {
        long token = ++generation;
        timeoutTask = scheduler.schedule(() -> expire(token), idleMillis, TimeUnit.MILLISECONDS);
    }

    private synchronized void expire(long token) {
        if (token == generation && !closed) {
            log.info("Idle timeout, closing session for {}", owner.getName());
            close();
        }
    }

    private void cancelTimeout() {
        generation++;
        if (timeoutTask != null) {
            timeoutTask.cancel(false);
            timeoutTask = null;
        }
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        cancelTimeout();
        try {
            if (resetOnClose) {
                simulator.resetLocked();
            }
        } finally {
            simulator.lock.release();
            if (closeListener != null) {
                closeListener.run();
            }
        }
    }

    public enum Interruption {
        T0_NO_GET_RESPONSE, T0_NO_REISSUE, T1_ABORT_RECEIVE, T1_ABORT_SEND
    }

    @Override
    public byte[] transceive(byte[] commandAPDU) {
        return transceive(commandAPDU, null, 0);
    }

    /** Interrupt just this command. For T=1, skip the specified number of data blocks first. */
    public synchronized byte[] transceive(byte[] commandAPDU, Interruption fault, int skip) {
        boolean t1 = (protocol_byte & APDU.PROTOCOL_T1) != 0;
        if (skip < 0 || (!t1 && skip != 0) || (fault != null &&
                t1 != (fault == Interruption.T1_ABORT_RECEIVE || fault == Interruption.T1_ABORT_SEND))) {
            throw new IllegalArgumentException("Incompatible protocol or block number");
        }
        Objects.requireNonNull(commandAPDU, "commandAPDU");
        if (closed) {
            throw new IllegalStateException("Session already closed");
        }
        // Execution time (including stops in the debugger) is not idle time.
        cancelTimeout();
        var transfer = simulator.getCurrentAPDU();
        transfer.arm(fault, skip);
        try {
            return simulator.transceive(protocol, protocol_byte, commandAPDU);
        } finally {
            transfer.arm(null, 0);
            if (!closed && idleMillis > 0) {
                scheduleTimeout();
            }
        }
    }

    // Converts the protocol string to the internal protocol byte JavaCard expects
    static byte getProtocolByte(String protocol) {
        Objects.requireNonNull(protocol, "protocol");
        String p = protocol.toUpperCase(Locale.ENGLISH).replace(" ", "");
        byte protocolByte;

        if (p.equals("T=0") || p.equals("*")) {
            protocolByte = APDU.PROTOCOL_T0;
        } else if (p.equals("T=1")) {
            protocolByte = APDU.PROTOCOL_T1;
        } else if (p.equals("T=CL,TYPE_A,T1") || p.equals("T=CL")) {
            protocolByte = APDU.PROTOCOL_MEDIA_CONTACTLESS_TYPE_A;
            protocolByte |= APDU.PROTOCOL_T1;
        } else if (p.equals("T=CL,TYPE_B,T1")) {
            protocolByte = APDU.PROTOCOL_MEDIA_CONTACTLESS_TYPE_B;
            protocolByte |= APDU.PROTOCOL_T1;
        } else {
            throw new IllegalArgumentException("Unknown protocol: " + protocol);
        }
        return protocolByte;
    }
}
