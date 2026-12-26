package de.flogehring.peel.cli;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import de.flogehring.peel.analysis.AnalysisResult;
import de.flogehring.peel.analysis.DiagnosticCode;
import de.flogehring.peel.analysis.DiagnosticSeverity;
import de.flogehring.peel.analysis.PeelAnalysis;
import de.flogehring.peel.analysis.ProvidedSymbol;
import de.flogehring.peel.analysis.SymbolKind;
import de.flogehring.peel.convenience.RuntimeBuilder;
import de.flogehring.peel.convenience.output.TraceMapOutput;
import de.flogehring.peel.core.eval.ExecutionLimits;
import de.flogehring.peel.core.eval.RequestBindings;
import de.flogehring.peel.core.lang.BlockCatalog;
import de.flogehring.peel.parse.PeelGrammar;
import de.flogehring.peel.run.exceptions.ExecutionLimitException;
import de.flogehring.peel.run.exceptions.PeelException;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PeelCli {
    private static final String HELP = """
            Usage: peel <command> [options]

              analyze <file> [--input <name>]... [--json]
              run <file> [--bindings <file.json>] [--trace] [--json]
              symbols [--json]
              blocks <file> [--json]
              --help
              --version
            """;

    private static final Set<String> COMMANDS = Set.of("analyze", "run", "symbols", "blocks");
    private static final ExecutionLimits LIMITS = new ExecutionLimits(
            Duration.ofSeconds(5), 100_000, 64, 500_000, 65_536);
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private PeelCli() {}

    public static void main(String[] args) {
        System.exit(execute(args, new PrintWriter(System.out, true, StandardCharsets.UTF_8),
                new PrintWriter(System.err, true, StandardCharsets.UTF_8)));
    }

    static int execute(String[] args, PrintWriter out, PrintWriter err) {
        if (Arrays.equals(args, new String[]{"--help"})
                || (args.length == 2 && COMMANDS.contains(args[0]) && args[1].equals("--help"))) {
            out.print(HELP);
            out.flush();
            return 0;
        }
        if (Arrays.equals(args, new String[]{"--version"})) {
            var version = PeelCli.class.getPackage().getImplementationVersion();
            out.println("peel " + (version == null ? "development" : version));
            return 0;
        }

        boolean json = Arrays.asList(args).contains("--json");
        try {
            var options = Options.parse(args);
            var runtime = RuntimeBuilder.standardLanguage();
            return switch (options.command()) {
                case "analyze" -> {
                    var analysis = PeelAnalysis.analyze(Files.readString(options.source()),
                            providedSymbols(options.inputs()), runtime.symbols());
                    yield reportAnalysis(analysis, json, out);
                }
                case "run" -> {
                    var source = Files.readString(options.source());
                    var bindings = readBindings(options.bindings());
                    requireValidSyntax(source, runtime);
                    var trace = runtime.build().run(PeelGrammar.parse(source), bindings, LIMITS);
                    var result = new LinkedHashMap<String, Object>();
                    result.put("result", TraceMapOutput.fromValue(trace.result()));
                    if (options.trace()) result.put("trace", TraceMapOutput.fromProgram(trace));
                    print(result, json, out);
                    yield 0;
                }
                case "symbols" -> {
                    print(Map.of("symbols", runtime.symbols()), json, out);
                    yield 0;
                }
                case "blocks" -> {
                    var source = Files.readString(options.source());
                    requireValidSyntax(source, runtime);
                    var catalog = catalog(source);
                    print(catalog, json, out);
                    yield 0;
                }
                default -> throw new IllegalStateException("Unhandled command");
            };
        } catch (ExecutionLimitException exception) {
            return error(exception.limit().name(), exception.getMessage(), 1, json, out, err);
        } catch (PeelException | ArithmeticException | ClassCastException | IndexOutOfBoundsException exception) {
            return error("SCRIPT_ERROR", exception.getMessage(), 1, json, out, err);
        } catch (IllegalArgumentException | IOException exception) {
            return error("INPUT_ERROR", exception.getMessage(), 2, json, out, err);
        }
    }

    private static List<ProvidedSymbol> providedSymbols(Set<String> names) {
        return names.stream().map(name -> new ProvidedSymbol(name, SymbolKind.VARIABLE, "", -1)).toList();
    }

    private static RequestBindings readBindings(Path file) throws IOException {
        return file == null ? RequestBindings.empty() : JsonBindings.from(JSON.readTree(Files.readString(file)));
    }

    private static void requireValidSyntax(String source, RuntimeBuilder runtime) {
        // The executable parser uses ANTLR recovery. Reject syntax diagnostics before evaluating a recovered tree.
        PeelAnalysis.analyze(source, List.of(), runtime.symbols()).diagnostics().stream()
                .filter(diagnostic -> diagnostic.code() == DiagnosticCode.SYNTAX_ERROR)
                .findFirst().ifPresent(diagnostic -> {
                    throw new PeelException(diagnostic.message());
                });
    }

    private static BlockCatalog catalog(String source) {
        var program = PeelGrammar.parse(source);
        try {
            return BlockCatalog.analyze(program);
        } catch (IllegalArgumentException exception) {
            throw new PeelException(exception.getMessage());
        }
    }

    private static int reportAnalysis(AnalysisResult analysis, boolean json, PrintWriter out) {
        boolean hasErrors = analysis.diagnostics().stream().anyMatch(d -> d.severity() == DiagnosticSeverity.ERROR);
        if (json) {
            print(analysis, true, out);
        } else if (analysis.diagnostics().isEmpty()) {
            out.println("No diagnostics.");
        } else {
            analysis.diagnostics().forEach(d -> out.printf("%s %s [%d,%d) %s%n",
                    d.severity(), d.code(), d.start(), d.end(), d.message()));
            out.flush();
        }
        return hasErrors ? 1 : 0;
    }

    private static int error(String code, String message, int exitCode, boolean json, PrintWriter out, PrintWriter err) {
        String detail = message == null ? code : message;
        if (json) print(Map.of("error", Map.of("code", code, "message", detail)), true, out);
        else err.println(detail);
        return exitCode;
    }

    private static void print(Object value, boolean json, PrintWriter out) {
        try {
            var writer = json ? JSON.writer() : JSON.writerWithDefaultPrettyPrinter();
            out.println(writer.writeValueAsString(value));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize CLI output", exception);
        }
    }

    private record Options(String command, Path source, Set<String> inputs, Path bindings, boolean trace) {
        static Options parse(String[] args) {
            if (args.length == 0 || !COMMANDS.contains(args[0])) {
                throw new IllegalArgumentException("Expected a command. Run peel --help for usage.");
            }
            String command = args[0];
            Path source = null;
            Path bindings = null;
            boolean trace = false;
            var inputs = new LinkedHashSet<String>();
            for (int i = 1; i < args.length; i++) {
                switch (args[i]) {
                    case "--json" -> {}
                    case "--trace" -> {
                        requireCommand(command, "run", args[i]);
                        trace = true;
                    }
                    case "--bindings" -> {
                        requireCommand(command, "run", args[i]);
                        if (bindings != null) throw new IllegalArgumentException("--bindings may only be specified once.");
                        bindings = Path.of(optionValue(args, i++));
                    }
                    case "--input" -> {
                        requireCommand(command, "analyze", args[i]);
                        String name = optionValue(args, i++);
                        if (!PeelAnalysis.isIdentifier(name) || !inputs.add(name)) {
                            throw new IllegalArgumentException("Invalid or duplicate input name: " + name);
                        }
                    }
                    default -> {
                        if (args[i].startsWith("-") || source != null || command.equals("symbols")) {
                            throw new IllegalArgumentException("Unexpected argument: " + args[i]);
                        }
                        source = Path.of(args[i]);
                    }
                }
            }
            if (!command.equals("symbols") && source == null) {
                throw new IllegalArgumentException("Expected a PEEL source file.");
            }
            return new Options(command, source, inputs, bindings, trace);
        }

        private static void requireCommand(String current, String expected, String option) {
            if (!current.equals(expected)) throw new IllegalArgumentException(option + " is only available for " + expected);
        }

        private static String optionValue(String[] args, int index) {
            if (index + 1 == args.length || args[index + 1].startsWith("--")) {
                throw new IllegalArgumentException("Missing value for " + args[index]);
            }
            return args[index + 1];
        }
    }
}
