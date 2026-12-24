// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.tool;

import apdu4j.core.BIBO;
import apdu4j.remote.AbstractTCPAdapter;
import apdu4j.remote.RemoteMessage;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.SocketChannel;
import java.util.function.Function;

import static apdu4j.remote.RemoteMessage.Type.*;

/** A vpcd connection owns its card session, including on partial frames and abrupt EOF. */
final class ReaderClient extends AbstractTCPAdapter {
    private boolean firstFrame;

    ReaderClient(Function<String, BIBO> factory) {
        super(factory);
    }

    @Override
    protected void peer() throws IOException {
        try (var socket = connect(host, port)) {
            firstFrame = true;
            serve(socket);
        } catch (ClosedChannelException stopped) {
            throw stopped;
        } catch (IOException unavailable) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        } finally {
            if (open()) {
                powerdown();
            }
        }
    }

    @Override
    protected RemoteMessage recv(SocketChannel socket) throws IOException {
        var input = new DataInputStream(socket.socket().getInputStream());
        byte[] frame = new byte[input.readUnsignedShort()];
        input.readFully(frame);
        if (frame.length == 0) {
            throw new IOException("Empty vpcd frame");
        }
        if (frame.length == 1) {
            if (frame[0] != 4) {
                firstFrame = false;
            }
            return switch (frame[0]) {
                case 0 -> new RemoteMessage(POWERDOWN);
                case 1, 2 -> new RemoteMessage(POWERUP);
                case 4 -> new RemoteMessage(VENDOR, frame);
                default -> throw new IOException("Unknown vpcd control");
            };
        }
        if (firstFrame && !open() && present()) {
            powerup();
        }
        firstFrame = false;
        return new RemoteMessage(APDU, frame);
    }

    @Override
    protected RemoteMessage vendor(byte[] request) {
        return new RemoteMessage(VENDOR, tapped() || !present() ? new byte[0] : atr());
    }

    @Override
    protected void send(SocketChannel socket, RemoteMessage message) throws IOException {
        switch (message.type()) {
            case POWERUP, POWERDOWN -> { }
            case ERROR -> throw new IOException("Reader session unavailable");
            case APDU, VENDOR -> {
                byte[] data = message.payload();
                if (data.length > 65535) {
                    throw new IOException("Response exceeds vpcd frame size");
                }
                var output = new DataOutputStream(socket.socket().getOutputStream());
                output.writeShort(data.length);
                output.write(data);
            }
        }
    }
}
