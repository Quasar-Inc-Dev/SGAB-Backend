package sgab.sgab.busca;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pré-processamento do texto, igual para os documentos (livros) e para a consulta:
 *
 * 1. Normalização: minúsculas e sem acento ("Ficção" -> "ficcao").
 * 2. Tokenização: quebra em tudo que não é letra ou número.
 * 3. Remoção de stopwords: palavras muito comuns que não ajudam a diferenciar documentos ("de", "o", "the").
 * 4. Radicalização leve (stemming): reduz o plural ao singular ("romances" -> "romance", "animais" -> "animal").
 *
 * Como os dois lados passam pelo mesmo processo, "Ficções" na consulta encontra "ficção" no livro.
 */
public final class AnalisadorTexto {

    private static final Pattern DIACRITICOS = Pattern.compile("\\p{M}+");
    private static final Pattern SEPARADORES = Pattern.compile("[^a-z0-9]+");

    private static final Set<String> STOPWORDS = Set.of(
            // português
            "as", "os", "um", "uma", "uns", "umas", "de", "do", "da", "dos", "das", "em", "no", "na", "nos", "nas",
            "por", "para", "pra", "com", "sem", "ou", "que", "se", "ao", "aos", "pelo", "pela", "pelos", "pelas",
            "num", "numa", "seu", "sua", "seus", "suas", "como", "mais", "entre", "sobre",
            // inglês (há títulos em inglês no acervo)
            "the", "of", "and", "an", "to", "in", "on", "for", "with", "by"
    );

    private AnalisadorTexto() {
    }

    public static List<String> analisar(String texto) {
        List<String> termos = new ArrayList<>();
        if (texto == null || texto.isBlank()) {
            return termos;
        }

        for (String token : SEPARADORES.split(normalizar(texto))) {
            // Tokens de 1 caractere ("a", "e", "o") e stopwords não entram no índice
            if (token.length() < 2 || STOPWORDS.contains(token)) {
                continue;
            }
            termos.add(radical(token));
        }
        return termos;
    }

    public static String normalizar(String texto) {
        String semAcento = DIACRITICOS.matcher(Normalizer.normalize(texto, Normalizer.Form.NFD)).replaceAll("");
        return semAcento.toLowerCase();
    }

    /**
     * Stemmer leve de plural do português (roda depois da normalização, então não há acentos).
     * Não precisa acertar a gramática: basta reduzir as variações de uma palavra ao mesmo radical.
     */
    static String radical(String termo) {
        int n = termo.length();
        if (n <= 3 || Character.isDigit(termo.charAt(n - 1))) {
            return termo;
        }
        if (termo.endsWith("oes") || termo.endsWith("aes")) {          // leoes -> leao, paes -> pao
            return termo.substring(0, n - 3) + "ao";
        }
        if (termo.endsWith("ais")) {                                     // animais -> animal
            return termo.substring(0, n - 3) + "al";
        }
        if (termo.endsWith("eis") && n > 4) {                            // papeis -> papel
            return termo.substring(0, n - 3) + "el";
        }
        if (termo.endsWith("ns")) {                                      // homens -> homem
            return termo.substring(0, n - 2) + "m";
        }
        if (termo.endsWith("res") || termo.endsWith("zes")) {            // autores -> autor, luzes -> luz
            return termo.substring(0, n - 2);
        }
        if (termo.endsWith("s") && !termo.endsWith("ss") && !termo.endsWith("us") && !termo.endsWith("is")) {
            return termo.substring(0, n - 1);                            // romances -> romance
        }
        return termo;
    }
}
