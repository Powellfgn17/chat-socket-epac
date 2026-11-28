package com.blogspot.sontx.chatsocket.lib.utils;

import lombok.extern.log4j.Log4j;
import org.apache.commons.lang3.StringUtils;

import javax.net.ssl.*;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * TLS for the client/server channel.
 *
 * <p>The server uses a PKCS12 keystore holding a self-signed certificate; the keystore is
 * generated with the JDK's own {@code keytool} the first time the server starts. The client
 * pins the certificate of the server in its own PKCS12 truststore: the first successful
 * handshake stores the certificate, and any later handshake with a different certificate is
 * refused.</p>
 *
 * <p>Store passwords are never kept in {@code app.json}. They are resolved from a system
 * property, then an environment variable, then a generated file readable by the owner only.</p>
 */
@Log4j
public final class TlsSupport {
    private static final String KEY_ALIAS = "chatsocket";
    private static final String TRUST_ALIAS = "chatsocket-server";
    private static final String STORE_TYPE = "PKCS12";
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int HANDSHAKE_TIMEOUT_MS = 10_000;

    private TlsSupport() {
    }

    /**
     * Builds the server TLS context, creating a self-signed keystore when it does not exist yet.
     */
    public static SSLContext serverContext(File keyStoreFile) throws IOException {
        char[] password = resolvePassword("keystore", keyStoreFile);
        ensureKeyStore(keyStoreFile, password);
        try {
            KeyStore keyStore = loadKeyStore(keyStoreFile, password);
            KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keyManagerFactory.init(keyStore, password);

            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keyManagerFactory.getKeyManagers(), null, null);
            return context;
        } catch (GeneralSecurityException e) {
            throw new IOException("Cannot initialize the server TLS context from " + keyStoreFile, e);
        }
    }

    /**
     * Opens a TLS connection to the server and completes the handshake, verifying that the
     * server presents the certificate pinned in {@code trustStoreFile}.
     */
    public static SSLSocket connect(String host, int port, File trustStoreFile) throws IOException {
        SSLContext context = clientContext(trustStoreFile);
        SSLSocket socket = (SSLSocket) context.getSocketFactory().createSocket();
        try {
            socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            // A peer that accepts the TCP connection but never answers the handshake must not block forever.
            socket.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
            socket.startHandshake();
            socket.setSoTimeout(0);
            return socket;
        } catch (IOException e) {
            StreamUtils.tryCloseStream(socket);
            throw e;
        }
    }

    private static SSLContext clientContext(File trustStoreFile) throws IOException {
        char[] password = resolvePassword("truststore", trustStoreFile);
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null,
                    new TrustManager[]{new PinnedCertificateTrustManager(trustStoreFile, password)},
                    new SecureRandom());
            return context;
        } catch (GeneralSecurityException e) {
            throw new IOException("Cannot initialize the client TLS context", e);
        }
    }

    /**
     * Resolves the password of a store, in order: system property
     * {@code chatsocket.<kind>.password}, environment variable
     * {@code CHATSOCKET_<KIND>_PASSWORD}, then a generated {@code <store>.pass} file readable by
     * the owner only.
     */
    private static char[] resolvePassword(String kind, File storeFile) throws IOException {
        String fromProperty = System.getProperty("chatsocket." + kind + ".password");
        if (StringUtils.isNotBlank(fromProperty)) {
            return fromProperty.toCharArray();
        }

        String fromEnvironment = System.getenv("CHATSOCKET_" + kind.toUpperCase() + "_PASSWORD");
        if (StringUtils.isNotBlank(fromEnvironment)) {
            return fromEnvironment.toCharArray();
        }

        File passwordFile = new File(storeFile.getPath() + ".pass");
        if (passwordFile.isFile()) {
            String stored = new String(Files.readAllBytes(passwordFile.toPath()), StandardCharsets.UTF_8).trim();
            if (StringUtils.isNotBlank(stored)) {
                return stored.toCharArray();
            }
        }

        char[] generated = generatePassword();
        writePasswordFile(passwordFile, new String(generated));
        log.info("Generated the password of " + storeFile + " in " + passwordFile);
        return generated;
    }

    private static char[] generatePassword() {
        byte[] bytes = new byte[18];
        new SecureRandom().nextBytes(bytes);
        StringBuilder password = new StringBuilder();
        for (byte b : bytes) {
            password.append(String.format("%02x", b));
        }
        return password.toString().toCharArray();
    }

    private static void writePasswordFile(File passwordFile, String password) throws IOException {
        File directory = passwordFile.getAbsoluteFile().getParentFile();
        if (directory != null && !directory.exists() && !directory.mkdirs()) {
            throw new IOException("Cannot create directory " + directory);
        }

        Path path = passwordFile.toPath();
        Files.write(path, password.getBytes(StandardCharsets.UTF_8));
        try {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException e) {
            log.warn("Cannot restrict the permissions of " + passwordFile + " on this platform");
        }
    }

    private static KeyStore loadKeyStore(File file, char[] password) throws IOException, GeneralSecurityException {
        KeyStore keyStore = KeyStore.getInstance(STORE_TYPE);
        try (InputStream in = new FileInputStream(file)) {
            keyStore.load(in, password);
        } catch (IOException e) {
            throw new IOException("Cannot open " + file
                    + " with the resolved password. Set CHATSOCKET_KEYSTORE_PASSWORD or "
                    + "CHATSOCKET_TRUSTSTORE_PASSWORD (or -Dchatsocket.keystore.password / "
                    + "-Dchatsocket.truststore.password), or delete the store to regenerate it.", e);
        }
        return keyStore;
    }

    private static void ensureKeyStore(File keyStoreFile, char[] password) throws IOException {
        if (keyStoreFile.isFile()) {
            return;
        }

        File directory = keyStoreFile.getAbsoluteFile().getParentFile();
        if (directory != null && !directory.exists() && !directory.mkdirs()) {
            throw new IOException("Cannot create directory " + directory);
        }

        List<String> command = new ArrayList<>(Arrays.asList(
                keytool().getAbsolutePath(),
                "-genkeypair",
                "-alias", KEY_ALIAS,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-validity", "3650",
                "-storetype", STORE_TYPE,
                "-keystore", keyStoreFile.getAbsolutePath(),
                "-storepass", new String(password),
                "-keypass", new String(password),
                "-dname", "CN=chatsocket",
                "-ext", "SAN=DNS:localhost,IP:127.0.0.1"));

        log.info("Generating a self-signed certificate in " + keyStoreFile);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = readProcessOutput(process);
        int exitCode;
        try {
            exitCode = process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while generating " + keyStoreFile, e);
        }
        if (exitCode != 0) {
            throw new IOException("keytool failed while generating " + keyStoreFile + ": " + output);
        }
    }

    /**
     * Locates {@code keytool}, preferring the one of the running JDK, then PATH.
     *
     * @throws IOException when it is not available, with the command to run by hand
     */
    private static File keytool() throws IOException {
        String executable = System.getProperty("os.name", "").toLowerCase().contains("win")
                ? "keytool.exe"
                : "keytool";

        File fromJdk = new File(new File(System.getProperty("java.home"), "bin"), executable);
        if (fromJdk.canExecute()) {
            return fromJdk;
        }

        String path = System.getenv("PATH");
        if (path != null) {
            for (String directory : path.split(File.pathSeparator)) {
                File candidate = new File(directory, executable);
                if (candidate.canExecute()) {
                    return candidate;
                }
            }
        }

        throw new IOException("keytool was not found in " + fromJdk.getParent()
                + " nor on PATH, so the server certificate cannot be generated."
                + " Create the keystore yourself with:\n"
                + "  keytool -genkeypair -alias " + KEY_ALIAS + " -keyalg RSA -keysize 2048 -validity 3650"
                + " -storetype " + STORE_TYPE + " -keystore <keystore> -storepass <password>"
                + " -dname CN=chatsocket -ext SAN=DNS:localhost,IP:127.0.0.1\n"
                + "then start the server with -Dchatsocket.keystore.password=<password>.");
    }

    private static String readProcessOutput(Process process) throws IOException {
        try (InputStream in = process.getInputStream();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Trusts exactly the certificate pinned in the client truststore, and pins the server
     * certificate on the first connection.
     */
    private static final class PinnedCertificateTrustManager implements X509TrustManager {
        private final File trustStoreFile;
        private final char[] password;

        private PinnedCertificateTrustManager(File trustStoreFile, char[] password) {
            this.trustStoreFile = trustStoreFile;
            this.password = password;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("Client certificates are not supported");
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            if (chain == null || chain.length == 0) {
                throw new CertificateException("The server did not present a certificate");
            }
            try {
                X509Certificate pinned = loadPinnedCertificate();
                if (pinned == null) {
                    pin(chain[0]);
                    log.warn("First connection to this server: its certificate was pinned in " + trustStoreFile);
                } else if (!Arrays.equals(pinned.getEncoded(), chain[0].getEncoded())) {
                    throw new CertificateException("The server certificate does not match the one pinned in " + trustStoreFile);
                }
            } catch (IOException | GeneralSecurityException e) {
                throw new CertificateException("Cannot verify the server certificate", e);
            }
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }

        private X509Certificate loadPinnedCertificate() throws IOException, GeneralSecurityException {
            if (!trustStoreFile.isFile()) {
                return null;
            }
            Certificate certificate = loadKeyStore(trustStoreFile, password).getCertificate(TRUST_ALIAS);
            return certificate instanceof X509Certificate ? (X509Certificate) certificate : null;
        }

        private void pin(X509Certificate certificate) throws IOException, GeneralSecurityException {
            KeyStore trustStore = KeyStore.getInstance(STORE_TYPE);
            trustStore.load(null, password);
            trustStore.setCertificateEntry(TRUST_ALIAS, certificate);

            File directory = trustStoreFile.getAbsoluteFile().getParentFile();
            if (directory != null && !directory.exists() && !directory.mkdirs()) {
                throw new IOException("Cannot create directory " + directory);
            }
            try (OutputStream out = new FileOutputStream(trustStoreFile)) {
                trustStore.store(out, password);
            }
        }
    }
}
