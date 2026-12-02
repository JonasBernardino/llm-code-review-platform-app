package br.com.llmcodereview.experiment.agent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
class SourceBoundEvidenceTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final AgentVerificationDecisionPolicy policy = new AgentVerificationDecisionPolicy(mapper);
    @Test void rejectsUnavailableSourceAndLineNumberCoincidence() {
        assertFalse(policy.isEvidenceLocationVerifiable("Foo.java:42", "answer = 42"));
        assertFalse(policy.hasVerifiedCitations("{\"evidence_citations\":[{\"source\":\"after\",\"quote\":\"visibleCall()\"}]}",
                Map.of("diff","visibleCall()")));
    }
    @Test void validatesLiteralCaseSensitiveSource() {
        String response="{\"evidence_citations\":[{\"source\":\"diff\",\"quote\":\"visibleCall()\"}]}";
        assertTrue(policy.hasVerifiedCitations(response, Map.of("diff","+ visibleCall()")));
        assertFalse(policy.hasVerifiedCitations(response, Map.of("diff","+ VisibleCall()")));
    }
    @Test void respectsAllContextInventories() throws Exception {
        var item=mapper.readTree("{\"diff_hunk\":\"diff\",\"issue_body\":\"issue\",\"pr_body\":\"pr\",\"snippet_before\":\"before\",\"snippet_after\":\"after\",\"content_after\":\"SECRET\"}");
        for(int c=1;c<=8;c++) {
            var sources=AuthorizedEvidenceSources.from(item,c);
            assertEquals(c==2||c==4||c==8,sources.containsKey("issue"));
            assertEquals(c==3||c==4||c==8,sources.containsKey("pull_request"));
            assertEquals(c==5||c==7||c==8,sources.containsKey("before"));
            assertEquals(c==6||c==7||c==8,sources.containsKey("after"));
            assertFalse(sources.containsValue("SECRET"));
        }
    }
    @Test void irrelevantBriefIsNotGenericFallback() {
        var tools=new RepositoryTools("# Testing\nRun unit tests");
        tools.beginPhase("REVIEW");
        assertTrue(tools.prepareRepositoryReviewBrief("unknownXYZ").contains("No relevant"));
        assertEquals("REVIEW",tools.toolCalls().get(0).callPhase());
        assertEquals(1,tools.returnedSources().size());
    }
}
