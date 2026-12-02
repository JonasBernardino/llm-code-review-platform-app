-- Null deliberately preserves the metric semantics of previously stored executions.
ALTER TABLE experiment_run_results ADD COLUMN evaluation_protocol VARCHAR(64);
