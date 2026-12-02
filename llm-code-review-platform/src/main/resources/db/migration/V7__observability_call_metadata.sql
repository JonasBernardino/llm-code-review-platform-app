ALTER TABLE experiment_tool_call_traces
    ADD COLUMN IF NOT EXISTS call_origin VARCHAR(64),
    ADD COLUMN IF NOT EXISTS call_phase VARCHAR(64),
    ADD COLUMN IF NOT EXISTS sequence_number INTEGER,
    ADD COLUMN IF NOT EXISTS result_status VARCHAR(32);

CREATE INDEX IF NOT EXISTS idx_tool_trace_phase
    ON experiment_tool_call_traces(run_id, dataset_item_id, sequence_number);
