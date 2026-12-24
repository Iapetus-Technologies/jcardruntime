// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.cert;

import com.licel.jcardsim.base.ArrayViews;
import org.bouncycastle.asn1.ASN1Encodable;
import org.bouncycastle.asn1.x509.Extension;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static javacardx.security.cert.CertificateException.*;
import static javacardx.security.cert.X509Certificate.*;

public abstract class CertificateParser {
    public static final short TYPE_X509_DER = 1;

    public interface ParserHandler {}

    CertificateParser() {}

    public static CertificateParser getInstance(short type) throws CertificateException {
        if (type != TYPE_X509_DER) {
            throwIt(INVALID_PARAM);
        }
        return new DerParser();
    }

    public abstract Certificate buildCert(byte[] data, short offset, short length, ParserHandler handler) throws CertificateException;
    public abstract void parseCert(byte[] data, short offset, short length, ParserHandler handler) throws CertificateException;

    private static byte[] encoded(ASN1Encodable value) {
        try {
            return value.toASN1Primitive().getEncoded("DER");
        } catch (IOException e) {
            throw new CertificateException(INVALID_ENCODING);
        }
    }

    private static byte[] view(byte[] bytes) {
        return bytes == null ? null : (byte[]) ArrayViews.create(bytes, (short) 0, (short) bytes.length, (short) 1, null);
    }

    private static final class DerParser extends CertificateParser {
        @Override
        public Certificate buildCert(byte[] data, short offset, short length, ParserHandler handler) {
            var src = ArrayViews.read(data, offset, length);
            byte[] der = Arrays.copyOfRange(src.storage(), src.start(), src.start() + length);
            org.bouncycastle.asn1.x509.Certificate parsed;
            try {
                parsed = org.bouncycastle.asn1.x509.Certificate.getInstance(der);
                if (!Arrays.equals(der, encoded(parsed))) {
                    throwIt(INVALID_ENCODING);
                }
            } catch (IllegalArgumentException | IllegalStateException | IndexOutOfBoundsException e) {
                throw new CertificateException(INVALID_ENCODING);
            }
            return new Parsed(parsed, handler);
        }

        @Override
        public void parseCert(byte[] data, short offset, short length, ParserHandler handler) {
            buildCert(data, offset, length, handler);
        }
    }

    private static final class Parsed implements X509Certificate {
        private final Map<Short, byte[]> fields = new LinkedHashMap<>();
        private final java.util.List<Extension> extensions = new java.util.ArrayList<>();
        private final short version;

        Parsed(org.bouncycastle.asn1.x509.Certificate cert, ParserHandler filter) {
            var tbs = cert.getTBSCertificate();
            version = (short) tbs.getVersionNumber();
            field(filter, FIELD_TBS_VERSION, tbs.getVersion());
            field(filter, FIELD_TBS_SERIAL_NUMBER, tbs.getSerialNumber());
            field(filter, FIELD_TBS_SIGNATURE_ALG, tbs.getSignature());
            field(filter, FIELD_TBS_ISSUER, tbs.getIssuer());
            field(filter, FIELD_TBS_NOT_BEFORE, tbs.getStartDate());
            field(filter, FIELD_TBS_NOT_AFTER, tbs.getEndDate());
            field(filter, FIELD_TBS_SUBJECT, tbs.getSubject());
            field(filter, FIELD_TBS_PUBLIC_KEY_INFO, tbs.getSubjectPublicKeyInfo());
            field(filter, FIELD_TBS_ISSUER_UID, tbs.getIssuerUniqueId());
            field(filter, FIELD_TBS_SUBJECT_UID, tbs.getSubjectUniqueId());
            var list = tbs.getExtensions();
            if (list != null) {
                for (var oid : list.getExtensionOIDs()) {
                    var ext = list.getExtension(oid);
                    if (!(filter instanceof ExtensionHandler handler) || dispatch(handler, ext)) {
                        extensions.add(ext);
                    }
                }
            }
            field(filter, FIELD_CERTIFICATE_TBS, tbs);
            field(filter, FIELD_CERTIFICATE_SIGNATURE_ALG, cert.getSignatureAlgorithm());
            field(filter, FIELD_CERTIFICATE_SIGNATURE, cert.getSignature());
        }

        private void field(ParserHandler filter, short id, ASN1Encodable value) {
            if (value == null) {
                return;
            }
            byte[] bytes = encoded(value);
            try {
                if (!(filter instanceof FieldHandler handler) || handler.onField(id, view(bytes))) {
                    fields.put(id, bytes);
                }
            } catch (RuntimeException e) {
                throw new CertificateException(PARSER_HANDLER_EXCEPTION);
            }
        }

        private static boolean dispatch(ExtensionHandler handler, Extension ext) {
            try {
                return handler.onExtension(view(encoded(ext.getExtnId())), ext.isCritical(), view(encoded(ext.getExtnValue())));
            } catch (RuntimeException e) {
                throw new CertificateException(PARSER_HANDLER_EXCEPTION);
            }
        }

        @Override
        public short getType() {
            return TYPE_X509_DER;
        }

        @Override
        public short getVersion() {
            return version;
        }

        @Override
        public byte[] getField(short id) {
            if (id < 1 || id > FIELD_CERTIFICATE_SIGNATURE || Integer.bitCount(id) != 1) {
                throwIt(INVALID_PARAM);
            }
            return view(fields.get(id));
        }

        @Override
        public byte[] getExtension(byte[] oid, short offset, short length) {
            var src = ArrayViews.read(oid, offset, length);
            for (var ext : extensions) {
                if (Arrays.equals(src.storage(), src.start(), src.start() + length, encoded(ext.getExtnId()), 0,
                        encoded(ext.getExtnId()).length)) {
                    return view(encoded(ext));
                }
            }
            return null;
        }

        @Override
        public void getExtensions(ExtensionHandler handler) {
            for (var ext : extensions) {
                dispatch(handler, ext);
            }
        }
    }
}
