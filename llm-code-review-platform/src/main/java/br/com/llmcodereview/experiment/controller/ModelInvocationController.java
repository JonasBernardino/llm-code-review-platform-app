package br.com.llmcodereview.experiment.controller;
import br.com.llmcodereview.experiment.domain.ExperimentModelInvocation;
import br.com.llmcodereview.experiment.repository.ExperimentModelInvocationRepository;
import org.springframework.web.bind.annotation.*;
import java.util.List;
@RestController
@RequestMapping("/api/experiments")
public class ModelInvocationController {
    private final ExperimentModelInvocationRepository repository;
    public ModelInvocationController(ExperimentModelInvocationRepository repository) { this.repository=repository; }
    @GetMapping("/model-invocations")
    public List<ExperimentModelInvocation> list(@RequestParam String runId) {
        return repository.findByRunIdOrderByIdAsc(runId);
    }
}
