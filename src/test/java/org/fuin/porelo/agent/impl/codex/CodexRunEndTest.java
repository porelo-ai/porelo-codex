package org.fuin.porelo.agent.impl.codex;

import static org.assertj.core.api.Assertions.assertThat;

import org.fuin.porelo.agent.api.AgentEnd;
import org.junit.jupiter.api.Test;

/** Guards malformed lifecycle records and provider failure classification. */
class CodexRunEndTest {

    @Test
    void malformedAndUnfinishedEventsCannotFinishARun() {
        for (final String event :
                new String[] {
                    "{",
                    "plain text",
                    "[]",
                    "{\"type\":\"turn.started\"}",
                    "{\"type\":\"error\",\"message\":\"retrying\"}"
                }) {
            assertThat(CodexRunEnd.ended(event))
                    .as("not an explicit terminal event: %s", event)
                    .isNull();
        }
    }

    @Test
    void anUnstructuredFailedTurnStillCannotSucceed() {
        final AgentEnd end = CodexRunEnd.ended("{\"type\":\"turn.failed\"}");
        assertThat(end).as("the explicit failed-turn marker").isNotNull();
        assertThat(end.finished())
                .as("missing error details cannot turn failure into success")
                .isFalse();
    }

    @Test
    void structuredProviderStatusRemainsAProviderFailure() {
        final AgentEnd end =
                CodexRunEnd.ended(
                        "{\"type\":\"turn.failed\",\"error\":{\"message\":\"{\\\"status\\\":400,\\\"error\\\":{\\\"message\\\":\\\"unsupported value\\\"}}\"}}");
        assertThat(end).as("the measured JSON-encoded provider refusal").isNotNull();
        assertThat(end.source()).as("provider response provenance").isEqualTo(AgentEnd.PROVIDER);
        assertThat(end.status()).as("HTTP status in the structured response").isEqualTo(400);
    }
}
