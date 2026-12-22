package br.com.agendaia.core.assistant;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Utilidades de texto em português usadas pelo assistente e pela interface. */
public final class TextUtil {

    public static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM", PT_BR);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private TextUtil() {
    }

    /** Minúsculas e sem acentos, mantendo o mesmo comprimento do texto em NFC (posições batem 1 a 1). */
    public static String normalize(String text) {
        String lower = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            String decomposed = Normalizer.normalize(String.valueOf(lower.charAt(i)), Normalizer.Form.NFD);
            sb.append(decomposed.charAt(0));
        }
        return sb.toString();
    }

    /** "quinta-feira, 25 de dezembro" (com o ano quando não for o ano corrente). */
    public static String longDate(LocalDate date) {
        String text = LONG_DATE.format(date);
        if (date.getYear() != LocalDate.now().getYear()) {
            text += " de " + date.getYear();
        }
        return text;
    }

    public static String time(LocalTime time) {
        return TIME.format(time);
    }

    public static String capitalize(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        return s.substring(0, 1).toUpperCase(PT_BR) + s.substring(1);
    }
}
