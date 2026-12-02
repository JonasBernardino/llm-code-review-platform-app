package br.com.llmcodereview.experiment.agent;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RepositoryRetrievalRegressionTest {
    @Test void tomlCommentsAndYamlColonsAreNotHeadings() {
        var index=new RepositoryGuidelineIndex("""
            ## 2. Core Dependencies & Tech Stack
            ### File: `Cargo.toml`
            ```toml
            # A comment, not a title
            [workspace.lints.rust]
            unsafe_code = "deny"
            ```
            """);
        assertTrue(index.sections().stream().noneMatch(s->s.heading().contains("A comment")));
        String found=index.retrieve("unsafe",4500);
        assertTrue(found.contains("[workspace.lints.rust]"));
        assertTrue(found.contains("unsafe_code = \"deny\""));
        assertTrue(found.contains("Cargo.toml"));
    }

    @Test void wrappedMarkdownRetainsRulesAndIgnoresNestedCodeComments() {
        var index=new RepositoryGuidelineIndex("""
            ### Source: `CONTRIBUTING.md`
            ```markdown
            # Testing
            Add a regression test for every parser bug.
            ```sh
            # Not a documentation heading
            echo example:
            ```
            ## Compatibility
            Preserve public interfaces.
            ```
            ### Source: `README.md`
            ```markdown
            # Other
            Something unrelated.
            ```
            """);
        assertTrue(index.retrieve("regression parser",4500).contains("Add a regression test"));
        assertTrue(index.retrieve("interfaces",4500).contains("Preserve public interfaces"));
        assertTrue(index.sections().stream().noneMatch(s->s.heading().contains("Not a documentation")));
    }

    @Test void unlabeledCodeExampleInsideMarkdownIsNotATitle() {
        var index=new RepositoryGuidelineIndex("### Source: `README.md`\n```markdown\n# Rules\n```\n# shell comment\n```\n## Testing\nRun parser tests.\n```\n");
        assertTrue(index.sections().stream().noneMatch(s->s.heading().equals("shell comment")));
        assertTrue(index.retrieve("parser",4500).contains("Run parser tests"));
    }

    @Test void directoryNamesNeverReplaceTechnicalRules() {
        String tree="- stream.test.js\n".repeat(200);
        var tools=new RepositoryTools("## 1. Project Map (Directory Structure)\n```text\n"+tree+"```\n"
                +"## 3. Architecture & Design Rules\n### Source: `CONTRIBUTING.md`\n```markdown\n# Streams\nHandle stream errors before writing headers.\n```\n");
        String found=tools.searchRepositoryGuidelines("stream");
        assertTrue(found.contains("Handle stream errors"));
        assertFalse(found.contains("stream.test.js"));
        assertTrue(tools.searchRepositoryGuidelines("unrelatedXYZ").contains("NO_MATCH"));
    }

    @Test void rulesLateInLongConfigurationRemainSearchableWithScope() {
        String content="### File: `Cargo.toml`\n```toml\n[package]\n"+"dependency_placeholder = 1\n".repeat(180)
                +"[workspace.lints.rust]\nunsafe_code = \"deny\"\n```";
        String found=new RepositoryTools(content).searchRepositoryGuidelines("unsafe");
        assertTrue(found.contains("[workspace.lints.rust]"));
        assertTrue(found.contains("unsafe_code"));
    }

    @Test void retrievalBudgetIncludesRepeatedRequestsAndPreservesLongReadPreviewLimit() {
        var tools=new RepositoryTools("needle "+"x".repeat(3000));
        assertEquals(2000, tools.readRepositoryGuidelines().isEmpty()?0:tools.toolCalls().get(0).outputPreview().length());
        for(int i=1;i<RepositoryTools.MAX_CALLS;i++) tools.searchRepositoryGuidelines("needle");
        assertTrue(tools.searchRepositoryGuidelines("needle").contains("BUDGET_EXHAUSTED"));
    }
}
