package br.com.llmcodereview.experiment.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentVerificationDecisionPolicyTest {

    private final AgentVerificationDecisionPolicy policy =
            new AgentVerificationDecisionPolicy(new ObjectMapper());

    @Test
    void keepsInitialApprovalWhenVerifierOnlyReportsUncertainty() {
        var result = policy.adjudicate(
                "{\"is_merged\":true,\"reason\":\"plausible\"}",
                "{\"is_merged\":false,\"has_blocker\":false,\"blocker_confidence\":\"low\",\"evidence_basis\":\"\",\"evidence_location\":\"\"}"
        );

        assertTrue(result.finalDecision());
        assertEquals("VERIFIER_DISAGREED_WITHOUT_LOCATABLE_BLOCKER", result.decisionChangeReason());
        assertFalse(result.concreteBlocker());
    }

    @Test
    void overturnsApprovalOnlyForHighConfidenceLocatableBlocker() {
        var result = policy.adjudicate(
                "{\"is_merged\":true}",
                "{\"is_merged\":false,\"has_blocker\":true,\"blocker_confidence\":\"high\",\"evidence_basis\":\"caller still requires the removed argument\",\"evidence_location\":\"src/Foo.java:42\",\"failure_input\":\"existing caller\",\"observed_behavior\":\"missing required argument\",\"expected_behavior\":\"caller compiles\",\"evidence_citations\":[{\"source\":\"diff\",\"quote\":\"caller.foo()\"}]}",
                java.util.Map.of("diff", "caller.foo()")
        );

        assertFalse(result.finalDecision());
        assertEquals("VERIFIER_CONFIRMED_CONCRETE_BLOCKER", result.decisionChangeReason());
        assertTrue(result.concreteBlocker());
        assertEquals("src/Foo.java:42", result.evidenceLocation());
    }

    @Test
    void preservesInitialAndVerifierResponsesWhenVerifierIsInvalid() {
        var initial = "{\"is_merged\":false,\"reason\":\"blocker\"}";
        var result = policy.adjudicate(initial, "not-json");

        assertEquals(initial, result.initialResponse());
        assertEquals("not-json", result.verifierResponse());
        assertEquals(initial, result.finalResponse());
        assertEquals("VERIFIER_INVALID_OR_UNPARSEABLE", result.decisionChangeReason());
    }

    @Test
    void doesNotTreatBareSymbolDescriptionAsLocatableEvidence() {
        var result = policy.adjudicate(
                "{\"is_merged\":true}",
                "{\"is_merged\":false,\"has_blocker\":true,\"blocker_confidence\":\"high\",\"evidence_basis\":\"caller still requires the removed argument\",\"evidence_location\":\"RemovedArgumentValidator\"}"
        );

        assertTrue(result.finalDecision());
        assertEquals("VERIFIER_DISAGREED_WITHOUT_LOCATABLE_BLOCKER", result.decisionChangeReason());
        assertFalse(result.concreteBlocker());
    }

    @Test
    void rejectsQuotedEvidenceThatIsNotPresentInAvailableContext() {
        var result = policy.adjudicate(
                "{\"is_merged\":true}",
                "{\"is_merged\":false,\"has_blocker\":true,\"blocker_confidence\":\"high\",\"evidence_basis\":\"caller still requires the removed argument\",\"evidence_location\":\"`missingCall()`\"}",
                "diff --git a/Foo.java b/Foo.java\n+ removedCall()\n"
        );

        assertTrue(result.finalDecision());
        assertFalse(result.concreteBlocker());
    }
}
