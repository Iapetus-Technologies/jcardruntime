// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.cert;

public interface X509Certificate extends Certificate {
    short FIELD_TBS_VERSION = 1, FIELD_TBS_SERIAL_NUMBER = 2, FIELD_TBS_SIGNATURE_ALG = 4;
    short FIELD_TBS_ISSUER = 8, FIELD_TBS_NOT_AFTER = 16, FIELD_TBS_NOT_BEFORE = 32;
    short FIELD_TBS_SUBJECT = 64, FIELD_TBS_PUBLIC_KEY_INFO = 128;
    short FIELD_TBS_ISSUER_UID = 256, FIELD_TBS_SUBJECT_UID = 512;
    short FIELD_CERTIFICATE_TBS = 1024, FIELD_CERTIFICATE_SIGNATURE_ALG = 2048, FIELD_CERTIFICATE_SIGNATURE = 4096;

    interface FieldHandler extends CertificateParser.ParserHandler {
        boolean onField(short id, byte[] field);
    }

    interface ExtensionHandler extends CertificateParser.ParserHandler {
        boolean onExtension(byte[] oid, boolean critical, byte[] value);
    }

    short getVersion();
    byte[] getField(short id) throws CertificateException;
    byte[] getExtension(byte[] oid, short offset, short length) throws CertificateException;
    void getExtensions(ExtensionHandler handler);
}
