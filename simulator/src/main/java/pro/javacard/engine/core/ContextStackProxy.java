// SPDX-FileCopyrightText: 2025 Martin Paljak <martin@martinpaljak.net>
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import com.licel.jcardsim.base.Simulator;
import javacard.framework.CardException;
import javacard.framework.CardRuntimeException;
import javacard.framework.ISOException;
import javacard.framework.Shareable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pro.javacard.engine.globalplatform.EngineRegistryEntry;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;

// Wraps a Shareable in a dynamic proxy that pushes the server entry onto the context stack for each call.
public class ContextStackProxy {
    private static final Logger log = LoggerFactory.getLogger(ContextStackProxy.class);

    public static Shareable wrap(EngineRegistryEntry server, Deque<EngineRegistryEntry> stack, Shareable shareable) {
        return wrap0(server, stack, shareable, false);
    }

    // Platform-initiated wrap (CRS/OPEN caller): clears the applet stack first, so the callee runs with
    // no previous applet context and getPreviousContextAID() returns null.
    public static Shareable wrapPlatform(EngineRegistryEntry server, Deque<EngineRegistryEntry> stack, Shareable shareable) {
        return wrap0(server, stack, shareable, true);
    }

    private static Shareable wrap0(EngineRegistryEntry server, Deque<EngineRegistryEntry> stack, Shareable shareable, boolean platform) {
        var klass = shareable.getClass();
        return (Shareable) Proxy.newProxyInstance(
                klass.getClassLoader(),
                allShareables(klass),
                new Handler(server, stack, shareable, platform)
        );
    }

    private record Handler(EngineRegistryEntry server, Deque<EngineRegistryEntry> stack,
                           Shareable shareable, boolean platform) implements java.lang.reflect.InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            return ContextStackProxy.invoke(server, stack, shareable, method, args, platform);
        }
    }

    public static pro.javacard.engine.globalplatform.Context recipient(Shareable service) {
        if (Proxy.isProxyClass(service.getClass()) && Proxy.getInvocationHandler(service) instanceof Handler handler
                && Simulator.current().gp().lookup(handler.server.getAID()) == handler.server) {
            return handler.server.getContext();
        }
        throw new SecurityException("Unknown shareable recipient");
    }

    private static Object invoke(EngineRegistryEntry server, Deque<EngineRegistryEntry> stack, Shareable shareable, Method method, Object[] args, boolean platform) throws Throwable {
        if (Simulator.current().gp().lookup(server.getAID()) != server) {
            throw new SecurityException("Shareable server no longer installed");
        }
        var callerContext = Simulator.current().activeContext();
        boolean crossing = !platform && !server.getContext().equals(callerContext);
        if (crossing && args != null) {
            for (var arg : args) {
                checkBoundary(arg);
            }
        }
        Deque<EngineRegistryEntry> saved = null;
        if (platform) {
            log.debug("Switching from <platform> to {}", server.getAID());
            // Suspend the caller stack: the callee sees only [server].
            saved = new ArrayDeque<>(stack);
            stack.clear();
        } else {
            var caller = stack.peek();
            if (caller == null) {
                throw new IllegalStateException("Must be called from applet context");
            }
            log.debug("Switching context: {} -> {}", caller.getAID(), server.getAID());
        }
        stack.push(server);
        try {
            var result = method.invoke(shareable, args);
            // An SIO returned across the boundary belongs to the server: wrap it so later calls
            // switch context to the server too. Skip results already wrapped; they name their own owner.
            if (result instanceof Shareable sio && !Proxy.isProxyClass(sio.getClass())) {
                return wrap0(server, stack, sio, platform);
            }
            if (crossing) {
                checkBoundary(result);
            }
            return result;
        } catch (InvocationTargetException e) {
            var real = e.getTargetException();
            if (real instanceof CardException ce) {
                log.warn("{} from shareable: {}", real.getClass().getSimpleName(), ce.getReason());
            } else if (real instanceof CardRuntimeException cre) {
                if (real instanceof ISOException iso && iso.getReason() == (short) 0x9000) {
                    log.debug("{} from shareable: {}", real.getClass().getSimpleName(), Integer.toHexString(cre.getReason() & 0xFFFF));
                } else {
                    log.warn("{} from shareable: {}", real.getClass().getSimpleName(), Integer.toHexString(cre.getReason() & 0xFFFF));
                }
            } else {
                log.warn("{} from shareable", real.getClass().getSimpleName());
            }
            throw real;
        } finally {
            if (platform) {
                stack.clear();
                stack.addAll(saved);
            } else {
                stack.pop();
            }
        }
    }

    private static void checkBoundary(Object value) {
        if (value == null || value instanceof Shareable || value.getClass().isArray()) {
            return;
        }
        if (value.getClass().getClassLoader() instanceof IsolatingClassReloader ||
                value instanceof javacard.security.Key || value instanceof javacard.security.KeyPair ||
                value instanceof javacard.security.Signature || value instanceof javacard.security.MessageDigest ||
                value instanceof javacard.security.RandomData || value instanceof javacardx.crypto.Cipher) {
            throw new SecurityException("Private object crossed a shareable interface");
        }
    }

    private static Class<?>[] allShareables(Class<?> klass) {
        var interfaces = new HashSet<Class<?>>();
        Class<?> current = klass;
        while (current != null && !current.equals(Object.class)) {
            for (var iface : current.getInterfaces()) {
                if (Shareable.class.isAssignableFrom(iface)) {
                    log.debug("Adding {}", iface.getName());
                    interfaces.add(iface);
                }
            }
            current = current.getSuperclass();
        }
        return interfaces.toArray(Class[]::new);
    }
}
