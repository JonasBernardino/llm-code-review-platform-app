-- Additive only: historical experiments retain their existing values and NULL manifests.
ALTER TABLE experiment_run_checkpoints ADD COLUMN agent_manifest_json TEXT;
ALTER TABLE experiment_run_checkpoints ADD COLUMN agent_manifest_sha256 VARCHAR(255);
ALTER TABLE experiment_run_checkpoints ADD COLUMN agent_protocol_version VARCHAR(255);
