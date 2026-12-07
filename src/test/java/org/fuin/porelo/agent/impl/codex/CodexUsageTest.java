package org.fuin.porelo.agent.impl.codex;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.fuin.porelo.agent.api.AnswerUsage;
import org.fuin.porelo.agent.wire.UsageReaders;
import org.junit.jupiter.api.Test;

/**
 * Porelo knows no provider's wire format: the usage of Codex's answers is read here, from what
 * Porelo's proxy saw. Codex speaks Responses, to ChatGPT and to OpenAI alike. The answers are
 * written from the providers' documentation, with synthetic values.
 */
class CodexUsageTest {

    private final CodexAgent agent = new CodexAgent();

    @Test
    void readsAResponsesStream() {

        final AnswerUsage usage =
                agent.readUsage(
                        "/backend-api/codex/responses",
                        "{\"stream\":true}",
                        true,
                        List.of(
                                "event: response.output_item.added\ndata: {\"type\":"
                                        + "\"response.output_item.added\",\"output_index\":0,"
                                        + "\"item\":{\"type\":\"function_call\",\"name\":\"shell\"}}",
                                "event: response.completed\ndata: {\"type\":\"response.completed\","
                                        + "\"response\":{\"model\":\"m\",\"status\":\"completed\","
                                        + "\"usage\":{\"input_tokens\":9,\"output_tokens\":4}}}"));

        assertThat(usage).as("a generating request is read").isNotNull();
        assertThat(Arrays.asList(usage.input(), usage.output()))
                .as("the counts the answer reports")
                .containsExactly(9L, 4L);
        assertThat(usage.tools()).as("the tools called").containsExactly(Map.entry("shell", 1L));
        assertThat(usage.complete()).as("whether the answer ended").isTrue();
        assertThat(usage.error()).as("whether the answer is an error").isFalse();
    }

    @Test
    void anErrorEventIsAnError() {

        final AnswerUsage usage =
                agent.readUsage(
                        "/backend-api/codex/responses",
                        "{\"stream\":true}",
                        true,
                        List.of(
                                "event: error\ndata: {\"type\":\"error\",\"message\":\"overloaded\"}"));

        assertThat(usage).as("a generating request is read").isNotNull();
        assertThat(usage.error()).as("whether the answer is an error").isTrue();
        assertThat(usage.complete()).as("whether the answer ended").isFalse();
    }

    @Test
    void readsAWholeResponsesAnswer() {

        final AnswerUsage usage =
                agent.readUsage(
                        "/v1/responses",
                        "{\"model\":\"asked-model\"}",
                        false,
                        List.of(
                                "{\"model\":\"answered-model\",\"status\":\"completed\","
                                        + "\"output\":[{\"type\":\"function_call\",\"name\":\"read\"}],"
                                        + "\"usage\":{\"input_tokens\":100,\"output_tokens\":20,"
                                        + "\"input_tokens_details\":{\"cached_tokens\":30},"
                                        + "\"output_tokens_details\":{\"reasoning_tokens\":5}}}"));

        assertThat(usage).as("a generating request is read").isNotNull();
        assertThat(usage.modelAnswered())
                .as("the model the answer names")
                .isEqualTo("answered-model");
        assertThat(
                        Arrays.asList(
                                usage.input(),
                                usage.cacheRead(),
                                usage.output(),
                                usage.reasoning()))
                .as("the counts the answer reports")
                .containsExactly(70L, 30L, 20L, 5L);
        assertThat(usage.tools()).as("the tools called").containsExactly(Map.entry("read", 1L));
        assertThat(usage.complete()).as("whether the answer ended").isTrue();
    }

    @Test
    void readsNothingOfARequestThatGeneratesNothing() {

        assertThat(agent.readUsage("/v1/models", "{}", false, List.of("{}")))
                .as("a request that generates nothing is not read")
                .isNull();
    }

    @Test
    void declaresTheRequestsPoreloObservesAsTheReadersKnowThem() {

        // Without the declaration Porelo observes no request, and every usage is unknown.
        assertThat(agent.definition().usage())
                .as("the declaration is the readers' own")
                .isEqualTo(UsageReaders.declaration());
        assertThat(agent.definition().usage().paths())
                .as("the requests this agent sends are observed")
                .contains("/responses");
    }
}
