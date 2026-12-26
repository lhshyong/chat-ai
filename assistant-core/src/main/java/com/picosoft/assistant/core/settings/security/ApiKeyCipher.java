package com.picosoft.assistant.core.settings.security;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypts secrets such as the API key with AES-256-GCM. The master key lives outside the
 * settings store: in a configuration property, or in a key file under the user's home.
 * <p>
 * Ciphertext format: {@code v1:} followed by Base64 of a 12-byte IV and the GCM output.
 */
public final class ApiKeyCipher {

    private static final String PREFIX = "v1:";
    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    public ApiKeyCipher(byte[] key) {
        if (key == null || key.length != 32) {
            throw new IllegalArgumentException("The master key must be 32 bytes (AES-256)");
        }
        this.key = new SecretKeySpec(key.clone(), "AES");
    }

    /** A cipher for a Base64 master key, as given in a configuration property. */
    public static ApiKeyCipher fromBase64(String base64Key) {
        return new ApiKeyCipher(Base64.getDecoder().decode(base64Key.strip()));
    }

    /** A new random 32-byte master key, Base64 encoded. */
    public static String generateKey() {
        byte[] key = new byte[32];
        RANDOM.nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

    /**
     * Reads the master key from {@code keyFile}, creating it with a random key the first
     * time. On POSIX systems the file is readable by its owner only.
     */
    public static ApiKeyCipher fromKeyFile(Path keyFile) {
        try {
            if (Files.notExists(keyFile)) {
                Path parent = keyFile.toAbsolutePath().getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                try {
                    if (supportsPosix(keyFile)) {
                        Set<PosixFilePermission> ownerOnly = PosixFilePermissions.fromString("rw-------");
                        Files.createFile(keyFile, PosixFilePermissions.asFileAttribute(ownerOnly));
                    } else {
                        Files.createFile(keyFile);
                    }
                    Files.writeString(keyFile, generateKey(), StandardCharsets.US_ASCII);
                } catch (FileAlreadyExistsException raced) {
                    // another process created it first: read theirs
                }
            }
            return fromBase64(Files.readString(keyFile, StandardCharsets.US_ASCII));
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read or create the master key file " + keyFile, ex);
        }
    }

    public String encrypt(String plainText) {
        if (plainText == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[IV_LENGTH + encrypted.length];
            System.arraycopy(iv, 0, out, 0, IV_LENGTH);
            System.arraycopy(encrypted, 0, out, IV_LENGTH, encrypted.length);
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Encryption failed", ex);
        }
    }

    public String decrypt(String cipherText) {
        if (cipherText == null) {
            return null;
        }
        if (!cipherText.startsWith(PREFIX)) {
            throw new IllegalArgumentException("Unknown ciphertext format");
        }
        try {
            byte[] in = Base64.getDecoder().decode(cipherText.substring(PREFIX.length()));
            if (in.length <= IV_LENGTH) {
                throw new IllegalArgumentException("Ciphertext too short");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, in, 0, IV_LENGTH));
            byte[] plain = cipher.doFinal(in, IV_LENGTH, in.length - IV_LENGTH);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Decryption failed: wrong master key or corrupted value", ex);
        }
    }

    private static boolean supportsPosix(Path path) {
        return path.toAbsolutePath().getFileSystem().supportedFileAttributeViews().contains("posix");
    }
}
