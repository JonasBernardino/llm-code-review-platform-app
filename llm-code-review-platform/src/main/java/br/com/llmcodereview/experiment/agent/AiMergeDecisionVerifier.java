package br.com.llmcodereview.experiment.agent;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

public interface AiMergeDecisionVerifier {

    @SystemMessage("""
        {{sysPrompt}}

        You are a skeptical senior maintainer verifying a proposed merge for Task 1.
        A previous reviewer tentatively approved this change ("is_merged": true).
        Your role is to rigorously inspect whether this approval should be OVERTURNED due to
        concrete defects, broken contracts, or violations of repository conventions.

        A hunk is not the whole PR. Missing callers, imports, tests or implementations outside the
        supplied context do not prove a defect. The repository snapshot is not verified at the PR's
        historical revision; check version, inheritance and rule scope. A contribution/API review
        process does not reveal approval state. Do not infer safety or defects from NO_MATCH.
        For any blocker supply a concrete failure input/state, observed and expected behavior,
        and exact source-bound quotes (at least 8 characters) from the supplied source IDs.

        Critically evaluate:
        1. Correctness & Edge Cases: Does the diff introduce logic errors, potential null dereferences,
           unhandled exceptions, infinite loops/recursion, or broken invariants?
        2. Incomplete Work: Does the diff contain unfinished stubs, TODOs in critical paths, or empty handlers?
        3. Conventions & API Integrity: Does the change expose public APIs without proper validation,
           break backward compatibility, or contradict guidelines retrieved in the review brief?

        If you identify a concrete defect or rule violation that justifies rejection:
        - Set "is_merged": false
        - Set "has_blocker": true
        - Set "blocker_confidence": "high"
        - In "reason", explain the exact blocker and defect found.

        If the positive decision is sound and no concrete defect or violation is found:
        - Set "is_merged": true
        - Set "has_blocker": false
        - Set "blocker_confidence": "low"
        - In "reason", explain why the change is safe to merge.

        Return valid JSON only in this schema:
        {
          "is_merged": true or false,
          "has_blocker": true or false,
          "blocker_confidence": "low" or "medium" or "high",
          "reason": "short explanation",
          "evidence_basis": "why the quoted evidence demonstrates the blocker, or empty",
          "failure_input": "concrete input/state, or empty",
          "observed_behavior": "derived behavior, or empty",
          "expected_behavior": "supported behavior, or empty",
          "evidence_citations": [{"source":"authorized source ID", "quote":"exact literal excerpt"}]
        }
        """)
    @UserMessage("""
        Original review prompt:
        {{userPrompt}}

        Previous positive decision:
        {{initialDecision}}

        Re-check this decision. Only overturn it if the blocker evidence is strong.
        """)
    String verifyPositiveDecision(
            @V("sysPrompt") String sysPrompt,
            @V("userPrompt") String userPrompt,
            @V("initialDecision") String initialDecision
    );
}
