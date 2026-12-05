package org.fuin.porelo.agent.impl.codex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.fuin.porelo.agent.api.AgentException;
import org.junit.jupiter.api.Test;

/** Guards strings and keys against injecting settings or producing invalid TOML. */
class TomlWriterTest {
    @Test
    void aQuoteCannotCloseAString() {
        assertThat(new TomlWriter().value("message", "say \"hello\"").write())
                .as("quotes belong to the value")
                .isEqualTo("message = \"say \\\"hello\\\"\"\n");
    }

    @Test
    void aBackslashCannotStartAnEscape() {
        assertThat(new TomlWriter().value("path", "work\\task").write())
                .as("a literal backslash must survive TOML decoding")
                .isEqualTo("path = \"work\\\\task\"\n");
    }

    @Test
    void aNewlineCannotStartASetting() {
        assertThat(new TomlWriter().value("message", "first\nsecond").write())
                .as("a newline stays inside the string")
                .isEqualTo("message = \"first\\nsecond\"\n");
    }

    @Test
    void controlCharactersUseBasicStringEscapes() {
        assertThat(
                        new TomlWriter()
                                .value("controls", "\b\t\f\r\u0000\u001b\u001f\u007f\u0085")
                                .write())
                .as("control characters cannot invalidate the document")
                .isEqualTo("controls = \"\\b\\t\\f\\r\\u0000\\u001B\\u001F\\u007F\\u0085\"\n");
    }

    @Test
    void tableKeysCannotEscapeTheirPathComponent() {
        assertThat(
                        new TomlWriter()
                                .table("projects", "/work/\"quoted\"\\task\n")
                                .value("trust_level", "trusted")
                                .write())
                .as("a quoted table key uses the same escaping as a string value")
                .isEqualTo(
                        "[projects.\"/work/\\\"quoted\\\"\\\\task\\n\"]\ntrust_level = \"trusted\"\n");
    }

    @Test
    void assignmentKeysAreBareOnlyWhenTheirCharactersAllowIt() {
        assertThat(
                        new TomlWriter()
                                .value("bare_key-1", "plain")
                                .value("a.\"key\"\n", "value")
                                .value("", "empty")
                                .write())
                .as("dots and escapes in a key cannot add nested settings")
                .isEqualTo(
                        "bare_key-1 = \"plain\"\n\"a.\\\"key\\\"\\n\" = \"value\"\n\"\" = \"empty\"\n");
    }

    @Test
    void booleansAndIntegersKeepTheirTomlTypes() {
        assertThat(
                        new TomlWriter()
                                .value("enabled", true)
                                .value("disabled", false)
                                .table("agents")
                                .value("count", 2)
                                .value("minimum", Long.MIN_VALUE)
                                .write())
                .as("typed settings are not quoted strings")
                .isEqualTo(
                        "enabled = true\ndisabled = false\n\n[agents]\ncount = 2\nminimum = -9223372036854775808\n");
    }

    @Test
    void unicodeCodePointsSurviveEncoding() {
        assertThat(new TomlWriter().value("message", "café 😀").write())
                .as("valid Unicode includes supplementary characters")
                .isEqualTo("message = \"café 😀\"\n");
    }

    @Test
    void unpairedSurrogatesAreRefusedWithoutRepeatingInput() {
        for (final String value : new String[] {"marker\ud800", "marker\udc00"}) {
            assertThatThrownBy(() -> new TomlWriter().value("message", value))
                    .as("invalid Unicode cannot become replacement characters on encoding")
                    .isInstanceOf(AgentException.class)
                    .hasMessageNotContaining("marker");
            assertThatThrownBy(() -> new TomlWriter().table("projects", value))
                    .as("quoted keys must hold valid Unicode too")
                    .isInstanceOf(AgentException.class)
                    .hasMessageNotContaining("marker");
        }
    }
}
