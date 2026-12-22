package br.com.agendaia.core.assistant;

import br.com.agendaia.core.assistant.AssistantCommand.Action;
import br.com.agendaia.core.model.Event;

import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Assistente offline baseado em regras para português do Brasil.
 *
 * <p>Não precisa de internet nem de chave de API: é o que garante que a agenda continue entendendo
 * pedidos simples ("marque reunião dia 25 às 14h com a empresa") quando a IA online não está disponível.
 */
public final class LocalAssistant implements Assistant {

    private static final List<String> MONTHS = List.of("janeiro", "fevereiro", "marco", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro");
    private static final Map<String, DayOfWeek> WEEKDAYS = Map.of(
            "segunda", DayOfWeek.MONDAY, "terca", DayOfWeek.TUESDAY, "quarta", DayOfWeek.WEDNESDAY,
            "quinta", DayOfWeek.THURSDAY, "sexta", DayOfWeek.FRIDAY, "sabado", DayOfWeek.SATURDAY,
            "domingo", DayOfWeek.SUNDAY);

    private static final Pattern DELETE_VERB = Pattern.compile(
            "\\b(desmarqu\\w*|desmarc\\w*|cancel\\w*|remov\\w*|remova|apagu\\w*|apag\\w*|exclu\\w*|delet\\w*)\\b");
    private static final Pattern UPDATE_VERB = Pattern.compile(
            "\\b(mud\\w*|mov\\w*|mova|remarqu\\w*|remarc\\w*|adi[ea]r?|adiou|transfir\\w*|transfer\\w*|alter\\w*|"
                    + "troqu\\w*|troc\\w*|passe|passar)\\b");
    private static final Pattern CREATE_VERB = Pattern.compile(
            "\\b(marqu\\w*|marc\\w*|agend\\w*|adicion\\w*|cri[ea]r?|lembr\\w*|anot\\w*|coloqu\\w*|coloc\\w*|"
                    + "inclu\\w*|registr\\w*|salv\\w*|bot\\w*|ponha)\\b");
    private static final Pattern LIST_INTENT = Pattern.compile(
            "\\b(o que|quais|qual|liste|listar|mostre|mostrar|mostra|tenho algo|tenho compromissos?|como esta)\\b");

    private static final String MONTH_ALT = String.join("|", MONTHS);
    private static final String DAY_PREFIX = "(?:(?:no |para o |pro |ate o )?dia )";
    private static final Pattern DATE_AFTER_TOMORROW = Pattern.compile("\\b(?:para |pra )?depois de amanha\\b");
    private static final Pattern DATE_TOMORROW = Pattern.compile("\\b(?:para |pra )?amanha\\b");
    private static final Pattern DATE_TODAY = Pattern.compile("\\b(?:para |pra )?hoje\\b");
    private static final Pattern DATE_NUMERIC = Pattern.compile(
            "\\b" + DAY_PREFIX + "?(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b");
    private static final Pattern DATE_MONTH_NAME = Pattern.compile(
            "\\b" + DAY_PREFIX + "?(\\d{1,2}) de (" + MONTH_ALT + ")(?: de (\\d{4}))?\\b");
    private static final Pattern DATE_DAY_ONLY = Pattern.compile("\\b" + DAY_PREFIX + "(\\d{1,2})\\b");
    private static final Pattern DATE_WEEKDAY = Pattern.compile(
            "\\b(?:(?:na|no|nesta|neste|esta|este|para|pra|ate) )?(?:(?:a |o )?(proxima|proximo) )?"
                    + "(segunda|terca|quarta|quinta|sexta|sabado|domingo)(?:[- ]feira)?( que vem)?\\b");
    private static final Pattern DATE_NEXT_WEEK = Pattern.compile("\\b(?:na |para a |pra )?(?:proxima semana|semana que vem)\\b");

    private static final String T = "(\\d{1,2})(?:(?::|h)(\\d{2})?)?\\s*(?:h|horas?)?";
    private static final Pattern TIME_RANGE = Pattern.compile(
            "\\b(?:das|de|entre)\\s+" + T + "\\s+(?:as|ate|a|e)\\s+" + T + "(?![\\w/])");
    private static final Pattern TIME_STRICT = Pattern.compile(
            "\\b(?:(?:as|a|pelas|por volta das|para as|pras)\\s+)?(\\d{1,2})(?::(\\d{2})h?|h(\\d{2})?|\\s?horas?)(?![\\w/])");
    private static final Pattern TIME_LOOSE = Pattern.compile(
            "\\b(?:as|pelas|por volta das|para as|pras)\\s+(\\d{1,2})(?::(\\d{2}))?(?![\\w/])");
    private static final Pattern TIME_NAMED = Pattern.compile("\\b(?:ao |as |a )?(meio[- ]dia|meia[- ]noite)\\b");
    private static final Pattern PERIOD = Pattern.compile("\\b(?:da|de|a|na|pela) (manha|tarde|noite)\\b");

    private static final List<List<String>> FILLER_PHRASES = List.of(
            List.of("por", "favor"), List.of("na", "minha", "agenda"), List.of("na", "agenda"),
            List.of("para", "mim"), List.of("pra", "mim"), List.of("pro", "mim"));
    private static final Set<String> LEADING_FILLERS = Set.of(
            "me", "um", "uma", "o", "a", "os", "as", "de", "do", "da", "para", "pra", "que", "eu", "por", "favor",
            "evento", "novo", "nova", "e", "ai", "ola", "oi");
    private static final Set<String> TRAILING_FILLERS = Set.of(
            "para", "pra", "pro", "no", "na", "em", "as", "a", "o", "de", "do", "da", "dia", "e", "com", "ate",
            "por", "favor", "das", "pelas", "entre");
    private static final Set<String> KEYWORD_STOPWORDS = Set.of(
            "com", "para", "pra", "uma", "que", "dia", "das", "ate", "meu", "minha", "evento", "compromisso");

    @Override
    public String name() {
        return "Offline";
    }

    @Override
    public AssistantCommand interpret(String message, Context context) {
        Parsed p = new Parsed(message);
        if (p.norm.isBlank()) {
            return AssistantCommand.none("Escreva o que deseja, por exemplo: \"marque reunião dia 25 às 14h com a empresa\".");
        }

        Action action;
        Matcher verb;
        if ((verb = DELETE_VERB.matcher(p.norm)).find()) {
            action = Action.DELETE;
        } else if ((verb = UPDATE_VERB.matcher(p.norm)).find()) {
            action = Action.UPDATE;
        } else if ((verb = CREATE_VERB.matcher(p.norm)).find()) {
            action = Action.CREATE;
        } else if ((verb = LIST_INTENT.matcher(p.norm)).find()) {
            action = Action.LIST;
        } else {
            verb = null;
            action = null;
        }
        if (verb != null) {
            p.cut(verb.start(), verb.end());
        }

        LocalDate date = parseDate(p, context.today());
        LocalTime[] times = parseTimes(p);
        if (action == null) {
            if (date == null && times[0] == null) {
                return AssistantCommand.none("Não entendi. Tente algo como \"marque dentista amanhã às 9h\" "
                        + "ou \"o que tenho na sexta?\".");
            }
            action = Action.CREATE;
        }
        String title = p.title();

        return switch (action) {
            case CREATE -> new AssistantCommand(Action.CREATE, null, title.isEmpty() ? "Compromisso" : title,
                    date != null ? date : context.today(), times[0], times[1], null, null, null);
            case LIST -> new AssistantCommand(Action.LIST, null, null, date != null ? date : context.today(),
                    null, null, null, null, null);
            case DELETE -> {
                Event target = findTarget(context, title, date, times[0], true);
                yield target == null
                        ? AssistantCommand.none("Não encontrei esse compromisso na agenda.")
                        : new AssistantCommand(Action.DELETE, target.id(), target.title(), target.date(),
                        null, null, null, null, null);
            }
            case UPDATE -> {
                Event target = findTarget(context, title, null, null, false);
                if (target == null) {
                    yield AssistantCommand.none("Não encontrei qual compromisso devo alterar.");
                }
                if (date == null && times[0] == null) {
                    yield AssistantCommand.none("Para quando devo mudar \"" + target.title() + "\"?");
                }
                yield new AssistantCommand(Action.UPDATE, target.id(), null, date, times[0], times[1],
                        null, null, null);
            }
            case NONE -> AssistantCommand.none(null);
        };
    }

    // ---------------------------------------------------------------- datas

    private static LocalDate parseDate(Parsed p, LocalDate today) {
        Matcher m;
        if ((m = DATE_AFTER_TOMORROW.matcher(p.masked())).find()) {
            p.cut(m);
            return today.plusDays(2);
        }
        if ((m = DATE_TOMORROW.matcher(p.masked())).find()) {
            p.cut(m);
            return today.plusDays(1);
        }
        if ((m = DATE_TODAY.matcher(p.masked())).find()) {
            p.cut(m);
            return today;
        }
        if ((m = DATE_NUMERIC.matcher(p.masked())).find()) {
            p.cut(m);
            int day = Integer.parseInt(m.group(1));
            int month = Integer.parseInt(m.group(2));
            Integer year = m.group(3) == null ? null : normalizeYear(Integer.parseInt(m.group(3)));
            return dayMonth(today, day, month, year);
        }
        if ((m = DATE_MONTH_NAME.matcher(p.masked())).find()) {
            p.cut(m);
            int day = Integer.parseInt(m.group(1));
            int month = MONTHS.indexOf(m.group(2)) + 1;
            Integer year = m.group(3) == null ? null : Integer.parseInt(m.group(3));
            return dayMonth(today, day, month, year);
        }
        if ((m = DATE_DAY_ONLY.matcher(p.masked())).find()) {
            int day = Integer.parseInt(m.group(1));
            if (day >= 1 && day <= 31) {
                p.cut(m);
                return nextDayOfMonth(today, day);
            }
        }
        if ((m = DATE_WEEKDAY.matcher(p.masked())).find()) {
            p.cut(m);
            DayOfWeek dow = WEEKDAYS.get(m.group(2));
            boolean next = m.group(1) != null || m.group(3) != null;
            if (dow == today.getDayOfWeek()) {
                return next ? today.plusWeeks(1) : today;
            }
            return today.with(TemporalAdjusters.next(dow));
        }
        if ((m = DATE_NEXT_WEEK.matcher(p.masked())).find()) {
            p.cut(m);
            return today.plusWeeks(1);
        }
        return null;
    }

    private static int normalizeYear(int year) {
        return year < 100 ? 2000 + year : year;
    }

    private static LocalDate dayMonth(LocalDate today, int day, int month, Integer year) {
        if (month < 1 || month > 12) {
            return null;
        }
        int y = year != null ? year : today.getYear();
        LocalDate candidate = safeDate(y, month, day);
        if (candidate != null && year == null && candidate.isBefore(today)) {
            candidate = safeDate(y + 1, month, day);
        }
        return candidate;
    }

    private static LocalDate nextDayOfMonth(LocalDate today, int day) {
        LocalDate month = today.withDayOfMonth(1);
        for (int i = 0; i < 13; i++) {
            LocalDate candidate = safeDate(month.getYear(), month.getMonthValue(), day);
            if (candidate != null && !candidate.isBefore(today)) {
                return candidate;
            }
            month = month.plusMonths(1);
        }
        return null;
    }

    private static LocalDate safeDate(int year, int month, int day) {
        LocalDate first = LocalDate.of(year, month, 1);
        return day >= 1 && day <= first.lengthOfMonth() ? first.withDayOfMonth(day) : null;
    }

    // ---------------------------------------------------------------- horários

    private static LocalTime[] parseTimes(Parsed p) {
        LocalTime start = null;
        LocalTime end = null;
        Matcher m;
        if ((m = TIME_RANGE.matcher(p.masked())).find()) {
            start = time(m.group(1), m.group(2));
            end = time(m.group(3), m.group(4));
            if (start != null && end != null) {
                p.cut(m);
            } else {
                start = end = null;
            }
        }
        if (start == null && (m = TIME_NAMED.matcher(p.masked())).find()) {
            start = m.group(1).startsWith("meio") ? LocalTime.NOON : LocalTime.MIDNIGHT;
            p.cut(m);
        }
        if (start == null && (m = TIME_STRICT.matcher(p.masked())).find()) {
            start = time(m.group(1), m.group(2) != null ? m.group(2) : m.group(3));
            if (start != null) {
                p.cut(m);
            }
        }
        if (start == null && (m = TIME_LOOSE.matcher(p.masked())).find()) {
            start = time(m.group(1), m.group(2));
            if (start != null) {
                p.cut(m);
            }
        }

        String period = null;
        if ((m = PERIOD.matcher(p.masked())).find()) {
            period = m.group(1);
            p.cut(m);
        }
        start = applyPeriod(start, period);
        end = applyPeriod(end, period);
        if (start != null && end != null && end.isBefore(start) && end.getHour() < 12) {
            end = end.plusHours(12);
        }
        return new LocalTime[]{start, end};
    }

    private static LocalTime time(String hour, String minute) {
        int h = Integer.parseInt(hour);
        int min = minute == null ? 0 : Integer.parseInt(minute);
        if (h > 24 || min > 59) {
            return null;
        }
        return LocalTime.of(h == 24 ? 0 : h, min);
    }

    /** "3 da tarde" vira 15h; sem período, horários de 1h a 5h são entendidos como da tarde. */
    private static LocalTime applyPeriod(LocalTime t, String period) {
        if (t == null) {
            return null;
        }
        int h = t.getHour();
        if (period == null) {
            return h >= 1 && h <= 5 ? t.plusHours(12) : t;
        }
        return switch (period) {
            case "tarde", "noite" -> h >= 1 && h < 12 ? t.plusHours(12) : t;
            default -> h == 12 ? t.minusHours(12) : t;
        };
    }

    // ---------------------------------------------------------------- alvo de exclusão/alteração

    private static Event findTarget(Context context, String titleText, LocalDate date, LocalTime time,
                                    boolean requireDateMatch) {
        List<String> keywords = keywords(titleText);
        List<Event> candidates = new ArrayList<>();
        for (Event e : context.events()) {
            if (e.deleted() || (requireDateMatch && date != null && !e.date().equals(date))) {
                continue;
            }
            if (time != null && !time.equals(e.startTime())) {
                continue;
            }
            candidates.add(e);
        }
        if (keywords.isEmpty()) {
            return candidates.size() == 1 || (date != null && !candidates.isEmpty()) ? candidates.getFirst() : null;
        }
        LocalDate today = context.today();
        return candidates.stream()
                .filter(e -> score(e, keywords) > 0)
                .max(Comparator.<Event>comparingInt(e -> score(e, keywords))
                        // em empate, o mais próximo de hoje (preferindo os futuros)
                        .thenComparing(e -> -Math.abs(e.date().toEpochDay() - today.toEpochDay())
                                - (e.date().isBefore(today) ? 1000 : 0)))
                .orElse(null);
    }

    private static List<String> keywords(String text) {
        return Arrays.stream(TextUtil.normalize(text).split("[^\\p{L}\\p{N}]+"))
                .filter(w -> w.length() >= 3 && !KEYWORD_STOPWORDS.contains(w))
                .toList();
    }

    private static int score(Event e, List<String> keywords) {
        String haystack = TextUtil.normalize(e.title() + " " + (e.location() == null ? "" : e.location()));
        int s = 0;
        for (String k : keywords) {
            if (haystack.contains(k)) {
                s++;
            }
        }
        return s;
    }

    // ---------------------------------------------------------------- texto

    /** Texto original + versão normalizada, com marcação dos trechos já "consumidos". */
    private static final class Parsed {
        final String orig;
        final String norm;
        final boolean[] cut;

        Parsed(String message) {
            String nfc = Normalizer.normalize(message == null ? "" : message, Normalizer.Form.NFC).strip();
            String n = TextUtil.normalize(nfc);
            this.orig = n.length() == nfc.length() ? nfc : n;
            this.norm = n;
            this.cut = new boolean[n.length()];
        }

        void cut(Matcher m) {
            cut(m.start(), m.end());
        }

        void cut(int start, int end) {
            Arrays.fill(cut, start, end, true);
        }

        /** Texto normalizado com os trechos consumidos trocados por espaço (para não casar duas vezes). */
        String masked() {
            char[] chars = norm.toCharArray();
            for (int i = 0; i < chars.length; i++) {
                if (cut[i]) {
                    chars[i] = ' ';
                }
            }
            return new String(chars);
        }

        /** O que sobra depois de tirar verbo, data, horário e palavras de preenchimento. */
        String title() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < orig.length(); i++) {
                sb.append(cut[i] ? ' ' : orig.charAt(i));
            }
            List<String> words = new ArrayList<>(Arrays.asList(sb.toString()
                    .replaceAll("[?!.;\"“”]", " ").strip().split("\\s+")));
            words.removeIf(String::isBlank);
            removePhrases(words);
            while (!words.isEmpty() && LEADING_FILLERS.contains(key(words.getFirst()))) {
                words.removeFirst();
            }
            while (!words.isEmpty() && TRAILING_FILLERS.contains(key(words.getLast()))) {
                words.removeLast();
            }
            String title = String.join(" ", words).replaceAll("^[,:\\-\\s]+|[,:\\-\\s]+$", "");
            return TextUtil.capitalize(title);
        }

        private static void removePhrases(List<String> words) {
            for (List<String> phrase : FILLER_PHRASES) {
                for (int i = 0; i + phrase.size() <= words.size(); i++) {
                    boolean match = true;
                    for (int j = 0; j < phrase.size() && match; j++) {
                        match = key(words.get(i + j)).equals(phrase.get(j));
                    }
                    if (match) {
                        words.subList(i, i + phrase.size()).clear();
                        i--;
                    }
                }
            }
        }

        private static String key(String word) {
            return TextUtil.normalize(word).replaceAll("[^\\p{L}\\p{N}]", "");
        }
    }
}
