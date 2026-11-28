package hotel.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Вычисление необратимого SHA-256 отпечатка секрета.
 *
 * <p>Отпечаток позволяет хранить в репозитории Git проверочное значение
 * административного токена, не сохраняя сам секрет. Значение токена хранится
 * только в Jenkins Credentials и в локальном файле с секретами, который не
 * попадает в Git.</p>
 */
public final class SecretHasher {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private SecretHasher() {
    }

    /**
     * Возвращает SHA-256 отпечаток значения в виде 64 символов hexadecimal.
     *
     * @param value секретное значение
     * @return отпечаток в нижнем регистре
     */
    public static String sha256Hex(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Значение секрета не должно быть null");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(hash.length * 2);
            for (byte current : hash) {
                builder.append(HEX[(current >> 4) & 0x0F]);
                builder.append(HEX[current & 0x0F]);
            }
            return builder.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Алгоритм SHA-256 недоступен в среде выполнения", e);
        }
    }
}
