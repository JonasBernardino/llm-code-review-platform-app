ALTER TABLE experiment_model_call_traces
    ADD COLUMN IF NOT EXISTS evidence_location_verified BOOLEAN;
