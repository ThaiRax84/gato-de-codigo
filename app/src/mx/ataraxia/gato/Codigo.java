package mx.ataraxia.gato;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** El código que muestra la PC: de él salen el tema de ntfy y la llave de cifrado. Igual que pc/codigo.go. */
final class Codigo {
    private static final String LETRAS = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final int LARGO = 12;

    private Codigo() {}

    static String limpia(String s) {
        String t = s.toUpperCase(Locale.ROOT).replaceAll("[- ]", "").replace('O', '0').replace('I', '1').replace('L', '1');
        if (t.length() != LARGO) return null;
        for (char c : t.toCharArray()) if (LETRAS.indexOf(c) < 0) return null;
        return t;
    }

    static String tema(String codigo) throws GeneralSecurityException {
        return "gato" + hex(Arrays.copyOf(resumen("tema:" + codigo), 12));
    }

    static String cifra(String codigo, String claro) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        return hex(iv) + hex(aes(Cipher.ENCRYPT_MODE, codigo, iv).doFinal(claro.getBytes(StandardCharsets.UTF_8)));
    }

    static String descifra(String codigo, String texto) throws GeneralSecurityException {
        if (texto.length() < 56 || texto.length() % 2 != 0 || !texto.matches("[0-9a-f]+")) throw new GeneralSecurityException("mensaje ilegible");
        byte[] b = new byte[texto.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(texto.substring(2 * i, 2 * i + 2), 16);
        return new String(aes(Cipher.DECRYPT_MODE, codigo, Arrays.copyOf(b, 12)).doFinal(b, 12, b.length - 12), StandardCharsets.UTF_8);
    }

    private static Cipher aes(int modo, String codigo, byte[] iv) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(modo, new SecretKeySpec(resumen("llave:" + codigo), "AES"), new GCMParameterSpec(128, iv));
        return c;
    }

    private static byte[] resumen(String s) throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String hex(byte[] b) {
        StringBuilder r = new StringBuilder();
        for (byte x : b) r.append(String.format("%02x", x));
        return r.toString();
    }
}
