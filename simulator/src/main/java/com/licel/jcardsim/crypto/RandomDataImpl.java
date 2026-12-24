// SPDX-FileCopyrightText: 2026 Martin Paljak <martin@martinpaljak.net>
// SPDX-FileCopyrightText: 2011 Licel LLC.
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.crypto;

import com.licel.jcardsim.base.Simulator;
import com.licel.jcardsim.base.ArrayViews;
import javacard.security.CryptoException;
import javacard.security.RandomData;
import org.bouncycastle.crypto.digests.SHA1Digest;
import org.bouncycastle.crypto.prng.DigestRandomGenerator;
import org.bouncycastle.crypto.prng.RandomGenerator;

import java.util.Arrays;

public final class RandomDataImpl extends RandomData {
    byte algorithm;
    RandomGenerator engine;

    public RandomDataImpl(byte algorithm) {
        this.algorithm = algorithm;
        this.engine = new DigestRandomGenerator(new SHA1Digest());
        // GH #20: seed from the per-card RNG
        this.engine.addSeedMaterial(Simulator.current().rng().generateSeed(8));
    }

    @Override
    @SuppressWarnings("deprecation") // RandomData.generateData is deprecated in favour of nextBytes, but still abstract
    public void generateData(byte[] buffer, short offset, short length) throws CryptoException {
        var dest = ArrayViews.write(buffer, offset, length, false);
        engine.nextBytes(dest.storage(), dest.start(), length);
    }

    @Override
    public void setSeed(byte[] buffer, short offset, short length) {
        var input = ArrayViews.read(buffer, offset, length);
        engine.addSeedMaterial(Arrays.copyOfRange(input.storage(), input.start(), input.start() + length));
    }

    @Override
    public byte getAlgorithm() {
        return algorithm;
    }

    @Override
    public short nextBytes(byte[] buffer, short offset, short length) throws CryptoException {
        var dest = ArrayViews.write(buffer, offset, length, false);
        engine.nextBytes(dest.storage(), dest.start(), length);
        return (short) (offset + length);
    }
}
