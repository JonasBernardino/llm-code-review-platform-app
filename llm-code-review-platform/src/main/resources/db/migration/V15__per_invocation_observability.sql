CREATE TABLE experiment_model_invocations (
    id BIGSERIAL PRIMARY KEY,
    run_id VARCHAR(36) NOT NULL,
    dataset_item_id VARCHAR(255) NOT NULL,
    task INTEGER NOT NULL,
    context_type INTEGER NOT NULL,
    model_name VARCHAR(255) NOT NULL,
    protocol_version VARCHAR(255) NOT NULL,
    verifier_enabled BOOLEAN NOT NULL,
    call_phase VARCHAR(255) NOT NULL,
    sequence_number INTEGER NOT NULL,
    messages_json TEXT NOT NULL,
    tools_json TEXT NOT NULL,
    response_json TEXT,
    error_message TEXT,
    input_tokens_actual BIGINT,
    output_tokens_actual BIGINT,
    total_tokens_actual BIGINT,
    latency_millis BIGINT NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    finished_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_model_invocations_run ON experiment_model_invocations(run_id, id);
