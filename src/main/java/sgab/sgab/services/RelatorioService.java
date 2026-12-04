package sgab.sgab.services;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import sgab.sgab.dtos.response.RelatorioLivrosDTO;
import sgab.sgab.dtos.response.RelatorioLivrosDTO.LivroMovimento;
import sgab.sgab.dtos.response.RelatorioMovimentoDTO;
import sgab.sgab.entities.Livro;
import sgab.sgab.repositories.LivroRepository;
import sgab.sgab.repositories.RelatorioRepository;
import sgab.sgab.repositories.RelatorioRepository.ContagemLivro;
import sgab.sgab.repositories.RelatorioRepository.ContagemMes;
import sgab.sgab.repositories.RelatorioRepository.ResumoEmprestimos;

@Service
public class RelatorioService {

    // Sem limite informado: intervalo que cobre qualquer data do sistema
    private static final LocalDateTime SEM_INICIO = LocalDateTime.of(1900, 1, 1, 0, 0);
    private static final LocalDateTime SEM_FIM = LocalDateTime.of(3000, 1, 1, 0, 0);
    // Proteção para a série mensal com intervalo muito grande
    private static final int MAXIMO_MESES = 240;
    public static final int MAXIMO_LIVROS = 100;

    private final RelatorioRepository relatorioRepository;
    private final LivroRepository livroRepository;

    public RelatorioService(RelatorioRepository relatorioRepository, LivroRepository livroRepository) {
        this.relatorioRepository = relatorioRepository;
        this.livroRepository = livroRepository;
    }

    @Transactional(readOnly = true)
    public RelatorioMovimentoDTO movimento(LocalDate inicio, LocalDate fim) {
        LocalDateTime de = inicioOuMinimo(inicio);
        LocalDateTime ate = fimOuMaximo(fim);
        validarIntervalo(de, ate);

        ResumoEmprestimos r = relatorioRepository.resumirEmprestimos(de, ate, LocalDateTime.now());
        long emprestimos = valor(r.getTotal());
        long atrasados = valor(r.getAtrasados());
        long devolvidosComAtraso = valor(r.getDevolvidosComAtraso());

        Set<Integer> leitoresAtivos = new HashSet<>(relatorioRepository.leitoresComEmprestimo(de, ate));
        leitoresAtivos.addAll(relatorioRepository.leitoresComReserva(de, ate));

        RelatorioMovimentoDTO.Resumo resumo = new RelatorioMovimentoDTO.Resumo(
                emprestimos,
                relatorioRepository.contarReservas(de, ate),
                valor(r.getDevolvidos()),
                devolvidosComAtraso,
                valor(r.getEmAndamento()),
                atrasados,
                leitoresAtivos.size(),
                emprestimos == 0 ? 0 : (int) Math.round((atrasados + devolvidosComAtraso) * 100.0 / emprestimos)
        );

        List<RelatorioMovimentoDTO.StatusTotal> porStatus = relatorioRepository.contarReservasPorStatus(de, ate).stream()
                .map(c -> new RelatorioMovimentoDTO.StatusTotal(String.valueOf(c.getStatus()), valor(c.getTotal())))
                .sorted(Comparator.comparingLong(RelatorioMovimentoDTO.StatusTotal::total).reversed())
                .toList();

        return new RelatorioMovimentoDTO(inicio, fim, resumo, montarSerieMensal(inicio, fim, de, ate), porStatus);
    }

    /**
     * @param ordenacao total, emprestimos ou reservas
     * @param limite    quantos livros devolver (1 a 100)
     */
    @Transactional(readOnly = true)
    public RelatorioLivrosDTO livros(LocalDate inicio, LocalDate fim, String ordenacao, int limite) {
        LocalDateTime de = inicioOuMinimo(inicio);
        LocalDateTime ate = fimOuMaximo(fim);
        validarIntervalo(de, ate);
        int quantidade = Math.max(1, Math.min(limite, MAXIMO_LIVROS));

        Map<Integer, long[]> contagens = new HashMap<>(); // livroId -> [emprestimos, reservas]
        for (ContagemLivro c : relatorioRepository.emprestimosPorLivro(de, ate)) {
            contagens.computeIfAbsent(c.getLivroId(), k -> new long[2])[0] = valor(c.getTotal());
        }
        for (ContagemLivro c : relatorioRepository.reservasPorLivro(de, ate)) {
            contagens.computeIfAbsent(c.getLivroId(), k -> new long[2])[1] = valor(c.getTotal());
        }

        Comparator<Map.Entry<Integer, long[]>> porCampo = switch (ordenacao == null ? "total" : ordenacao) {
            case "emprestimos" -> Comparator.comparingLong(e -> e.getValue()[0]);
            case "reservas" -> Comparator.comparingLong(e -> e.getValue()[1]);
            case "total" -> Comparator.comparingLong(e -> e.getValue()[0] + e.getValue()[1]);
            default -> throw new IllegalArgumentException("Ordenação inválida: use total, emprestimos ou reservas.");
        };

        // Ordena pelos números (desempate pelo total) e só então carrega os dados dos livros do topo
        List<Map.Entry<Integer, long[]>> topo = contagens.entrySet().stream()
                .sorted(porCampo.reversed()
                        .thenComparing(Comparator.comparingLong((Map.Entry<Integer, long[]> e) -> e.getValue()[0] + e.getValue()[1]).reversed()))
                .limit(quantidade)
                .toList();

        Map<Integer, Livro> livros = livroRepository.findAllById(topo.stream().map(Map.Entry::getKey).toList()).stream()
                .collect(Collectors.toMap(Livro::getLivroId, Function.identity()));

        List<LivroMovimento> ranking = new ArrayList<>();
        for (Map.Entry<Integer, long[]> e : topo) {
            Livro livro = livros.get(e.getKey());
            long emp = e.getValue()[0];
            long res = e.getValue()[1];
            ranking.add(new LivroMovimento(
                    e.getKey(),
                    livro == null ? "-" : livro.getTitulo(),
                    livro == null ? "-" : livro.getAutor(),
                    livro == null ? null : livro.getGenero(),
                    livro == null ? null : livro.getArea(),
                    emp, res, emp + res));
        }

        return new RelatorioLivrosDTO(inicio, fim, ranking, relatorioRepository.contarLivrosSemMovimento(de, ate));
    }

    // Com início e fim informados, devolve todos os meses do intervalo (inclusive os zerados);
    // sem limites, só os meses que têm movimento
    private List<RelatorioMovimentoDTO.Mes> montarSerieMensal(LocalDate inicio, LocalDate fim,
                                                              LocalDateTime de, LocalDateTime ate) {
        TreeMap<YearMonth, long[]> meses = new TreeMap<>(); // [emprestimos, reservas, devolucoes]

        if (inicio != null && fim != null) {
            YearMonth ultimo = YearMonth.from(fim.minusDays(1));
            YearMonth mes = YearMonth.from(inicio);
            for (int i = 0; !mes.isAfter(ultimo) && i < MAXIMO_MESES; i++, mes = mes.plusMonths(1)) {
                meses.put(mes, new long[3]);
            }
        }

        somar(meses, relatorioRepository.emprestimosPorMes(de, ate), 0);
        somar(meses, relatorioRepository.reservasPorMes(de, ate), 1);
        somar(meses, relatorioRepository.devolucoesPorMes(de, ate), 2);

        return meses.entrySet().stream()
                .map(e -> new RelatorioMovimentoDTO.Mes(e.getKey().getYear(), e.getKey().getMonthValue(),
                        e.getValue()[0], e.getValue()[1], e.getValue()[2]))
                .toList();
    }

    private static void somar(TreeMap<YearMonth, long[]> meses, List<ContagemMes> contagens, int posicao) {
        for (ContagemMes c : contagens) {
            YearMonth mes = YearMonth.of(c.getAno(), c.getMes());
            meses.computeIfAbsent(mes, k -> new long[3])[posicao] += valor(c.getTotal());
        }
    }

    private static LocalDateTime inicioOuMinimo(LocalDate data) {
        return data == null ? SEM_INICIO : data.atStartOfDay();
    }

    private static LocalDateTime fimOuMaximo(LocalDate data) {
        return data == null ? SEM_FIM : data.atStartOfDay();
    }

    private static void validarIntervalo(LocalDateTime de, LocalDateTime ate) {
        if (!de.isBefore(ate)) {
            throw new IllegalArgumentException("A data de início precisa ser anterior à data de fim.");
        }
    }

    private static long valor(Number n) {
        return n == null ? 0 : n.longValue();
    }
}
