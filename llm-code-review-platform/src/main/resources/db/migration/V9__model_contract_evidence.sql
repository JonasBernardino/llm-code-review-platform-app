ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS contract_status VARCHAR(32),
    ADD COLUMN IF NOT EXISTS verified_contract TEXT,
    ADD COLUMN IF NOT EXISTS evidence_basis TEXT;
