ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS prompt_text TEXT;

ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS response_text TEXT;

ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS initial_decision BOOLEAN;

ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS verifier_decision BOOLEAN;

ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS final_decision BOOLEAN;

ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS decision_change_reason TEXT;

ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS evidence_basis TEXT;

ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS evidence_location TEXT;
