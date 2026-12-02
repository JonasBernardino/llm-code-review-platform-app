ALTER TABLE experiment_tool_call_traces
    ADD COLUMN IF NOT EXISTS tool_schema_text TEXT;
