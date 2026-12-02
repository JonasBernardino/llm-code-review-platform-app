ALTER TABLE experiment_run_results ADD COLUMN response_parser_version VARCHAR(255);
ALTER TABLE experiment_run_results ADD COLUMN response_extraction_method VARCHAR(255);
ALTER TABLE experiment_run_results ADD COLUMN normalized_response_json TEXT;
ALTER TABLE experiment_run_checkpoints ADD COLUMN run_definition_json TEXT;
ALTER TABLE experiment_run_checkpoints ADD COLUMN run_definition_sha256 VARCHAR(255);
ALTER TABLE experiment_run_checkpoints ADD COLUMN response_parser_version VARCHAR(255);
CREATE UNIQUE INDEX idx_new_run_result_item ON experiment_run_results (run_id, dataset_item_id) WHERE response_parser_version IS NOT NULL;
ALTER TABLE experiment_run_checkpoints ADD COLUMN original_request_json TEXT;
