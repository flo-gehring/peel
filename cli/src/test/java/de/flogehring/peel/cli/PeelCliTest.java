package de.flogehring.peel.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PeelCliTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TempDir Path temp;

    @Test
    void analyzesDeclaredInputsWithoutRunningTheScript() throws IOException {
        var source = write("tax.peel", "amount * 1.19;");
        var analysis = invoke("analyze", source, "--input", "amount", "--json").json(0);
        assertTrue(analysis.get("diagnostics").isEmpty());

        var missingInput = invoke("analyze", source, "--json").json(0);
        assertEquals("UNKNOWN_NAME", missingInput.get("diagnostics").get(0).get("code").asText());
    }

    @Test
    void reportsSyntaxErrorsWithAnErrorExitCode() throws IOException {
        var source = write("broken.peel", "var amount = ;");
        var analysis = invoke("analyze", source, "--json").json(1);
        assertEquals("SYNTAX_ERROR", analysis.get("diagnostics").get(0).get("code").asText());
        assertEquals("SCRIPT_ERROR", invoke("run", source, "--json").json(1).at("/error/code").asText());
    }

    @Test
    void runsWithNestedBindingsAndIncludesTraceOnRequest() throws IOException {
        var source = write("tax.peel", "customer[\"prices\"][0] * 1.19;");
        var bindings = write("inputs with spaces.json", """
                {"customer":{"prices":[100],"active":true,"reference":null}}
                """);
        var concise = invoke("run", source, "--bindings", bindings, "--json").json(0);
        assertEquals("119.00", concise.at("/result/value").asText());
        assertFalse(concise.has("trace"));

        var traced = invoke("run", source, "--bindings", bindings, "--trace", "--json").json(0);
        assertTrue(traced.get("trace").isObject());
    }

    @Test
    void preservesDecimalPrecisionInBindings() throws IOException {
        var source = write("identity.peel", "amount;");
        var bindings = write("precise.json", "{\"amount\":0.1234567890123456789}");
        assertEquals("0.1234567890123456789",
                invoke("run", source, "--bindings", bindings, "--json").json(0).at("/result/value").asText());
    }

    @Test
    void rejectsMalformedOrAmbiguousBindings() throws IOException {
        var source = write("identity.peel", "amount;");
        for (String invalid : new String[]{"[]", "{\"amount\":1,\"amount\":2}", "{}{}", "{\"var\":1}"}) {
            var bindings = write("invalid.json", invalid);
            assertEquals("INPUT_ERROR",
                    invoke("run", source, "--bindings", bindings, "--json").json(2).at("/error/code").asText());
        }
    }

    @Test
    void respectsExecutionBudgets() throws IOException {
        var source = write("loop.peel", "while (True) {}");
        assertEquals("STEP_LIMIT", invoke("run", source, "--json").json(1).at("/error/code").asText());
    }

    @Test
    void listsRuntimeSymbolsAndNamedBlocks() throws IOException {
        var symbols = invoke("symbols", "--json").json(0).get("symbols");
        assertTrue(symbols.valueStream().anyMatch(symbol -> symbol.get("name").asText().equals("count")
                && symbol.get("arity").asInt() == 2));
        var source = write("blocks.peel", "outer: { inner: { 1; } }");
        var blocks = invoke("blocks", source, "--json").json(0).get("blocks");
        assertEquals("inner", blocks.get(1).get("name").asText());
        assertEquals("outer", blocks.get(1).get("parentName").asText());
    }

    @Test
    void reportsDuplicateBlockNamesAsAScriptError() throws IOException {
        var source = write("duplicate.peel", "total: { 1; } total: { 2; }");
        assertEquals("SCRIPT_ERROR", invoke("blocks", source, "--json").json(1).at("/error/code").asText());
    }

    @Test
    void reportsUsageErrorsWithoutMixingOutputStreams() throws IOException {
        assertEquals("INPUT_ERROR", invoke("run", "--json").json(2).at("/error/code").asText());
        var human = invoke("symbols", "--trace");
        assertEquals(2, human.exitCode());
        assertTrue(human.stdout().isEmpty());
        assertTrue(human.stderr().contains("--trace"));
        assertEquals(0, invoke("--help").exitCode());
        assertTrue(invoke("--version").stdout().startsWith("peel "));
    }

    private String write(String file, String source) throws IOException {
        return Files.writeString(temp.resolve(file), source).toString();
    }

    private static Result invoke(String... args) {
        var stdout = new StringWriter();
        var stderr = new StringWriter();
        int exitCode = PeelCli.execute(args, new PrintWriter(stdout), new PrintWriter(stderr));
        return new Result(exitCode, stdout.toString(), stderr.toString());
    }

    private record Result(int exitCode, String stdout, String stderr) {
        JsonNode json(int expectedExitCode) throws IOException {
            assertEquals(expectedExitCode, exitCode, stdout + stderr);
            assertTrue(stderr.isEmpty(), stderr);
            return JSON.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readTree(stdout);
        }
    }
}
