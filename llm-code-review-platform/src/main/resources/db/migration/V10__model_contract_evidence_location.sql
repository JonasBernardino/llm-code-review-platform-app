ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS evidence_location TEXT,
    ADD COLUMN IF NOT EXISTS contract_check VARCHAR(32);
